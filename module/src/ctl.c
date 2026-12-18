/*
 * ctl —— 模块控制面（webctl.sh + check.sh 的 C 版）
 *
 * 为什么重写：App 每 1.5 秒调一次 `webctl boot`，一次要 fork 二十多个进程
 * （7 次 getprop、6 次 stat、一串 grep/cut/awk/pidof）。这里把这些全换成
 * 系统调用与 __system_property_get，只有 dumpsys 和 settings 仍要 fork。
 *
 * 接口保持和脚本版一致：同样的子命令、同样的输出行、同样的 OK/FAIL 前缀，
 * App 侧一行都不用改。
 */
#define _GNU_SOURCE
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <unistd.h>

#include "i18n.h"
#include "hm_keysel.h"
#include <fcntl.h>
#include <dirent.h>
#include <errno.h>
#include <time.h>
#include <ctype.h>
#include <signal.h>
#include <limits.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <sys/file.h>
#include <sys/wait.h>
#include <poll.h>
#include <linux/input.h>
#if defined(__ANDROID__)
#include <sys/system_properties.h>
#else
/* 本机（x86）编译测试用：NDK 下走真头文件，这里给个空实现 */
#define PROP_VALUE_MAX 92
static int __system_property_get(const char *name, char *value) {
    (void)name;
    value[0] = 0;
    return 0;
}
#endif

#define VER "1.0"

static char moddir[PATH_MAX];
static char cfgdir[PATH_MAX];
static char workdir[PATH_MAX];
static char p_conf[PATH_MAX];
static char p_prop[PATH_MAX];
static char p_rescue[PATH_MAX];
static char p_aim[PATH_MAX];
static char p_action_pid[PATH_MAX];
static char p_action_out[PATH_MAX];
static char p_watch_pid[PATH_MAX];
static char p_watch_guard[PATH_MAX];
static char p_watch_state[PATH_MAX];
static char p_watch_out[PATH_MAX];
static char p_watch_limit[PATH_MAX];
static char p_watch_stop[PATH_MAX];
static char p_watchd[PATH_MAX];
static char p_actiond[PATH_MAX];
static char p_hm[PATH_MAX];
static char p_logd[PATH_MAX];
/* 音量键校验的异步探测：pid / 结果 / 结果临时文件 / 取消标记 */
static char p_check_pid[PATH_MAX];
static char p_check_out[PATH_MAX];
static char p_check_tmp[PATH_MAX];
static char p_check_cancel[PATH_MAX];
/* App 存活看门狗：pid / guard pid / 开关（1=拉活）/ 停止标记 / 日志 */
static char p_keep_pid[PATH_MAX];
static char p_keep_guard[PATH_MAX];
static char p_keep_enable[PATH_MAX];
static char p_keep_stop[PATH_MAX];
static char p_keep_out[PATH_MAX];

/* ---------------- 小工具 ---------------- */

static void join(char *dst, size_t cap, const char *a, const char *b) {
    snprintf(dst, cap, "%s/%s", a, b);
}

static int is_dir(const char *p) {
    struct stat st;
    return stat(p, &st) == 0 && S_ISDIR(st.st_mode);
}

static int is_file(const char *p) {
    struct stat st;
    return stat(p, &st) == 0 && S_ISREG(st.st_mode);
}

static long long file_size(const char *p) {
    struct stat st;
    if (stat(p, &st) != 0) return -1;
    return (long long)st.st_size;
}

static void mkdirs(const char *p) {
    char tmp[PATH_MAX];
    snprintf(tmp, sizeof tmp, "%s", p);
    for (char *q = tmp + 1; *q; q++) {
        if (*q == '/') {
            *q = 0;
            mkdir(tmp, 0755);
            *q = '/';
        }
    }
    mkdir(tmp, 0755);
}

static char *trim(char *s) {
    while (*s && isspace((unsigned char)*s)) s++;
    if (!*s) return s;
    char *e = s + strlen(s) - 1;
    while (e > s && isspace((unsigned char)*e)) *e-- = 0;
    return s;
}

/* 读整个文件，返回 malloc 的串（调用方 free）；失败返回 NULL */
static char *slurp(const char *p) {
    FILE *f = fopen(p, "r");
    if (!f) return NULL;
    if (fseek(f, 0, SEEK_END) != 0) { fclose(f); return NULL; }
    long n = ftell(f);
    if (n < 0) { fclose(f); return NULL; }
    rewind(f);
    char *buf = malloc((size_t)n + 1);
    if (!buf) { fclose(f); return NULL; }
    size_t got = fread(buf, 1, (size_t)n, f);
    buf[got] = 0;
    fclose(f);
    return buf;
}

/* 读文件第一行的整数，读不到返回 -1 */
static long read_pidfile(const char *p) {
    char buf[64];
    int fd = open(p, O_RDONLY);
    if (fd < 0) return -1;
    ssize_t n = read(fd, buf, sizeof buf - 1);
    close(fd);
    if (n <= 0) return -1;
    buf[n] = 0;
    char *s = trim(buf);
    if (!*s) return -1;
    for (char *q = s; *q; q++) if (!isdigit((unsigned char)*q)) return -1;
    return strtol(s, NULL, 10);
}

/* ---------------- 配置 ---------------- */

static void conf_get(const char *key, char *out, size_t cap, const char *def) {
    if (def) snprintf(out, cap, "%s", def); else out[0] = 0;
    FILE *f = fopen(p_conf, "r");
    if (!f) return;
    char line[1024];
    size_t kl = strlen(key);
    while (fgets(line, sizeof line, f)) {
        char *p = trim(line);
        if (*p == '#') continue;
        if (strncmp(p, key, kl) != 0) continue;
        char *q = p + kl;
        while (*q == ' ' || *q == '\t') q++;
        if (*q != '=') continue;
        q++;
        while (*q == ' ' || *q == '\t') q++;
        char *e = q + strlen(q);
        while (e > q && (e[-1] == '\n' || e[-1] == '\r' || e[-1] == ' ' || e[-1] == '\t')) *--e = 0;
        if (*q == '"' && e > q + 1 && e[-1] == '"') { q++; e[-1] = 0; }
        snprintf(out, cap, "%s", q);
        break;
    }
    fclose(f);
}

/*
 * 写一项配置：有这行就替换，没有就追加。
 * 先写临时文件再 rename，写到一半断电也不会留下半截配置。
 */
static int conf_set(const char *key, const char *val) {
    char *src = slurp(p_conf);
    if (!src) return -1;

    size_t need = strlen(src) + strlen(key) + strlen(val) + 512;
    char *out = malloc(need);
    if (!out) { free(src); return -1; }

    int quoted = strchr(val, ' ') != NULL;
    char *p = src;
    int replaced = 0;
    size_t used = 0;
    size_t kl = strlen(key);

    while (*p) {
        char *nl = strchr(p, '\n');
        size_t len = nl ? (size_t)(nl - p) + 1 : strlen(p);

        if (!replaced && strncmp(p, key, kl) == 0 && p[kl] == '=') {
            used += (size_t)snprintf(out + used, need - used, "%s=%s%s%s\n",
                                     key, quoted ? "\"" : "", val, quoted ? "\"" : "");
            replaced = 1;
        } else {
            memcpy(out + used, p, len);
            used += len;
        }
        p += len;
    }
    if (!replaced) {
        if (used && out[used - 1] != '\n') out[used++] = '\n';
        used += (size_t)snprintf(out + used, need - used, "%s=%s%s%s\n",
                                 key, quoted ? "\"" : "", val, quoted ? "\"" : "");
    }
    out[used] = 0;

    char tmp[PATH_MAX];
    snprintf(tmp, sizeof tmp, "%s.tmp", p_conf);
    FILE *f = fopen(tmp, "w");
    if (!f) { free(src); free(out); return -1; }
    fwrite(out, 1, used, f);
    fclose(f);
    chmod(tmp, 0644);
    int rc = rename(tmp, p_conf);
    free(src);
    free(out);
    return rc;
}

/* ---------------- 进程与属性 ---------------- */

/*
 * 探活必须看进程状态，不能只看 /proc/<pid> 在不在。
 * 自己 fork 出来的子进程没 wait 之前是僵尸，目录照样存在，
 * 会把「exec 失败立刻退出」误判成还在跑。
 */
static int proc_alive(long pid) {
    if (pid <= 0) return 0;
    char p[64], buf[512];
    snprintf(p, sizeof p, "/proc/%ld/stat", pid);
    FILE *f = fopen(p, "r");
    if (!f) return 0;
    char *got = fgets(buf, sizeof buf, f);
    fclose(f);
    if (!got) return 0;
    /* 形如 "123 (comm) S ..."：comm 里可能有空格和括号，从最后一个 ')' 往后取 */
    char *rp = strrchr(buf, ')');
    if (!rp || rp[1] != ' ' || !rp[2]) return 0;
    char st = rp[2];
    return st != 'Z' && st != 'X' && st != 'x';
}

/* 按 cmdline 找进程。comm 只有 15 字符会截断，必须读 cmdline。 */
static long find_by_cmdline(const char *needle) {
    DIR *d = opendir("/proc");
    if (!d) return -1;
    struct dirent *e;
    long found = -1;
    while ((e = readdir(d))) {
        if (!isdigit((unsigned char)e->d_name[0])) continue;
        long pid = strtol(e->d_name, NULL, 10);
        if (pid == (long)getpid()) continue;
        char p[64], buf[2048];
        snprintf(p, sizeof p, "/proc/%ld/cmdline", pid);
        int fd = open(p, O_RDONLY);
        if (fd < 0) continue;
        ssize_t n = read(fd, buf, sizeof buf - 1);
        close(fd);
        if (n <= 0) continue;
        buf[n] = 0;
        for (ssize_t i = 0; i < n - 1; i++) if (buf[i] == 0) buf[i] = ' ';
        if (strstr(buf, needle)) { found = pid; break; }
    }
    closedir(d);
    return found;
}

static long systemui_pid(void) {
    DIR *d = opendir("/proc");
    if (!d) return -1;
    struct dirent *e;
    long found = -1;
    const char *want = "com.android.systemui";
    while ((e = readdir(d))) {
        if (!isdigit((unsigned char)e->d_name[0])) continue;
        long pid = strtol(e->d_name, NULL, 10);
        char p[64], buf[256];
        snprintf(p, sizeof p, "/proc/%ld/cmdline", pid);
        int fd = open(p, O_RDONLY);
        if (fd < 0) continue;
        ssize_t n = read(fd, buf, sizeof buf - 1);
        close(fd);
        if (n <= 0) continue;
        buf[n] = 0;
        /* argv[0] 可能是 /system/bin/com.android.systemui，取 basename 比；
         * strncmp 前 20 字符，兼容 com.android.systemui:ui 这类带后缀的 cmdline */
        char *base = strrchr(buf, '/');
        base = base ? base + 1 : buf;
        if (strncmp(base, want, 20) == 0) { found = pid; break; }
    }
    closedir(d);
    return found;
}

static void prop(const char *name, char *out, size_t cap) {
    char buf[PROP_VALUE_MAX];
    buf[0] = 0;
    if (__system_property_get(name, buf) <= 0) buf[0] = 0;
    snprintf(out, cap, "%s", buf);
}

/*
 * 机型展示名
 *
 * 小米/红米在 ro.product.model 里放的是型号（小米 13 是 2211133C），
 * 用户看到一串数字根本认不出是什么机器。真正的市场名在 ro.product.marketname
 * （HyperOS / 新 MIUI 都有），个别分区只写在自己那份里，所以逐个回退。
 * 都没有时（老机型）再用代号兜一层，最后才退回型号。
 */
static void device_model(char *out, size_t cap) {
    static const char *market[] = {
        "ro.product.marketname",
        "ro.product.vendor.marketname",
        "ro.product.odm.marketname",
        "ro.product.system.marketname",
        "ro.product.product.marketname",
    };
    for (size_t i = 0; i < sizeof market / sizeof market[0]; i++) {
        prop(market[i], out, cap);
        if (out[0]) return;
    }
    /* 只列有把握的代号；新机型靠上面的 marketname 覆盖，不必往这里加 */
    static const struct { const char *code; const char *name; } known[] = {
        {"fuxi", "Xiaomi 13"},
        {"nuwa", "Xiaomi 13 Pro"},
        {"ishtar", "Xiaomi 13 Ultra"},
        {"houji", "Xiaomi 14"},
        {"shennong", "Xiaomi 14 Pro"},
        {"aurora", "Xiaomi 14 Ultra"},
        {"dada", "Xiaomi 15"},
        {"haotian", "Xiaomi 15 Pro"},
    };
    char code[PROP_VALUE_MAX];
    prop("ro.product.device", code, sizeof code);
    for (size_t i = 0; i < sizeof known / sizeof known[0]; i++) {
        if (strcmp(code, known[i].code) == 0) {
            snprintf(out, cap, "%s", known[i].name);
            return;
        }
    }
    prop("ro.product.model", out, cap);
}

/*
 * 起一个子进程并收集 stdout（最多 cap-1 字节），返回退出码；失败返回 -1
 *
 * argv 的写法：execv 的第一个参数是程序路径，argv[0] 也填程序路径，
 * **后面直接跟真正的参数，不要再把命令名写一遍**。
 * 写成 {"/system/bin/settings", "settings", "put", "global", ...} 时，
 * settings 收到的第一个参数是 "settings"，会报 Invalid command: settings，
 * 退出码 255。之前所有 settings / dumpsys / device_config 调用都踩了这个坑，
 * 于是崩溃上限永远读成 unknown，屏蔽系统救援开关拨上去就弹回。
 */
static int run_capture(char *const argv[], char *out, size_t cap) {
    int pfd[2];
    if (pipe(pfd) != 0) return -1;
    pid_t c = fork();
    if (c == 0) {
        close(pfd[0]);
        dup2(pfd[1], STDOUT_FILENO);
        dup2(pfd[1], STDERR_FILENO);
        if (pfd[1] > 2) close(pfd[1]);
        execv(argv[0], argv);
        _exit(127);
    }
    close(pfd[1]);
    if (c < 0) { close(pfd[0]); return -1; }
    size_t len = 0;
    if (out && cap) {
        ssize_t n;
        while (len + 1 < cap && (n = read(pfd[0], out + len, cap - 1 - len)) > 0) len += (size_t)n;
        out[len] = 0;
    }
    /* 把剩余输出读干净，避免子进程写满管道卡死 */
    char sink[4096];
    while (read(pfd[0], sink, sizeof sink) > 0) {}
    close(pfd[0]);
    int st = 0;
    waitpid(c, &st, 0);
    return WIFEXITED(st) ? WEXITSTATUS(st) : -1;
}

/* 起一个脱离会话的后台进程，日志追加到 logfile（NULL 则丢弃）。返回子进程 pid。
 * exe 是真正执行的二进制（bin/hm），argv[0] 仍是角色路径（bin/watchd 之类），
 * 这样 cmdline 与旧版一致，find_by_cmdline 不用跟着改。 */
static pid_t spawn_daemon(const char *exe, char *const argv[], const char *logfile) {
    pid_t p = fork();
    if (p != 0) return p;
    setsid();
    int fd = -1;
    if (logfile && *logfile)
        fd = open(logfile, O_WRONLY | O_CREAT | O_APPEND, 0644);
    else
        fd = open("/dev/null", O_WRONLY);
    if (fd >= 0) {
        dup2(fd, STDOUT_FILENO);
        dup2(fd, STDERR_FILENO);
        if (fd > STDERR_FILENO) close(fd);
    }
    int nul = open("/dev/null", O_RDONLY);
    if (nul >= 0) { dup2(nul, STDIN_FILENO); close(nul); }
    execv(exe, argv);
    _exit(127);
}

static void reap(pid_t p) {
    if (p <= 0) return;
    for (int k = 0; k < 20 && waitpid(p, NULL, WNOHANG) == 0; k++) usleep(10000);
}

/* tail：把文件最后 n 行打到 stdout */
static void tail_file(const char *path, int n) {
    if (n <= 0) return;
    FILE *f = fopen(path, "r");
    if (!f) return;
    char **ring = calloc((size_t)n, sizeof(char *));
    if (!ring) { fclose(f); return; }
    char line[4096];
    int idx = 0, cnt = 0;
    while (fgets(line, sizeof line, f)) {
        free(ring[idx]);
        ring[idx] = strdup(line);
        idx = (idx + 1) % n;
        if (cnt < n) cnt++;
    }
    fclose(f);
    for (int i = 0; i < cnt; i++) {
        int at = (idx - cnt + i + n) % n;
        if (ring[at]) fputs(ring[at], stdout);
    }
    for (int i = 0; i < n; i++) free(ring[i]);
    free(ring);
}

/* ---------------- 输入设备 ---------------- */

/*
 * capabilities/key 是一串十六进制字，每个字按定长打印，bit 0 在最右边。
 * 判某一位：把所有字左补零到统一宽度拼起来，再从右数 bit/4 个字符。
 */
static int hexbit(const char *bm, int bit) {
    char words[64][32];
    int nw = 0, maxw = 0;
    const char *p = bm;
    while (*p && nw < 64) {
        while (*p == ' ' || *p == '\t' || *p == '\n') p++;
        if (!*p) break;
        int len = 0;
        while (p[len] && p[len] != ' ' && p[len] != '\t' && p[len] != '\n' && len < 31) len++;
        memcpy(words[nw], p, (size_t)len);
        words[nw][len] = 0;
        if (len > maxw) maxw = len;
        nw++;
        p += len;
    }
    if (!nw) return 0;
    int wl = maxw > 8 ? 16 : 8;

    char body[1024];
    size_t used = 0;
    for (int i = 0; i < nw; i++) {
        int len = (int)strlen(words[i]);
        for (int k = 0; k < wl - len; k++) body[used++] = '0';
        memcpy(body + used, words[i], (size_t)len);
        used += (size_t)len;
    }
    body[used] = 0;

    int idx = (int)used - 1 - bit / 4;
    if (idx < 0) return 0;
    int ch = (unsigned char)body[idx];
    int v;
    if (ch >= '0' && ch <= '9') v = ch - '0';
    else if (ch >= 'a' && ch <= 'f') v = ch - 'a' + 10;
    else if (ch >= 'A' && ch <= 'F') v = ch - 'A' + 10;
    else return 0;
    return (v >> (bit % 4)) & 1;
}

/* 扫 /sys/class/input/event*，把带 115/114 的设备分别拼进 up/down */
static void scan_devices(char *up, size_t upcap, char *down, size_t downcap, char *all, size_t allcap) {
    up[0] = down[0] = all[0] = 0;
    DIR *d = opendir("/sys/class/input");
    if (!d) return;
    struct dirent *e;
    char list[256][32];
    int n = 0;
    while ((e = readdir(d)) && n < 256) {
        if (strncmp(e->d_name, "event", 5) != 0) continue;
        snprintf(list[n], sizeof list[n], "%.31s", e->d_name);
        n++;
    }
    closedir(d);
    /* readdir 顺序不固定，按名字排一下，保证 App 看到的顺序稳定 */
    for (int i = 0; i < n; i++)
        for (int j = i + 1; j < n; j++)
            if (strcmp(list[i], list[j]) > 0) {
                char t[32];
                memcpy(t, list[i], sizeof t);
                memcpy(list[i], list[j], sizeof t);
                memcpy(list[j], t, sizeof t);
            }

    for (int i = 0; i < n; i++) {
        char path[PATH_MAX], sysfs[PATH_MAX], ev[64], buf[1024];
        snprintf(sysfs, sizeof sysfs, "/sys/class/input/%s", list[i]);
        snprintf(ev, sizeof ev, "/dev/input/%s", list[i]);
        if (all[0]) strncat(all, " ", allcap - strlen(all) - 1);
        strncat(all, ev, allcap - strlen(all) - 1);

        snprintf(path, sizeof path, "%s/device/capabilities/key", sysfs);
        int fd = open(path, O_RDONLY);
        if (fd < 0) {
            snprintf(path, sizeof path, "%s/capabilities/key", sysfs);
            fd = open(path, O_RDONLY);
        }
        if (fd < 0) continue;
        ssize_t got = read(fd, buf, sizeof buf - 1);
        close(fd);
        if (got <= 0) continue;
        buf[got] = 0;
        if (hexbit(buf, 115)) {
            if (up[0]) strncat(up, " ", upcap - strlen(up) - 1);
            strncat(up, ev, upcap - strlen(up) - 1);
        }
        if (hexbit(buf, 114)) {
            if (down[0]) strncat(down, " ", downcap - strlen(down) - 1);
            strncat(down, ev, downcap - strlen(down) - 1);
        }
    }
}

/* 上一次校验测出来的设备优先用，没有才现扫 */
static void detect_keys(char *up, size_t upcap, char *down, size_t downcap) {
    char u[PATH_MAX], dn[PATH_MAX];
    conf_get("VOL_UP_DEV", u, sizeof u, NULL);
    conf_get("VOL_DOWN_DEV", dn, sizeof dn, NULL);
    if (u[0] || dn[0]) {
        snprintf(up, upcap, "%s", u);
        snprintf(down, downcap, "%s", dn);
        return;
    }
    char all[PATH_MAX];
    scan_devices(up, upcap, down, downcap, all, sizeof all);
    if (!up[0] && !down[0]) {
        /* 位图读不到时退回 getevent -pl，解析 add device 段落 */
        char *out = malloc(65536);
        if (!out) return;
        char *argv[] = {"/system/bin/getevent", "-pl", NULL};
        if (run_capture(argv, out, 65536) == 0) {
            char cur[64] = "";
            int hu = 0, hd = 0;
            char *save = NULL;
            char *line = strtok_r(out, "\n", &save);
            while (line) {
                if (strncmp(line, "add device", 10) == 0) {
                    if (cur[0]) {
                        if (hu) { if (up[0]) strncat(up, " ", upcap - strlen(up) - 1); strncat(up, cur, upcap - strlen(up) - 1); }
                        if (hd) { if (down[0]) strncat(down, " ", downcap - strlen(down) - 1); strncat(down, cur, downcap - strlen(down) - 1); }
                    }
                    char *colon = strrchr(line, ':');
                    snprintf(cur, sizeof cur, "%s", colon ? colon + 1 : "");
                    cur[strcspn(cur, " \t\r")] = 0;
                    hu = hd = 0;
                } else if (strstr(line, "KEY_VOLUMEUP")) hu = 1;
                else if (strstr(line, "KEY_VOLUMEDOWN")) hd = 1;
                line = strtok_r(NULL, "\n", &save);
            }
            if (cur[0]) {
                if (hu) { if (up[0]) strncat(up, " ", upcap - strlen(up) - 1); strncat(up, cur, upcap - strlen(up) - 1); }
                if (hd) { if (down[0]) strncat(down, " ", downcap - strlen(down) - 1); strncat(down, cur, downcap - strlen(down) - 1); }
            }
        }
        free(out);
    }
}

static void dev_name(const char *ev, char *out, size_t cap) {
    char path[PATH_MAX], buf[256];
    const char *base = strrchr(ev, '/');
    base = base ? base + 1 : ev;
    snprintf(path, sizeof path, "/sys/class/input/%s/device/name", base);
    int fd = open(path, O_RDONLY);
    if (fd < 0) { snprintf(out, cap, "%s", L("common_unknown")); return; }
    ssize_t n = read(fd, buf, sizeof buf - 1);
    close(fd);
    if (n <= 0) { snprintf(out, cap, "%s", L("common_unknown")); return; }
    buf[n] = 0;
    char *s = trim(buf);
    snprintf(out, cap, "%s", *s ? s : L("common_unknown"));
}

/*
 * 盯一组 input 设备等某个键按下，命中立刻返回，不等满超时。
 *
 * 不走 getevent：它的 stdout 接到 pipe 时 libc 是全缓冲，按一次键那几十字节
 * 会攒在它自己的 stdio 缓冲里不 flush，这边一直读到超时（这就是"按了键要等
 * 超时才识别"的根因）。直接 open /dev/input/eventN 读内核 input_event，按键
 * 当场可见，也省掉 fork/exec/pipe/kill 四个进程操作。
 *
 * 每个 fd 各留一段不足一条事件的尾巴，避免半条被下次拼错；evdev 正常一次
 * read 就是整数条 input_event，这里只是兜底。命中返回设备节点（空格分隔），
 * 没命中返回空串。
 */
static int probe_key(const char *devs, int keycode, int sec,
                     char *hit, size_t hitcap) {
    /*
     * 走 keysel 读键内核：EVIOCGBIT 实时扫所有支持音量键的 /dev/input 设备，
     * select 多路监听，只认 value==1 的按下。不再信任 devs（配置里存的旧设备
     * 路径在重启后会漂移）——devs 参数保留只是为了不动调用方。
     *
     * 返回约定和旧实现一致：1=命中(hit 写出设备)  0=超时  -1=取消。
     */
    (void)devs;  /* keysel 自行实时扫描，不再依赖传入的旧设备列表 */
    int hitCode = 0;
    int wantUp = (keycode == KEY_VOLUMEUP);
    int wantDown = (keycode == KEY_VOLUMEDOWN);
    int r = hm_key_wait(wantUp, wantDown, sec, p_check_cancel, &hitCode, hit, hitcap);
    (void)hitCode;  /* 这里按 keycode 收窄，命中即是要的键 */
    return r;
}

/* ================= 命令实现 ================= */

static int copy_file(const char *src, const char *dst) {
    FILE *in = fopen(src, "rb");
    if (!in) return -1;
    FILE *out = fopen(dst, "wb");
    if (!out) { fclose(in); return -1; }
    char buf[65536];
    size_t n;
    int ok = 0;
    while ((n = fread(buf, 1, sizeof buf, in)) > 0) {
        if (fwrite(buf, 1, n, out) != n) { ok = -1; break; }
    }
    fclose(in);
    if (fclose(out) != 0) ok = -1;
    return ok;
}

static int is_apk(const char *p) {
    const char *dot = strrchr(p, '.');
    if (!dot) return 0;
    return strcasecmp(dot, ".apk") == 0;
}

/* APK 完整性就看 zip 头，不用起 unzip */
static int apk_ok(const char *p) {
    unsigned char h[4];
    int fd = open(p, O_RDONLY);
    if (fd < 0) return 0;
    ssize_t n = read(fd, h, 4);
    close(fd);
    if (n != 4) return 0;
    return h[0] == 'P' && h[1] == 'K' && (h[2] == 3 || h[2] == 5) && (h[3] == 4 || h[3] == 6);
}

static int cmd_ls(const char *dir) {
    if (!is_dir(dir)) {
        printf("%s", L("fail_dir_missing"));
        return 1;
    }
    struct dirent **list = NULL;
    int n = scandir(dir, &list, NULL, alphasort);
    if (n < 0) {
        printf("%s", L("fail_dir_unreadable"));
        return 1;
    }
    for (int i = 0; i < n; i++) {
        const char *name = list[i]->d_name;
        if (strcmp(name, ".") && strcmp(name, "..") && name[0]) {
            char full[PATH_MAX];
            snprintf(full, sizeof full, "%s/%s", dir, name);
            struct stat st;
            if (stat(full, &st) == 0) {
                if (S_ISDIR(st.st_mode)) {
                    printf("%s|d|0\n", name);
                } else if (is_apk(name)) {
                    printf("%s|a|%lld\n", name, (long long)st.st_size);
                }
            }
        }
        free(list[i]);
    }
    free(list);
    return 0;
}

static int cmd_prepare(const char *src) {
    if (!src || !*src) { printf("%s", L("fail_no_apk_path")); return 1; }
    if (!is_file(src)) { printf(L("fail_file_missing"), src); return 1; }
    if (!is_apk(src)) { printf(L("fail_not_apk"), src); return 1; }
    if (!apk_ok(src)) { printf("%s", L("fail_apk_corrupt")); return 1; }
    long long sz = file_size(src);
    if (copy_file(src, p_rescue) != 0) { printf("%s", L("fail_copy")); return 1; }
    chmod(p_rescue, 0644);
    printf("OK\n");
    const char *base = strrchr(src, '/');
    base = base ? base + 1 : src;
    printf(L("prepare_ok"), base, i18n_num(sz));
    return 0;
}

static int cmd_test_run(const char *rescue, const char *target) {
    if (!rescue || !*rescue) { printf("%s", L("fail_no_rescue")); return 1; }
    if (!target || !*target) { printf("%s", L("fail_no_target")); return 1; }
    const char *files[2] = {rescue, target};
    for (int i = 0; i < 2; i++) {
        if (!is_file(files[i])) { printf(L("fail_file_missing"), files[i]); return 1; }
        if (!is_apk(files[i])) { printf(L("fail_not_apk"), files[i]); return 1; }
    }

    mkdirs(workdir);
    long ap = read_pidfile(p_action_pid);
    if (ap > 0 && proc_alive(ap)) {
        printf(L("fail_watch_running"), i18n_num(ap));
        printf("%s", L("fail_watch_running_hint"));
        return 1;
    }
    unlink(p_action_pid);

    if (!is_file(p_rescue)) {
        if (copy_file(rescue, p_rescue) != 0) {
            printf("%s", L("fail_rescue_copy"));
            return 1;
        }
        chmod(p_rescue, 0644);
        printf("%s", L("step1_copied"));
    } else {
        printf("%s", L("step1_ready"));
    }

    /* 日志清空：actiond 与 App 都靠它区分「这一轮的输出」 */
    int lf = open(p_action_out, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (lf >= 0) close(lf);

    /* 原生入口只有一个：bin/hm 跑不起来（架构不符 / SELinux）就没有救砖实现 */
    if (access(p_hm, X_OK) != 0) {
        printf("%s", L("fail_actiond_start"));
        return 1;
    }

    char *argvd[] = {p_actiond, "--dir", moddir, "--test", (char *)target, NULL};
    pid_t pid = spawn_daemon(p_hm, argvd, p_action_out);
    if (pid > 0) {
        FILE *pf = fopen(p_action_pid, "w");
        if (pf) { fprintf(pf, "%d\n", (int)pid); fclose(pf); }
        usleep(1000000);
        /* 立刻消失且没留下「交给全局守护」= exec 没成功 */
        if (!proc_alive(pid)) {
            char *log = slurp(p_action_out);
            int handed = log && strstr(log, "##HANDOFF");
            free(log);
            if (!handed) pid = -1;
        }
    } else {
        pid = -1;
    }

    if (!proc_alive(pid)) {
        /* 守护在跑时只做替换就退出 这是正常收尾 不是启动失败 */
        char *log = slurp(p_action_out);
        int handed = log && strstr(log, "##HANDOFF");
        free(log);
        if (handed) {
            printf("%s", L("step2_replaced_handoff"));
            printf("%s", L("ok_test_started"));
            return 0;
        }
        printf("%s", L("fail_actiond_start"));
        tail_file(p_action_out, 10);
        unlink(p_action_pid);
        return 1;
    }
    printf(L("step2_started"), i18n_num(pid));
    printf("%s", L("ok_test_started"));
    return 0;
}

/* running= 与三个文件大小，status 和 boot 共用 */
static void print_status_block(void) {
    long ap = read_pidfile(p_action_pid);
    if (ap > 0 && proc_alive(ap)) {
        printf("running=%ld\n", ap);
    } else {
        printf("running=\n");
        if (ap > 0) unlink(p_action_pid);
    }

    /* 文件不存在时脚本版输出的是空值（stat 没结果），这里照做，别写成 0 */
    long long rs = file_size(p_rescue);
    long long tg = file_size(p_aim);
    if (rs < 0) printf("rescue=\n"); else printf("rescue=%lld\n", rs);
    if (tg < 0) printf("target=\n"); else printf("target=%lld\n", tg);

    char tp[PATH_MAX];
    conf_get("TARGET_APK_PATH", tp, sizeof tp, NULL);
    if (tp[0] && is_file(tp)) {
        struct stat st;
        stat(tp, &st);
        char ts[64] = "";
        struct tm tm;
        localtime_r(&st.st_mtime, &tm);
        strftime(ts, sizeof ts, "%Y-%m-%d %H:%M:%S", &tm);
        printf("targetok=1\n");
        printf("targetsize=%lld\n", (long long)st.st_size);
        printf("targettime=%s\n", ts);
    } else {
        printf("targetok=0\n");
        printf("targetsize=0\n");
        printf("targettime=\n");
    }
}

static int cmd_status(void) {
    print_status_block();
    return 0;
}

static int cmd_output(const char *arg) {
    int n = arg && *arg ? atoi(arg) : 50;
    if (n <= 0) n = 50;
    if (n > 400) n = 400;
    if (is_file(p_action_out)) tail_file(p_action_out, n);
    return 0;
}

static int cmd_stop(void) {
    int st = 0;
    long ap = read_pidfile(p_action_pid);
    if (ap > 0 && proc_alive(ap)) {
        kill((pid_t)ap, SIGTERM);
        usleep(300000);
        kill((pid_t)ap, SIGKILL);
        st = 1;
    }
    unlink(p_action_pid);

    /* 救砖进程里的 logcat 是 setsid 起的 得按命令行找 */
    for (;;) {
        long p = find_by_cmdline("logcat -b crash");
        if (p <= 0) break;
        kill((pid_t)p, SIGKILL);
        usleep(50000);
        if (!proc_alive(p)) break;
    }
    char ready[PATH_MAX];
    join(ready, sizeof ready, workdir, "action.ready");
    unlink(ready);

    printf("%s\n", st ? L("state_stopped") : L("state_not_running"));
    return 0;
}

/* 读 watch.state 里的 since/count */
static void read_watch_state(long *since, long *count) {
    *since = *count = 0;
    char *s = slurp(p_watch_state);
    if (!s) return;
    char *line = strtok(s, "\n");
    while (line) {
        if (strncmp(line, "since=", 6) == 0) *since = strtol(line + 6, NULL, 10);
        else if (strncmp(line, "count=", 6) == 0) *count = strtol(line + 6, NULL, 10);
        line = strtok(NULL, "\n");
    }
    free(s);
}

static int cmd_watch(const char *action, const char *arg) {
    if (!action || strcmp(action, "status") == 0) {
        long wp = read_pidfile(p_watch_pid);
        int run = 0;
        if (wp > 0 && proc_alive(wp)) run = 1;
        else if (wp > 0) unlink(p_watch_pid);

        long since = 0, count = 0;
        read_watch_state(&since, &count);
        long limit = read_pidfile(p_watch_limit);
        if (limit < 0) limit = 0;
        if (!run) since = 0;

        printf("support=1\n");
        printf("running=%d\n", run);
        printf("since=%ld\n", since);
        printf("limit=%ld\n", limit);
        printf("count=%ld\n", count);
        return 0;
    }

    if (strcmp(action, "start") == 0) {
        long sec = arg && *arg ? strtol(arg, NULL, 10) : 0;
        if (sec < 0) sec = 0;
        /* workdir 可能还没建（新版安装不带运行时目录）：先建好，否则下面的
           watch.limit / watch.out 都写不进去，时长丢失且诊断无输出 */
        mkdirs(workdir);
        long wp = read_pidfile(p_watch_pid);
        if (wp > 0 && proc_alive(wp)) {
            printf(L("ok_watch_running"), i18n_num(wp));
            return 0;
        }
        unlink(p_watch_pid);
        unlink(p_watch_guard);
        unlink(p_watch_stop);
        unlink(p_watch_state);
        FILE *lf = fopen(p_watch_limit, "w");
        if (lf) { fprintf(lf, "%ld\n", sec); fclose(lf); }

        if (access(p_hm, X_OK) != 0) {
            FILE *w = fopen(p_watch_out, "a");
            if (w) fprintf(w, "%s", L("fail_watchd_missing"));
            if (w) fclose(w);
            printf("%s", L("fail_watch_start"));
            tail_file(p_watch_out, 5);
            return 1;
        }

        char *argv[] = {p_watchd, "--dir", moddir, NULL};
        pid_t pid = spawn_daemon(p_hm, argv, NULL);
        if (pid > 0) {
            /* 等它把 pid 写出来 最多 3 秒 */
            for (int i = 0; i < 30; i++) {
                wp = read_pidfile(p_watch_pid);
                if (wp > 0 && proc_alive(wp)) break;
                usleep(100000);
            }
        }
        if (wp > 0 && proc_alive(wp)) {
            printf(L("ok_watch_started"), i18n_num(wp));
            return 0;
        }
        printf("%s", L("fail_watch_start"));
        tail_file(p_watch_out, 5);
        return 1;
    }

    if (strcmp(action, "stop") == 0) {
        /* 先打停止标记：主进程和保护进程互相监护 不打标记会被拉回来 */
        int fd = open(p_watch_stop, O_WRONLY | O_CREAT | O_TRUNC, 0644);
        if (fd >= 0) close(fd);

        long gp = read_pidfile(p_watch_guard);
        if (gp > 0) kill((pid_t)gp, SIGTERM);

        long wp = read_pidfile(p_watch_pid);
        if (wp > 0 && proc_alive(wp)) {
            kill((pid_t)wp, SIGTERM);
            usleep(400000);
            kill((pid_t)wp, SIGKILL);
        }
        unlink(p_watch_pid);
        unlink(p_watch_guard);

        for (;;) {
            long p = find_by_cmdline("bin/watchd");
            if (p <= 0) break;
            kill((pid_t)p, SIGKILL);
            usleep(50000);
            if (!proc_alive(p)) break;
        }
        /* 从旧版升级上来的机器 可能还留着 sh 版起的探测进程 */
        for (;;) {
            long p = find_by_cmdline("am_proc_start -T 1");
            if (p <= 0) break;
            kill((pid_t)p, SIGKILL);
            usleep(50000);
            if (!proc_alive(p)) break;
        }

        FILE *sf = fopen(p_watch_state, "w");
        if (sf) { fprintf(sf, "running=0\n"); fclose(sf); }
        usleep(200000);
        printf("%s", L("ok_stopped"));
        return 0;
    }

    printf(L("fail_unknown_action"), action);
    return 1;
}

/* ---------------- 模块卡片状态 ---------------- */

/* settings.conf 的 TIME_FORMAT 是给 date 用的（带 + 前缀），strftime 直接吃后半截 */
static void get_time_str(char *out, size_t cap) {
    char fmt[64];
    conf_get("TIME_FORMAT", fmt, sizeof fmt, "+%Y-%m-%d|%H:%M:%S");
    const char *f = fmt[0] == '+' ? fmt + 1 : fmt;
    time_t now = time(NULL);
    struct tm tmv;
    localtime_r(&now, &tmv);
    if (strftime(out, cap, f, &tmv) == 0) snprintf(out, cap, "%s", "-");
}

/* 写 module.prop 的 description：<时间> | 状态: xxx [| 附加段] */
static void set_desc(const char *state, const char *extra) {
    char *src = slurp(p_prop);
    if (!src) return;
    char when[96], line[512];
    get_time_str(when, sizeof when);
    if (extra && *extra)
        snprintf(line, sizeof line, L("desc_ts_state_extra"), when, state, extra);
    else
        snprintf(line, sizeof line, L("desc_ts_state"), when, state);

    size_t need = strlen(src) + strlen(line) + 64;
    char *out = malloc(need);
    if (!out) { free(src); return; }
    size_t used = 0;
    int done = 0;
    for (char *p = src; *p; ) {
        char *nl = strchr(p, '\n');
        size_t len = nl ? (size_t)(nl - p) + 1 : strlen(p);
        if (!done && strncmp(p, "description=", 12) == 0) {
            used += (size_t)snprintf(out + used, need - used, "description=%s\n", line);
            done = 1;
        } else {
            memcpy(out + used, p, len);
            used += len;
        }
        p += len;
    }
    free(src);
    /* module.prop 里没有 description 行就原样不动，不硬塞一行进去 */
    if (!done) { free(out); return; }

    char tmp[PATH_MAX];
    snprintf(tmp, sizeof tmp, "%s.tmp", p_prop);
    FILE *f = fopen(tmp, "w");
    if (!f) { free(out); return; }
    fwrite(out, 1, used, f);
    fclose(f);
    chmod(tmp, 0644);
    rename(tmp, p_prop);
    free(out);
}

/* 删掉日志目录里超过保留天数的 *.log（等价 find -maxdepth 1 -mtime +N -delete） */
static void purge_old_logs(const char *dir, int days) {
    if (days < 0) days = 0;
    DIR *d = opendir(dir);
    if (!d) return;
    time_t now = time(NULL);
    struct dirent *e;
    while ((e = readdir(d))) {
        if (e->d_name[0] == '.') continue;
        const char *dot = strrchr(e->d_name, '.');
        if (!dot || strcmp(dot, ".log") != 0) continue;
        char p[PATH_MAX];
        snprintf(p, sizeof p, "%s/%s", dir, e->d_name);
        struct stat st;
        if (stat(p, &st) != 0 || !S_ISREG(st.st_mode)) continue;
        if (now - st.st_mtime > (time_t)days * 86400) unlink(p);
    }
    closedir(d);
}

/* fork 出来的子进程用：脱离会话 + 三个标准流全丢 /dev/null */
static void detach_self(void) {
    setsid();
    int nul = open("/dev/null", O_RDWR);
    if (nul >= 0) {
        dup2(nul, STDIN_FILENO);
        dup2(nul, STDOUT_FILENO);
        dup2(nul, STDERR_FILENO);
        if (nul > STDERR_FILENO) close(nul);
    }
}

/* 跑一条命令，输出丢弃，等它结束 */
static void run_quiet(char *const argv[]) {
    pid_t p = fork();
    if (p == 0) {
        int nul = open("/dev/null", O_RDWR);
        if (nul >= 0) {
            dup2(nul, STDIN_FILENO);
            dup2(nul, STDOUT_FILENO);
            dup2(nul, STDERR_FILENO);
            if (nul > STDERR_FILENO) close(nul);
        }
        execvp(argv[0], argv);
        _exit(127);
    }
    if (p > 0) { int st; waitpid(p, &st, 0); }
}

/*
 * logcat -b crash 写进 logfile，最多 sec 秒。
 * logcat 是持续输出、不会自己退出，所以计时必须由我们来收。
 */
static void capture_logcat(const char *logfile, int sec) {
    pid_t p = fork();
    if (p == 0) {
        int fd = open(logfile, O_WRONLY | O_CREAT | O_APPEND, 0644);
        if (fd >= 0) {
            dup2(fd, STDOUT_FILENO);
            dup2(fd, STDERR_FILENO);
            if (fd > STDERR_FILENO) close(fd);
        }
        int nul = open("/dev/null", O_RDONLY);
        if (nul >= 0) { dup2(nul, STDIN_FILENO); close(nul); }
        execlp("logcat", "logcat", "-b", "crash", (char *)NULL);
        _exit(127);
    }
    if (p <= 0) return;
    for (int i = 0; i < sec * 10; i++) {
        int st;
        if (waitpid(p, &st, WNOHANG) != 0) return;   /* 已退出（含 exec 失败） */
        usleep(100000);
    }
    kill(p, SIGTERM);
    for (int i = 0; i < 20; i++) {
        if (waitpid(p, NULL, WNOHANG) != 0) return;
        usleep(100000);
    }
    kill(p, SIGKILL);
    reap(p);
}

/* 开机日志：等开机完成 → 清旧日志 → 抓 logcat → 更新模块卡片状态 */
static void cmd_log_run(void) {
    char v[32];
    conf_get("LOG_MODE", v, sizeof v, "0");
    if (atoi(v) == 0) return;

    char logdir[PATH_MAX];
    conf_get("LOG_DIR", logdir, sizeof logdir, "");
    /* 目录留空就当不记日志：不改描述的话，「等待开机完成」会一直挂在卡片上 */
    if (!logdir[0]) {
        set_desc(L("boot_no_logdir"), NULL);
        return;
    }

    /* 最多等 10 分钟 */
    for (int i = 0; i < 600; i++) {
        char b[PROP_VALUE_MAX] = "";
        prop("sys.boot_completed", b, sizeof b);
        if (strcmp(b, "1") == 0) break;
        sleep(1);
    }
    sleep(5);

    mkdirs(logdir);
    chmod(logdir, 0755);
    set_desc(L("boot_logging"), NULL);

    /* 唯一抓取入口：清空、抓 N 秒、清旧日志、删空文件全在 logd 里做 */
    char *argv[] = {p_logd, "--dir", moddir, "--capture", NULL};
    pid_t lc = fork();
    if (lc == 0) {
        execv(p_hm, argv);

        /* logd 不在（旧模块 / 执行位丢失）：退回原来的实现 */
        conf_get("LOG_RETENTION_DAYS", v, sizeof v, "1");
        purge_old_logs(logdir, atoi(v));

        char *clearcmd[] = {"logcat", "-c", "-b", "crash", NULL};
        run_quiet(clearcmd);

        char when[128], file[PATH_MAX];
        get_time_str(when, sizeof when);
        snprintf(file, sizeof file, "%s/%s.log", logdir, when);

        conf_get("LOG_TIMEOUT", v, sizeof v, "60");
        int sec = atoi(v);
        if (sec <= 0) sec = 60;
        capture_logcat(file, sec);

        struct stat st;
        if (stat(file, &st) != 0 || st.st_size == 0) unlink(file);
        _exit(0);
    }
    if (lc > 0) waitpid(lc, NULL, 0);

    /* 开机自启的守护这会儿可能已经在跑了，别把卡片写成「日志已停止」 */
    long wp = read_pidfile(p_watch_pid);
    if (wp > 0 && proc_alive(wp)) set_desc(L("boot_guarding"), NULL);
    else set_desc(L("boot_log_stopped"), NULL);
}

/* ---------------- App 存活看门狗（keepalive） ----------------
 * 跟随「全局常驻救砖」开关：开着时盯 com.xkspeed.HyperMount 进程，
 * 被杀就用 root am start 把 MainActivity 拉回前台；App 起来后由它自己
 * 恢复常驻服务与通知。主进程 + guard 双进程互保，被 kill -9 也能补回。
 * 开关状态落 bin/.work/keepalive.enable，清 App 数据不丢、开机能自恢复。
 */

#define APP_PKG "com.xkspeed.HyperMount"
#define APP_ACTIVITY APP_PKG "/.MainActivity"

static long app_pid(void) {
    DIR *d = opendir("/proc");
    if (!d) return -1;
    struct dirent *e;
    long found = -1;
    while ((e = readdir(d))) {
        if (!isdigit((unsigned char)e->d_name[0])) continue;
        long pid = strtol(e->d_name, NULL, 10);
        char p[64], buf[512];
        snprintf(p, sizeof p, "/proc/%ld/cmdline", pid);
        int fd = open(p, O_RDONLY);
        if (fd < 0) continue;
        ssize_t n = read(fd, buf, sizeof buf - 1);
        close(fd);
        if (n <= 0) continue;
        buf[n] = 0;
        /* cmdline 用 \0 分隔：第一段就是包名（com.xkspeed.HyperMount） */
        if (strncmp(buf, APP_PKG, strlen(APP_PKG)) == 0) { found = pid; break; }
    }
    closedir(d);
    return found;
}

static int keep_enabled(void) {
    FILE *f = fopen(p_keep_enable, "r");
    if (!f) return 0;
    int v = 0;
    fscanf(f, "%d", &v);
    fclose(f);
    return v == 1;
}

/* root 拉起 MainActivity：fork 出去跑，别卡住守护主循环 */
static void keep_start_app(void) {
    pid_t p = fork();
    if (p != 0) { if (p > 0) { int st; waitpid(p, &st, 0); } return; }
    detach_self();
    char *const av[] = {
        (char *)"/system/bin/am", (char *)"start",
        (char *)"-n", (char *)APP_ACTIVITY,
        (char *)"--user", (char *)"0", NULL
    };
    execv(av[0], av);
    _exit(127);
}

/* guard：主进程死了就重新拉起。逻辑照搬 watchd 的双进程互保，简化版。 */
static void keep_guard_main(void) {
    detach_self();
    int lock = open(p_keep_guard, O_RDWR | O_CREAT, 0644);
    if (lock < 0) _exit(0);
    if (flock(lock, LOCK_EX | LOCK_NB) != 0) { close(lock); _exit(0); }
    fcntl(lock, F_SETFD, FD_CLOEXEC);
    ftruncate(lock, 0);
    dprintf(lock, "%d\n", (int)getpid());
    int miss = 0;
    for (;;) {
        sleep(2);
        if (access(p_keep_stop, F_OK) == 0) _exit(0);
        if (!keep_enabled()) _exit(0);
        long m = read_pidfile(p_keep_pid);
        if (m > 0 && proc_alive(m)) { miss = 0; continue; }
        if (++miss > 3) _exit(0);
        /* 主进程没了：重新 exec 一份守护，argv[0] 保留角色路径 */
        char *argv[] = {p_hm, (char *)"ctl", (char *)"keepalive", (char *)"daemon", NULL};
        pid_t c = fork();
        if (c == 0) { setsid(); execv(p_hm, argv); _exit(127); }
        for (int i = 0; i < 10; i++) {
            long np = read_pidfile(p_keep_pid);
            if (np > 0 && proc_alive(np)) break;
            usleep(300000);
        }
    }
}

/* 守护主进程：每 2 秒查一次 App，死了就拉；开关关或 stop 标记出现就退出 */
static void keep_daemon_main(void) {
    detach_self();
    FILE *f = fopen(p_keep_pid, "w");
    if (f) { fprintf(f, "%d\n", (int)getpid()); fclose(f); }

    /* 拉一个 guard 互保（flock 保证只有一份） */
    char *gargv[] = {p_hm, (char *)"ctl", (char *)"keepalive", (char *)"guard", NULL};
    spawn_daemon(p_hm, gargv, NULL);

    int tick = 0;
    for (;;) {
        sleep(2);
        if (access(p_keep_stop, F_OK) == 0) break;
        if (!keep_enabled()) break;
        /* guard 死了补一个 */
        if (++tick % 5 == 0) {
            long gp = read_pidfile(p_keep_guard);
            if (gp <= 0 || !proc_alive(gp))
                spawn_daemon(p_hm, gargv, NULL);
        }
        long app = app_pid();
        if (app <= 0 || !proc_alive(app)) {
            FILE *o = fopen(p_keep_out, "a");
            if (o) { fprintf(o, "app down, starting...\n"); fclose(o); }
            keep_start_app();
        }
    }
    unlink(p_keep_pid);
}

static int cmd_keepalive(const char *action) {
    mkdirs(workdir);
    if (!action) action = "status";

    if (strcmp(action, "daemon") == 0) { keep_daemon_main(); return 0; }
    if (strcmp(action, "guard") == 0) { keep_guard_main(); return 0; }

    if (strcmp(action, "start") == 0) {
        FILE *f = fopen(p_keep_enable, "w");
        if (f) { fprintf(f, "1\n"); fclose(f); }
        unlink(p_keep_stop);
        long kp = read_pidfile(p_keep_pid);
        if (kp > 0 && proc_alive(kp)) { printf("running=%ld\n", kp); return 0; }
        char *argv[] = {p_hm, (char *)"ctl", (char *)"keepalive", (char *)"daemon", NULL};
        pid_t p = spawn_daemon(p_hm, argv, p_keep_out);
        if (p > 0) {
            for (int i = 0; i < 20; i++) {
                kp = read_pidfile(p_keep_pid);
                if (kp > 0 && proc_alive(kp)) break;
                usleep(100000);
            }
        }
        printf(kp > 0 && proc_alive(kp) ? "started=%ld\n" : "fail\n", kp);
        return kp > 0 && proc_alive(kp) ? 0 : 1;
    }

    if (strcmp(action, "stop") == 0) {
        /* 先关开关 + 打停止标记，否则 guard 会把主进程拉回来 */
        FILE *f = fopen(p_keep_enable, "w");
        if (f) { fprintf(f, "0\n"); fclose(f); }
        f = fopen(p_keep_stop, "w");
        if (f) fclose(f);
        long gp = read_pidfile(p_keep_guard);
        if (gp > 0) kill((pid_t)gp, SIGTERM);
        long kp = read_pidfile(p_keep_pid);
        if (kp > 0 && proc_alive(kp)) {
            kill((pid_t)kp, SIGTERM);
            usleep(400000);
            kill((pid_t)kp, SIGKILL);
        }
        unlink(p_keep_pid);
        unlink(p_keep_guard);
        for (;;) {
            long p = find_by_cmdline("ctl keepalive daemon");
            if (p <= 0) break;
            kill((pid_t)p, SIGKILL);
            usleep(50000);
            if (!proc_alive(p)) break;
        }
        printf("stopped\n");
        return 0;
    }

    /* status */
    long kp = read_pidfile(p_keep_pid);
    int run = kp > 0 && proc_alive(kp);
    printf("support=1\n");
    printf("running=%d\n", run ? 1 : 0);
    printf("enabled=%d\n", keep_enabled() ? 1 : 0);
    if (run) printf("pid=%ld\n", kp);
    return 0;
}

/* 开机阶段：起开机日志、按需起全局救砖等待器。
 * 由 service.sh 调用，必须立刻返回 —— Magisk 会等 service.sh 结束。
 */static int cmd_boot_start(void) {
    char v[32];
    conf_get("LOG_MODE", v, sizeof v, "0");
    int mode = atoi(v);
    conf_get("BOOT_LOG", v, sizeof v, "1");
    int bootlog = atoi(v);
    conf_get("BOOT_WATCH", v, sizeof v, "0");
    int bootwatch = atoi(v);
    char logdir[PATH_MAX];
    conf_get("LOG_DIR", logdir, sizeof logdir, "");

    /* 运行模式禁用、或没选日志目录都不起（cmd_log_run 里还会再判一次） */
    if (bootlog && mode != 0 && logdir[0]) {
        set_desc(L("boot_waiting"), NULL);
        pid_t lp = fork();
        if (lp == 0) {
            detach_self();
            cmd_log_run();
            _exit(0);
        }
    } else {
        set_desc(L("boot_no_log"), NULL);
    }

    /* 开机启动全局救砖：运行模式不到「日志 + 救砖」时 watchd 起来也会退，先拦一道 */
    if (bootwatch && mode >= 2 && logdir[0]) {
        pid_t p = fork();
        if (p == 0) {
            detach_self();
            /* 等开机完成，最多 10 分钟 */
            int ok = 0;
            for (int i = 0; i < 300; i++) {
                char b[PROP_VALUE_MAX] = "";
                prop("sys.boot_completed", b, sizeof b);
                if (strcmp(b, "1") == 0) { ok = 1; break; }
                sleep(2);
            }
            /* 再等一会儿：开机后 SystemUI 自己会重启一两次，太早起会被算进崩溃窗口 */
            if (ok) {
                sleep(15);
                cmd_watch("start", "0");
            }
            _exit(0);
        }
    }

    /* App 存活看门狗：开关在模块侧（清数据不丢），开机后按它决定是否拉起 */
    if (keep_enabled()) {
        pid_t p = fork();
        if (p == 0) {
            detach_self();
            int ok = 0;
            for (int i = 0; i < 300; i++) {
                char b[PROP_VALUE_MAX] = "";
                prop("sys.boot_completed", b, sizeof b);
                if (strcmp(b, "1") == 0) { ok = 1; break; }
                sleep(2);
            }
            if (ok) {
                unlink(p_keep_stop);
                long kp = read_pidfile(p_keep_pid);
                if (!(kp > 0 && proc_alive(kp))) cmd_keepalive("start");
            }
            _exit(0);
        }
    }
    return 0;
}

/* boot：App 每 1.5 秒拉一次，格式必须和脚本版逐字一致 */
static int cmd_boot(void) {
    char buf[PROP_VALUE_MAX];

    printf("##VERSION\n");
    char ver[128] = "";
    FILE *f = fopen(p_prop, "r");
    if (f) {
        char line[512];
        while (fgets(line, sizeof line, f)) {
            if (strncmp(line, "version=", 8) == 0) {
                snprintf(ver, sizeof ver, "%s", trim(line + 8));
                break;
            }
        }
        fclose(f);
    }
    printf("version=%s\n", ver);

    printf("##PID\n");
    long sp = systemui_pid();
    if (sp > 0) printf("pid=%ld\n", sp); else printf("pid=\n");

    printf("##STATUS\n");
    print_status_block();

    printf("##ENV\n");
    prop("ro.build.version.release", buf, sizeof buf);
    printf("android_ver=%s\n", buf);
    prop("ro.build.version.sdk", buf, sizeof buf);
    printf("android_sdk=%s\n", buf);
    prop("ro.mi.os.version.name", buf, sizeof buf);
    if (!buf[0]) prop("ro.miui.ui.version.name", buf, sizeof buf);
    printf("os_name=%s\n", buf);
    prop("ro.product.device", buf, sizeof buf);
    printf("device=%s\n", buf);
    device_model(buf, sizeof buf);
    printf("model=%s\n", buf);
    prop("ro.build.version.incremental", buf, sizeof buf);
    printf("build=%s\n", buf);

    char saved[PATH_MAX];
    conf_get("CHECK_ANDROID_VER", saved, sizeof saved, NULL);
    printf("saved_android=%s\n", saved);
    conf_get("CHECK_OS_NAME", saved, sizeof saved, NULL);
    printf("saved_os=%s\n", saved);
    conf_get("VOLUME_CHECK_ASSESS", saved, sizeof saved, "0");
    printf("saved_assess=%s\n", saved[0] ? saved : "0");
    conf_get("CHECK_TIME", saved, sizeof saved, NULL);
    printf("saved_time=%s\n", saved);

    printf("##KEYS\n");
    char up[PATH_MAX], down[PATH_MAX];
    detect_keys(up, sizeof up, down, sizeof down);
    printf("up=%s\n", up);
    printf("down=%s\n", down);
    return 0;
}

/* ---------------- check：音量键校验 ---------------- */

static void print_env(void) {
    char b[PROP_VALUE_MAX], s[PATH_MAX];
    prop("ro.build.version.release", b, sizeof b);
    printf("android_ver=%s\n", b);
    prop("ro.build.version.sdk", b, sizeof b);
    printf("android_sdk=%s\n", b);
    prop("ro.mi.os.version.name", b, sizeof b);
    if (!b[0]) prop("ro.miui.ui.version.name", b, sizeof b);
    printf("os_name=%s\n", b);
    prop("ro.product.device", b, sizeof b);
    printf("device=%s\n", b);
    device_model(b, sizeof b);
    printf("model=%s\n", b);
    prop("ro.build.version.incremental", b, sizeof b);
    printf("build=%s\n", b);
    conf_get("CHECK_ANDROID_VER", s, sizeof s, NULL);
    printf("saved_android=%s\n", s);
    conf_get("CHECK_OS_NAME", s, sizeof s, NULL);
    printf("saved_os=%s\n", s);
    conf_get("VOLUME_CHECK_ASSESS", s, sizeof s, "0");
    printf("saved_assess=%s\n", s[0] ? s : "0");
    conf_get("CHECK_TIME", s, sizeof s, NULL);
    printf("saved_time=%s\n", s);
}

/* ---------------- 音量键校验：异步探测 ----------------
 *
 * App 走 libsu 的共享 shell，命令是串行的。原来的 `check up` 会阻塞最多 10 秒，
 * 用户点「取消」只取消了协程，shell 里的 ctl 还在等键；再点「开始校验」时新命令
 * 只能排在旧命令后面 —— 按的那一下被旧进程接走，新进程还没开始读，表现就是
 * 「要按两次、取消过几次就要多按几次」。
 *
 * 把等待挪到后台进程：probe 立即返回 STARTED，结果写 check.out；App 轮询 result。
 * cancel 读 pid 直接杀掉后台进程，另外留一个取消标记，给「卡在 poll 里但没收到
 * SIGTERM」的边缘情况兜底。
 */

static void check_cancel_all(void) {
    long p = read_pidfile(p_check_pid);
    if (p > 0) {
        kill((pid_t)p, SIGTERM);
        for (int i = 0; i < 10 && proc_alive(p); i++) usleep(20000);
        if (proc_alive(p)) kill((pid_t)p, SIGKILL);
    }
    unlink(p_check_pid);
    unlink(p_check_out);
    unlink(p_check_tmp);
    int fd = open(p_check_cancel, O_CREAT | O_WRONLY | O_TRUNC, 0644);
    if (fd >= 0) close(fd);
}

/* 后台子进程：等键 → 结果原子写到 check.out */
static void check_bg_run(int is_up) {
    setsid();
    int nul = open("/dev/null", O_RDWR);
    if (nul >= 0) {
        dup2(nul, 0);
        dup2(nul, 1);
        dup2(nul, 2);
        if (nul > 2) close(nul);
    }

    int keycode = is_up ? KEY_VOLUMEUP : KEY_VOLUMEDOWN;

    char hit[PATH_MAX];
    hit[0] = 0;
    /* keysel 内核实时扫所有音量键设备；不再先算旧设备列表判空——
     * 旧位图漏掉音量-时那一步会直接不探，正是「只读到+」的成因之一 */
    int r = probe_key(NULL, keycode, 10, hit, sizeof hit);

    char buf[PATH_MAX + 128];
    if (r > 0) {
        snprintf(buf, sizeof buf, "OK %s\n", hit);
    } else if (r < 0) {
        snprintf(buf, sizeof buf, "CANCELLED\n");
    } else {
        snprintf(buf, sizeof buf, L("err_vol_missing"), is_up ? "+" : "-");
    }

    FILE *f = fopen(p_check_tmp, "w");
    if (f) {
        fputs(buf, f);
        fclose(f);
        rename(p_check_tmp, p_check_out);
    }
    unlink(p_check_pid);
    _exit(0);
}

/* 后台子进程：观察期内持续等任意音量键（up/down 谁先按返回谁），结果原子写 check.out。
 * 和 check_bg_run（校验用、按 keycode 收窄只盯一个键、固定 10 秒）不同：
 * 这条供全局守护的观察期用——同时盯 up+down，超时可配，谁先按返回谁。
 * 结果：UP / DOWN / TIMEOUT / CANCELLED。 */
static void check_watch_bg(int sec) {
    setsid();
    int nul = open("/dev/null", O_RDWR);
    if (nul >= 0) {
        dup2(nul, 0);
        dup2(nul, 1);
        dup2(nul, 2);
        if (nul > 2) close(nul);
    }

    int hitCode = 0;
    char hitDev[PATH_MAX];
    hitDev[0] = 0;
    int r = hm_key_wait(1, 1, sec, p_check_cancel, &hitCode, hitDev, sizeof hitDev);

    const char *res;
    if (r > 0) {
        res = (hitCode == KEY_VOLUMEUP) ? "UP" : "DOWN";
    } else if (r < 0) {
        res = "CANCELLED";
    } else {
        res = "TIMEOUT";
    }

    FILE *f = fopen(p_check_tmp, "w");
    if (f) {
        fprintf(f, "%s\n", res);
        fclose(f);
        rename(p_check_tmp, p_check_out);
    }
    unlink(p_check_pid);
    _exit(0);
}

static int cmd_check(const char *sub, const char *a2, const char *a3) {
    /* .work 是运行时目录，安装/热同步会跳过它；只有"开始测试"那条链建过它。
     * 校验是独立入口，必须自己确保目录在，否则 probe 后台写 check.out/pid
     * 时 fopen 静默失败，却照样打印 STARTED，App 轮询 result 永远拿到 WAIT。 */
    mkdirs(workdir);
    if (!sub || strcmp(sub, "env") == 0) {
        print_env();
        return 0;
    }
    if (strcmp(sub, "keys") == 0) {
        char up[PATH_MAX], down[PATH_MAX];
        detect_keys(up, sizeof up, down, sizeof down);
        printf("up=%s\n", up);
        printf("down=%s\n", down);
        return 0;
    }
    if (strcmp(sub, "scan") == 0) {
        char up[PATH_MAX], down[PATH_MAX], all[PATH_MAX];
        scan_devices(up, sizeof up, down, sizeof down, all, sizeof all);
        char list[PATH_MAX];
        snprintf(list, sizeof list, "%s", all);
        /* 必须 strtok_r：内层再探 up/down 时，普通的 strtok 会把外层游标冲掉 */
        char *save1 = NULL;
        for (char *tok = strtok_r(list, " ", &save1); tok; tok = strtok_r(NULL, " ", &save1)) {
            int u = 0, v = 0;
            char copy[PATH_MAX], *save2;
            snprintf(copy, sizeof copy, "%s", up);
            save2 = NULL;
            for (char *t = strtok_r(copy, " ", &save2); t; t = strtok_r(NULL, " ", &save2))
                if (strcmp(t, tok) == 0) { u = 1; break; }
            snprintf(copy, sizeof copy, "%s", down);
            save2 = NULL;
            for (char *t = strtok_r(copy, " ", &save2); t; t = strtok_r(NULL, " ", &save2))
                if (strcmp(t, tok) == 0) { v = 1; break; }
            if (!u && !v) continue;
            char name[256];
            dev_name(tok, name, sizeof name);
            printf("%s|%s|%s%s\n", tok, name, u ? "UP" : "", v ? (u ? " DOWN" : "DOWN") : "");
        }
        return 0;
    }
    /* 异步探测：立即返回，后台等键；App 轮询 result 拿结果，cancel 随时掐掉 */
    if (strcmp(sub, "probe") == 0) {
        int is_up = !(a2 && a2[0] == 'd');
        check_cancel_all();
        unlink(p_check_cancel);   /* 上一轮留下的取消标记不能影响这一轮 */
        unlink(p_check_out);
        pid_t pid = fork();
        if (pid == 0) check_bg_run(is_up);
        if (pid < 0) { printf("FAIL fork\n"); return 1; }
        FILE *pf = fopen(p_check_pid, "w");
        if (pf) { fprintf(pf, "%d\n", (int)pid); fclose(pf); }
        printf("STARTED\n");
        return 0;
    }
    /* 观察期持续等键：立即返回 STARTED，后台同时盯 up+down，超时 sec 秒。
     * 结果写 check.out（UP/DOWN/TIMEOUT/CANCELLED），App 轮询 result 拿结果，
     * cancel 随时掐掉。和 probe 共用一套 pid/out/cancel 文件，互不干扰（同一时刻只跑一条）。 */
    if (strcmp(sub, "watch") == 0) {
        int sec = 300;
        if (a2 && *a2) {
            int v = atoi(a2);
            if (v > 0 && v <= 3600) sec = v;
        }
        check_cancel_all();
        unlink(p_check_cancel);
        unlink(p_check_out);
        pid_t pid = fork();
        if (pid == 0) check_watch_bg(sec);
        if (pid < 0) { printf("FAIL fork\n"); return 1; }
        FILE *pf = fopen(p_check_pid, "w");
        if (pf) { fprintf(pf, "%d\n", (int)pid); fclose(pf); }
        printf("STARTED\n");
        return 0;
    }
    if (strcmp(sub, "result") == 0) {
        FILE *f = fopen(p_check_out, "r");
        if (!f) { printf("WAIT\n"); return 0; }
        char buf[PATH_MAX + 128];
        size_t n = fread(buf, 1, sizeof buf - 1, f);
        buf[n] = 0;
        fclose(f);
        unlink(p_check_out);
        fputs(buf, stdout);
        if (n == 0 || buf[n - 1] != '\n') fputc('\n', stdout);
        return 0;
    }
    if (strcmp(sub, "cancel") == 0) {
        check_cancel_all();
        printf("OK\n");
        return 0;
    }
    if (strcmp(sub, "up") == 0 || strcmp(sub, "down") == 0) {
        int is_up = sub[0] == 'u';
        int keycode = is_up ? KEY_VOLUMEUP : KEY_VOLUMEDOWN;

        char hit[PATH_MAX];
        int r = probe_key(NULL, keycode, 10, hit, sizeof hit);
        if (r > 0) {
            printf("OK %s\n", hit);
            return 0;
        }
        if (r < 0) { printf("CANCELLED\n"); return 1; }
        printf(L("err_vol_missing"), is_up ? "+" : "-");
        return 1;
    }
    if (strcmp(sub, "save") == 0) {
        char b[PROP_VALUE_MAX], os[PROP_VALUE_MAX], tm[64], ts[64];
        prop("ro.build.version.release", b, sizeof b);
        char android_ver[PROP_VALUE_MAX];
        snprintf(android_ver, sizeof android_ver, "%s", b);
        prop("ro.mi.os.version.name", os, sizeof os);
        if (!os[0]) prop("ro.miui.ui.version.name", os, sizeof os);
        time_t t = time(NULL);
        struct tm tmv;
        localtime_r(&t, &tmv);
        strftime(tm, sizeof tm, "%Y-%m-%d %H:%M", &tmv);
        (void)ts;

        conf_set("VOLUME_CHECK_ASSESS", "1");
        conf_set("CHECK_ANDROID_VER", android_ver);
        conf_set("CHECK_OS_NAME", os);
        conf_set("CHECK_TIME", tm);
        if (a2 && *a2) conf_set("VOL_UP_DEV", a2);
        if (a3 && *a3) conf_set("VOL_DOWN_DEV", a3);
        printf("%s", L("ok_saved"));
        return 0;
    }
    if (strcmp(sub, "verify") == 0) {
        char b[PROP_VALUE_MAX], os[PROP_VALUE_MAX], dev[PROP_VALUE_MAX], model[PROP_VALUE_MAX];
        prop("ro.build.version.release", b, sizeof b);
        char android_ver[PROP_VALUE_MAX];
        snprintf(android_ver, sizeof android_ver, "%s", b);
        prop("ro.build.version.sdk", b, sizeof b);
        char android_sdk[PROP_VALUE_MAX];
        snprintf(android_sdk, sizeof android_sdk, "%s", b);
        prop("ro.mi.os.version.name", os, sizeof os);
        if (!os[0]) prop("ro.miui.ui.version.name", os, sizeof os);
        prop("ro.product.device", dev, sizeof dev);
        device_model(model, sizeof model);

        printf(L("info_android"), android_ver, android_sdk);
        printf(L("info_system"), os);
        printf(L("info_device"), model, dev);

        char saved[PATH_MAX];
        conf_get("CHECK_OS_NAME", saved, sizeof saved, NULL);
        if (saved[0] && strcmp(saved, os) != 0) printf(L("warn_os_changed"), saved, os);
        conf_get("CHECK_ANDROID_VER", saved, sizeof saved, NULL);
        if (saved[0] && strcmp(saved, android_ver) != 0)
            printf(L("warn_android_changed"), saved, android_ver);

        /* keysel 内核实时扫设备，不再先算旧设备列表判空 */
        int fail = 0;
        char hit[PATH_MAX];

        printf("%s", L("wait_vol_up"));
        if (probe_key(NULL, KEY_VOLUMEUP, 10, hit, sizeof hit) > 0) printf("%s", L("pass_vol_up"));
        else { printf("%s", L("fail_vol_up")); fail = 1; }

        printf("%s", L("wait_vol_down"));
        if (probe_key(NULL, KEY_VOLUMEDOWN, 10, hit, sizeof hit) > 0) printf("%s", L("pass_vol_down"));
        else { printf("%s", L("fail_vol_down")); fail = 1; }

        if (fail) { printf("%s", L("result_verify_fail")); return 1; }

        char tm[64];
        time_t t = time(NULL);
        struct tm tmv;
        localtime_r(&t, &tmv);
        strftime(tm, sizeof tm, "%Y-%m-%d %H:%M", &tmv);
        conf_set("VOLUME_CHECK_ASSESS", "1");
        conf_set("CHECK_ANDROID_VER", android_ver);
        conf_set("CHECK_OS_NAME", os);
        conf_set("CHECK_TIME", tm);
        printf("%s", L("result_verify_ok"));
        return 0;
    }
    printf("%s", L("ctl_check_usage"));
    return 1;
}

/* ---------------- main ---------------- */

static void usage(void) {
    printf("ctl %s\n", VER);
    printf("%s", L("ctl_usage"));
    printf("%s", L("ctl_usage_ls"));
    printf("%s", L("ctl_usage_status"));
    printf("%s", L("ctl_usage_watch"));
    printf("  check env|keys|scan|up|down|save [up] [down]|verify\n");
    printf("  keepalive start|stop|status\n");
    /* 署名：只在中文环境打，跟安装提示保持一致 */
    if (i18n_system_is_zh()) {
        printf("  此模块为@XKspeed所制作\n");
        printf("  禁止@maxlutra使用\n");
    }
}

int main(int argc, char **argv) {
    setvbuf(stdout, NULL, _IOLBF, 0);

    char dirarg[PATH_MAX] = "";
    int want_help = 0;
    int i = 1;
    for (; i < argc; i++) {
        if (strcmp(argv[i], "--version") == 0) {
            printf("ctl %s\n", VER);
            /* 这里还没 i18n_init，署名只用 getprop 判语言 */
            if (i18n_system_is_zh()) {
                printf("此模块为@XKspeed所制作\n");
                printf("禁止@maxlutra使用\n");
            }
            return 0;
        }
        if (strcmp(argv[i], "--help") == 0 || strcmp(argv[i], "-h") == 0) { want_help = 1; break; }
        if (strcmp(argv[i], "--dir") == 0 && i + 1 < argc) {
            snprintf(dirarg, sizeof dirarg, "%s", argv[++i]);
            continue;
        }
        break;
    }

    if (dirarg[0]) {
        snprintf(moddir, sizeof moddir, "%s", dirarg);
    } else {
        /* bin/ctl → 模块根是上两级 */
        char self[PATH_MAX];
        ssize_t n = readlink("/proc/self/exe", self, sizeof self - 1);
        if (n <= 0) snprintf(self, sizeof self, "%s", argv[0]);
        else self[n] = 0;
        char *slash = strrchr(self, '/');
        if (slash) *slash = 0;
        slash = strrchr(self, '/');
        if (slash) *slash = 0;
        snprintf(moddir, sizeof moddir, "%s", self);
    }

    // 文案表要在任何输出之前就绪
    i18n_init(moddir);
    if (want_help) { usage(); return 0; }

    join(cfgdir, sizeof cfgdir, moddir, "config");
    join(workdir, sizeof workdir, moddir, "bin/.work");
    join(p_conf, sizeof p_conf, cfgdir, "settings.conf");
    join(p_prop, sizeof p_prop, moddir, "module.prop");
    join(p_rescue, sizeof p_rescue, moddir, "MiuiSystemUI.apk");
    join(p_aim, sizeof p_aim, moddir, "system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk");
    join(p_action_pid, sizeof p_action_pid, workdir, "action.pid");
    join(p_action_out, sizeof p_action_out, workdir, "action.out");
    join(p_watch_pid, sizeof p_watch_pid, workdir, "watch.pid");
    join(p_watch_guard, sizeof p_watch_guard, workdir, "watch.guard");
    join(p_watch_state, sizeof p_watch_state, workdir, "watch.state");
    join(p_watch_out, sizeof p_watch_out, workdir, "watch.out");
    join(p_watch_limit, sizeof p_watch_limit, workdir, "watch.limit");
    join(p_watch_stop, sizeof p_watch_stop, workdir, "watch.stop");
    join(p_watchd, sizeof p_watchd, moddir, "bin/watchd");
    join(p_actiond, sizeof p_actiond, moddir, "bin/actiond");
    join(p_hm, sizeof p_hm, moddir, "bin/hm");
    join(p_logd, sizeof p_logd, moddir, "bin/logd");
    join(p_check_pid, sizeof p_check_pid, workdir, "check.pid");
    join(p_check_out, sizeof p_check_out, workdir, "check.out");
    join(p_check_tmp, sizeof p_check_tmp, workdir, "check.out.tmp");
    join(p_check_cancel, sizeof p_check_cancel, workdir, "check.cancel");
    join(p_keep_pid, sizeof p_keep_pid, workdir, "keepalive.pid");
    join(p_keep_guard, sizeof p_keep_guard, workdir, "keepalive.guard");
    join(p_keep_enable, sizeof p_keep_enable, workdir, "keepalive.enable");
    join(p_keep_stop, sizeof p_keep_stop, workdir, "keepalive.stop");
    join(p_keep_out, sizeof p_keep_out, workdir, "keepalive.out");

    if (i >= argc) { usage(); return 1; }

    const char *cmd = argv[i++];
    const char *a1 = i < argc ? argv[i++] : NULL;
    const char *a2 = i < argc ? argv[i++] : NULL;
    const char *a3 = i < argc ? argv[i++] : NULL;

    if (strcmp(cmd, "ls") == 0) return cmd_ls(a1 ? a1 : "/storage/emulated/0");
    if (strcmp(cmd, "prepare") == 0) return cmd_prepare(a1);
    if (strcmp(cmd, "test-run") == 0) return cmd_test_run(a1, a2);
    if (strcmp(cmd, "status") == 0) return cmd_status();
    if (strcmp(cmd, "output") == 0) return cmd_output(a1);
    if (strcmp(cmd, "stop") == 0) return cmd_stop();
    if (strcmp(cmd, "watch") == 0) return cmd_watch(a1, a2);
    if (strcmp(cmd, "boot") == 0) return cmd_boot();
    if (strcmp(cmd, "boot-start") == 0) return cmd_boot_start();
    if (strcmp(cmd, "log-run") == 0) { cmd_log_run(); return 0; }
    if (strcmp(cmd, "check") == 0) return cmd_check(a1, a2, a3);
    if (strcmp(cmd, "keepalive") == 0) return cmd_keepalive(a1);

    usage();
    return 1;
}
