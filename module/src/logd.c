/*
 * logd —— 模块里唯一的日志抓取进程
 *
 * 以前三处各自 fork logcat：ctl 的开机日志、actiond 的救砖日志、watchd 的
 * 每次重启 dump。同一次崩溃可能被两处同时抓，文件名还会撞在一起。
 *
 * 现在全部走这里，用 scripts/.work/logd.lock 的 flock 保证同一时刻只有
 * 一个实例在抓；拿不到锁的低优先级请求直接退出，天然不会重复。
 *
 * 三种模式：
 *   --capture [秒]        清空 crash buffer，抓 N 秒（默认读 LOG_TIMEOUT）
 *   --dump               把当前 crash buffer dump 一次（每次界面重启用）
 *   --stream <文件>       持续抓，写给 actiond 判 fatal；配 --clear 先清空
 *
 * 优先级：stream（救砖）会写 .work/logd.preempt，capture 看到就提前收尾，
 * 免得开机那 60 秒把一次救砖的日志挤掉。dump 是瞬时的，撞上就跳过。
 *
 * 用法：
 *   logd --dir <模块根> --capture [秒]
 *   logd --dir <模块根> --dump
 *   logd --dir <模块根> --stream <输出文件> [--clear]
 *   logd --version / --help
 */
#define _GNU_SOURCE
#include <ctype.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/file.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif

#define VERSION "1.0"

/* capture 每 100ms 查一次 preempt，最多 200ms 就让位，等 5 秒足够 */
#define PREEMPT_WAIT_MS 5000

static char moddir[PATH_MAX];
static char cfgdir[PATH_MAX];
static char workdir[PATH_MAX];

static char p_lock[PATH_MAX];
static char p_preempt[PATH_MAX];

static char LOG_DIR[PATH_MAX] = "";
static char TIME_FMT[128] = "+%Y-%m-%d|%H:%M:%S";
static int LOG_MODE = 0;
static int RETENTION = 1;
static int LOG_TIMEOUT = 60;

/* stream 模式收到停止信号：把 logcat 一起收掉 */
static volatile sig_atomic_t quit = 0;

static void on_term(int sig) {
    (void)sig;
    quit = 1;
}

/* ---------------- 小工具 ---------------- */

static void msleep(int ms) {
    struct timespec ts;
    ts.tv_sec = ms / 1000;
    ts.tv_nsec = (long)(ms % 1000) * 1000000L;
    nanosleep(&ts, NULL);
}

static void join(char *dst, size_t n, const char *dir, const char *name) {
    snprintf(dst, n, "%s/%s", dir, name);
}

/* key= 后面的值：去首尾空白和成对引号 */
static int conf_val(const char *line, const char *key, char *dst, size_t n) {
    size_t kl = strlen(key);
    if (strncmp(line, key, kl) != 0 || line[kl] != '=') return 0;
    const char *v = line + kl + 1;
    while (*v == ' ' || *v == '\t') v++;
    size_t m = strlen(v);
    while (m > 0 && (v[m - 1] == '\n' || v[m - 1] == '\r' ||
                     v[m - 1] == ' ' || v[m - 1] == '\t')) m--;
    if (m >= 2 && ((v[0] == '"' && v[m - 1] == '"') || (v[0] == '\'' && v[m - 1] == '\''))) {
        v++;
        m -= 2;
    }
    if (m >= n) m = n - 1;
    memcpy(dst, v, m);
    dst[m] = 0;
    return 1;
}

static void load_config(void) {
    char path[PATH_MAX];
    join(path, sizeof path, cfgdir, "settings.conf");
    FILE *f = fopen(path, "r");
    if (!f) return;
    char line[512];
    while (fgets(line, sizeof line, f)) {
        char *p = line;
        while (*p == ' ' || *p == '\t') p++;
        if (*p == '#' || *p == '\n' || !*p) continue;
        int v = 0;
        char sv[PATH_MAX];
        if (sscanf(p, "LOG_MODE=%d", &v) == 1) LOG_MODE = v;
        else if (sscanf(p, "LOG_RETENTION_DAYS=%d", &v) == 1) RETENTION = v;
        else if (sscanf(p, "LOG_TIMEOUT=%d", &v) == 1) LOG_TIMEOUT = v;
        else if (conf_val(p, "LOG_DIR", sv, sizeof sv)) snprintf(LOG_DIR, sizeof LOG_DIR, "%s", sv);
        else if (conf_val(p, "TIME_FORMAT", TIME_FMT, sizeof TIME_FMT)) { /* 直接落库，别经中转截断 */ }
    }
    fclose(f);

    if (RETENTION < 0) RETENTION = 1;
    if (LOG_TIMEOUT <= 0) LOG_TIMEOUT = 60;
}

static void mkdirs(const char *path) {
    char tmp[PATH_MAX];
    snprintf(tmp, sizeof tmp, "%s", path);
    for (char *p = tmp + 1; *p; p++) {
        if (*p != '/') continue;
        *p = 0;
        mkdir(tmp, 0755);
        *p = '/';
    }
    mkdir(tmp, 0755);
}

/* 日志目录里超过保留天数的 .log 一并清掉；顺手清掉 0 字节的残文件 */
static void clean_old_logs(void) {
    if (RETENTION <= 0) return;
    DIR *d = opendir(LOG_DIR);
    if (!d) return;
    time_t cutoff = time(NULL) - (time_t)RETENTION * 86400;
    struct dirent *e;
    char fp[PATH_MAX + 300];
    while ((e = readdir(d)) != NULL) {
        size_t nl = strlen(e->d_name);
        if (nl < 5 || strcmp(e->d_name + nl - 4, ".log") != 0) continue;
        snprintf(fp, sizeof fp, "%s/%s", LOG_DIR, e->d_name);
        struct stat st;
        if (stat(fp, &st) != 0 || !S_ISREG(st.st_mode)) continue;
        if (st.st_size == 0 || st.st_mtime < cutoff) unlink(fp);
    }
    closedir(d);
}

/* 生成 LOG_DIR 下的文件名：<time>.log，dump 用 restart- 前缀区分来源 */
static void make_name(char *out, size_t n, int dump) {
    char ts[160];
    time_t t = time(NULL);
    struct tm tm;
    localtime_r(&t, &tm);
    if (strftime(ts, sizeof ts, TIME_FMT, &tm) == 0) snprintf(ts, sizeof ts, "%ld", (long)t);
    /* 时间格式里凡是文件名不安全的字符一律换掉：斜杠会被当目录分隔符，
     * : | * ? " < > 在 FAT32 等文件系统非法。只留字母数字和 -_. */
    for (char *p = ts; *p; p++)
        if (!isalnum((unsigned char)*p) && *p != '-' && *p != '_' && *p != '.') *p = '-';
    snprintf(out, n, "%s/%s%s.log", LOG_DIR, dump ? "restart-" : "", ts);
}

/* ---------------- 锁 ---------------- */

/**
 * 拿 logd.lock。
 *
 * @param wait_ms 0 = 只试一次；>0 = 最多等这么久
 * @return fd，拿不到返回 -1
 */
static int take_lock(int wait_ms) {
    int fd = open(p_lock, O_RDWR | O_CREAT, 0644);
    if (fd < 0) return -1;
    int waited = 0;
    for (;;) {
        if (flock(fd, LOCK_EX | LOCK_NB) == 0) return fd;
        if (wait_ms <= 0 || waited >= wait_ms) break;
        msleep(100);
        waited += 100;
    }
    close(fd);
    return -1;
}

/* ---------------- logcat 子进程 ---------------- */

/* 起 logcat 把输出写进 fd；argv 由调用方给（是否 -d 等） */
static pid_t spawn_logcat(char *const argv[], int out_fd) {
    pid_t c = fork();
    if (c != 0) return c;
    /* 不在这里 setsid：stream 模式让 logd 当组长，actiond 一个 kill(-pid) 收走整组 */
    if (out_fd >= 0) {
        dup2(out_fd, STDOUT_FILENO);
        dup2(out_fd, STDERR_FILENO);
        if (out_fd > STDERR_FILENO) close(out_fd);
    }
    execv("/system/bin/logcat", argv);
    execvp("logcat", argv);
    _exit(127);
}

static void clear_crash(void) {
    char *argv[] = {"logcat", "-c", "-b", "crash", NULL};
    pid_t c = spawn_logcat(argv, -1);
    if (c > 0) waitpid(c, NULL, 0);
}

static void kill_child(pid_t p) {
    if (p <= 0) return;
    kill(p, SIGTERM);
    kill(-p, SIGTERM);
    for (int i = 0; i < 10; i++) {
        if (waitpid(p, NULL, WNOHANG) == p) return;
        msleep(50);
    }
    kill(p, SIGKILL);
    kill(-p, SIGKILL);
    waitpid(p, NULL, 0);
}

/* ---------------- 三个模式 ---------------- */

/* 开机日志：清空后抓 N 秒；stream 要抢时就提前收尾。
 *
 * 不参与 logd.lock：开机抓一次，和救砖 stream 的时间窗基本不重叠；
 * 开机 capture 占着锁会让 stream 拿不到锁、判 fatal 的日志抓不到。
 * 两者靠 preempt 标记协调（stream 写标记，capture 看到就提前收尾），
 * 不需要锁。dump/stream 之间仍用 logd.lock 互斥。 */
static int do_capture(int seconds) {
    if (LOG_MODE == 0 || LOG_DIR[0] == 0) return 0;

    mkdirs(LOG_DIR);
    clean_old_logs();
    clear_crash();

    char name[PATH_MAX + 256];
    make_name(name, sizeof name, 0);
    int fd = open(name, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd < 0) return 0;
    char *argv[] = {"logcat", "-b", "crash", NULL};
    pid_t c = spawn_logcat(argv, fd);
    close(fd);

    for (int i = 0; i < seconds * 10; i++) {
        msleep(100);
        if (access(p_preempt, F_OK) == 0) break; /* 救砖要抓，让位 */
    }
    kill_child(c);

    struct stat st;
    if (stat(name, &st) != 0 || st.st_size == 0) unlink(name);
    return 0;
}

/* 每次界面重启：dump 一次当前 buffer */
static int do_dump(void) {
    if (LOG_MODE == 0 || LOG_DIR[0] == 0) return 0;
    int lock = take_lock(0);
    if (lock < 0) return 0;

    mkdirs(LOG_DIR);
    clean_old_logs();

    char name[PATH_MAX + 256];
    make_name(name, sizeof name, 1);
    int fd = open(name, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd < 0) {
        close(lock);
        return 0;
    }
    char *argv[] = {"logcat", "-b", "crash", "-d", NULL};
    pid_t c = spawn_logcat(argv, fd);
    close(fd);
    if (c > 0) waitpid(c, NULL, 0);

    struct stat st;
    if (stat(name, &st) != 0 || st.st_size == 0) unlink(name);
    close(lock);
    return 0;
}

/**
 * 持续抓给 actiond 判 fatal。
 *
 * 先放 preempt 标记，等 capture 收尾；拿到锁后清空再起 logcat。
 * 自己留在前台等 logcat：actiond 砍的是这一层的 pid，收到 SIGTERM
 * 就把 logcat 一起收掉，锁随进程退出释放。
 */
static int do_stream(const char *file, int clear) {
    if (!file || !file[0]) return 2;

    /* 自己当进程组组长：actiond 收尾时 kill(-pid) 能连 logcat 一起带走 */
    setsid();

    int mark = open(p_preempt, O_WRONLY | O_CREAT, 0644);
    if (mark >= 0) close(mark);

    int lock = take_lock(PREEMPT_WAIT_MS);
    unlink(p_preempt);
    if (lock < 0) return 3;

    if (clear) clear_crash();

    int fd = open(file, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd < 0) {
        close(lock);
        return 1;
    }
    char *argv[] = {"logcat", "-b", "crash", NULL};
    pid_t c = spawn_logcat(argv, fd);
    close(fd);
    if (c <= 0) {
        close(lock);
        return 1;
    }

    struct sigaction sa;
    memset(&sa, 0, sizeof sa);
    sa.sa_handler = on_term;
    sigaction(SIGTERM, &sa, NULL);
    sigaction(SIGINT, &sa, NULL);

    while (!quit) {
        int st;
        if (waitpid(c, &st, WNOHANG) == c) {
            c = 0;
            break;
        }
        msleep(200);
    }
    if (c > 0) kill_child(c);

    struct stat st;
    if (stat(file, &st) != 0 || st.st_size == 0) unlink(file);
    close(lock);
    return 0;
}

/* ---------------- 入口 ---------------- */

static void usage(void) {
    printf("logd %s\n", VERSION);
    printf("usage: logd --dir <moddir> [--capture [sec] | --dump | --stream <file> [--clear]]\n");
}

int main(int argc, char **argv) {
    char dirarg[PATH_MAX] = "";
    int mode = 0; /* 0 无 1 capture 2 dump 3 stream */
    int cap_sec = -1;
    int clear = 0;
    const char *stream_file = NULL;

    for (int i = 1; i < argc; i++) {
        if (!strcmp(argv[i], "--version") || !strcmp(argv[i], "-v")) {
            printf("logd %s\n", VERSION);
            return 0;
        } else if (!strcmp(argv[i], "--help") || !strcmp(argv[i], "-h")) {
            usage();
            return 0;
        } else if (!strcmp(argv[i], "--dir") && i + 1 < argc) {
            snprintf(dirarg, sizeof dirarg, "%s", argv[++i]);
        } else if (!strncmp(argv[i], "--dir=", 6)) {
            snprintf(dirarg, sizeof dirarg, "%s", argv[i] + 6);
        } else if (!strcmp(argv[i], "--capture")) {
            mode = 1;
            if (i + 1 < argc && argv[i + 1][0] >= '0' && argv[i + 1][0] <= '9') {
                cap_sec = atoi(argv[++i]);
            }
        } else if (!strcmp(argv[i], "--dump")) {
            mode = 2;
        } else if (!strcmp(argv[i], "--stream")) {
            mode = 3;
            if (i + 1 < argc) stream_file = argv[++i];
        } else if (!strcmp(argv[i], "--clear")) {
            clear = 1;
        }
    }

    if (mode == 0) {
        usage();
        return 2;
    }

    if (dirarg[0]) {
        snprintf(moddir, sizeof moddir, "%s", dirarg);
    } else {
        /* 按 /proc/self/exe 推：<模块根>/bin/logd → <模块根> */
        char exe[PATH_MAX];
        ssize_t n = readlink("/proc/self/exe", exe, sizeof exe - 1);
        if (n <= 0) return 2;
        exe[n] = 0;
        char *slash = strrchr(exe, '/');
        if (!slash) return 2;
        *slash = 0;
        slash = strrchr(exe, '/');
        if (!slash) return 2;
        *slash = 0;
        snprintf(moddir, sizeof moddir, "%s", exe);
    }

    join(cfgdir, sizeof cfgdir, moddir, "config");
    join(workdir, sizeof workdir, moddir, "scripts/.work");
    join(p_lock, sizeof p_lock, workdir, "logd.lock");
    join(p_preempt, sizeof p_preempt, workdir, "logd.preempt");

    mkdirs(workdir);
    load_config();

    if (mode == 1) return do_capture(cap_sec > 0 ? cap_sec : LOG_TIMEOUT);
    if (mode == 2) return do_dump();
    return do_stream(stream_file, clear);
}
