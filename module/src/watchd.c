/*
 * watchd —— 全局常驻救砖守护（单进程实现）
 *
 * 取代原来的 scripts/watch.sh + 两个 shell 子进程 + logcat + --guard 四件套：
 *   一个进程跑事件循环，读 /proc 找 systemui 的 pid，用 pidfd 盯住它，
 *   进程一退出 poll 立刻返回（内核 5.3+，Android 11 起），零轮询零 fork。
 *   老内核没有 pidfd_open 的机器自动退回每秒扫一次 /proc（1ms 左右）。
 *
 * 判定和原来一致：WATCH_WINDOW 秒内 systemui 重启 WATCH_COUNT 次，才调
 * actiond --now 去抓日志、判 fatal、走音量键。常驻只是把「什么时候开始
 * 看日志」提前，判定规则完全没改。
 *
 * 两个进程互保：主进程 fork 一个 --guard 子进程（同一份代码页，几乎不额外
 * 占内存），主进程被 kill -9 后由它重新拉起，since 和窗口内的时间戳从
 * watch.state 原样恢复，App 里显示的已运行时长不会跳变。
 *
 * 对外契约和 sh 版完全一致，App 侧零改动：
 *   bin/.work/watch.state   running/since/pid/window/count/stamps
 *   bin/.work/watch.out     HH:MM:SS 文本
 *   bin/.work/watch.limit   跑多久，0 = 不限
 *   bin/.work/watch.stop    存在即收尾
 *   bin/.work/watch.pid     主进程 pid
 *   bin/.work/watch.guard   保护进程 pid
 *   config/.self_restart        模块自己换界面那次重启的时间戳，消费即删
 *
 * 用法：
 *   watchd [--dir <模块根目录>]
 *   watchd --guard [--dir ...]
 *   watchd --version
 *
 * 不带 --dir 时按 /proc/self/exe 推导：<模块根>/bin/watchd → <模块根>。
 */

#define _GNU_SOURCE
#include <ctype.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <poll.h>
#include <signal.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/file.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

#include "i18n.h"

#define VERSION "1.0"
#define STAMP_MAX 32

static char moddir[PATH_MAX];
static char workdir[PATH_MAX];
static char cfgdir[PATH_MAX];
static char p_self[PATH_MAX];

static char p_state[PATH_MAX];
static char p_out[PATH_MAX];
static char p_pid[PATH_MAX];
static char p_guard[PATH_MAX];
static char p_limit[PATH_MAX];
static char p_stop[PATH_MAX];
static char p_selfmark[PATH_MAX];
static char p_actiond[PATH_MAX];
static char p_hm[PATH_MAX];         /* 唯一的原生入口，子角色都 exec 它 */

static int WINDOW = 30;
static int COUNT = 3;
static int TICK = 5;

/* 每次界面重启抓一份崩溃日志：只在守护里做，没守护就没人监听重启 */
static int RESTART_LOG = 0;
static int LOG_MODE = 0;
static char LOG_DIR[PATH_MAX] = "";
static char p_logd[PATH_MAX];

static time_t since = 0;
static time_t stamps[STAMP_MAX];
static int nstamps = 0;
static time_t last_event_ts = 0;

static pid_t watched = -1;
static int pidfd = -1;
static pid_t action_pid = 0;

static volatile sig_atomic_t quit = 0;

/* ---------------- 小工具 ---------------- */

static void logmsg(const char *fmt, ...) {
    char ts[16];
    time_t t = time(NULL);
    struct tm tm;
    localtime_r(&t, &tm);
    strftime(ts, sizeof ts, "%H:%M:%S", &tm);

    FILE *f = fopen(p_out, "a");
    if (!f) return;
    fprintf(f, "%s ", ts);
    va_list ap;
    va_start(ap, fmt);
    vfprintf(f, fmt, ap);
    va_end(ap);
    fputc('\n', f);
    fclose(f);
}

static void msleep(int ms) {
    struct timespec ts;
    ts.tv_sec = ms / 1000;
    ts.tv_nsec = (long)(ms % 1000) * 1000000L;
    nanosleep(&ts, NULL);
}

static long long read_num(const char *path) {
    FILE *f = fopen(path, "r");
    if (!f) return 0;
    long long v = 0;
    if (fscanf(f, "%lld", &v) != 1) v = 0;
    fclose(f);
    return v < 0 ? 0 : v;
}

/* pid 文件里的脏值一律当没有 */
static pid_t read_pid_file(const char *path) {
    long long v = read_num(path);
    if (v <= 0 || v > 4194304) return 0;
    return (pid_t)v;
}

static void write_pid_file(const char *path, pid_t p) {
    FILE *f = fopen(path, "w");
    if (!f) return;
    fprintf(f, "%d\n", (int)p);
    fclose(f);
}

/* ---------------- 状态 ---------------- */

/* 和 App 读的那份格式逐字一致；临时文件 + rename 避免读到半截 */
static void write_state(int cnt) {
    char tmp[PATH_MAX + 8];
    snprintf(tmp, sizeof tmp, "%s.tmp", p_state);
    FILE *f = fopen(tmp, "w");
    if (!f) return;
    fprintf(f, "running=1\nsince=%lld\npid=%d\nwindow=%d\ncount=%d\nstamps=",
            (long long)since, (int)getpid(), WINDOW, cnt);
    for (int i = 0; i < nstamps; i++) fprintf(f, " %lld", (long long)stamps[i]);
    fputc('\n', f);
    fclose(f);
    rename(tmp, p_state);
}

static void write_stopped(void) {
    char tmp[PATH_MAX + 8];
    snprintf(tmp, sizeof tmp, "%s.tmp", p_state);
    FILE *f = fopen(tmp, "w");
    if (!f) return;
    fprintf(f, "running=0\n");
    fclose(f);
    rename(tmp, p_state);
}

/* 接着上一轮的窗口跑：guard 拉起来的实例不会让已运行时长清零 */
static void load_state(void) {
    FILE *f = fopen(p_state, "r");
    if (!f) return;
    char line[2048];
    int running = 0;
    long long s = 0;
    nstamps = 0;
    while (fgets(line, sizeof line, f)) {
        if (!strncmp(line, "running=", 8)) {
            running = atoi(line + 8);
        } else if (!strncmp(line, "since=", 6)) {
            s = atoll(line + 6);
        } else if (!strncmp(line, "stamps=", 7)) {
            char *p = line + 7;
            while (*p) {
                while (*p == ' ' || *p == '\t' || *p == '\n') p++;
                if (!*p) break;
                char *end = NULL;
                long long v = strtoll(p, &end, 10);
                if (end == p) break;
                p = end;
                if (v > 0 && nstamps < STAMP_MAX) stamps[nstamps++] = (time_t)v;
            }
        }
    }
    fclose(f);
    if (running != 1) {
        s = 0;
        nstamps = 0;
    }
    since = (time_t)s;
}

/* ---------------- 找 systemui ---------------- */

/* comm 会被内核截成 15 字符（ndroid.systemui），cmdline 里才是完整包名 */
static pid_t scan_systemui(void) {
    DIR *d = opendir("/proc");
    if (!d) return -1;
    struct dirent *e;
    pid_t found = -1;
    while ((e = readdir(d)) != NULL) {
        if (!isdigit((unsigned char)e->d_name[0])) continue;
        char path[288];
        snprintf(path, sizeof path, "/proc/%s/cmdline", e->d_name);
        int fd = open(path, O_RDONLY | O_CLOEXEC);
        if (fd < 0) continue;
        char buf[128];
        ssize_t n = read(fd, buf, sizeof buf - 1);
        close(fd);
        if (n <= 0) continue;
        buf[n] = 0;
        /* argv[0] 可能带路径（/system/bin/...）或后缀（:ui），取 basename 再比前 20 */
        char *base = strrchr(buf, '/');
        base = base ? base + 1 : buf;
        if (strncmp(base, "com.android.systemui", 20) == 0) {
            found = (pid_t)atoi(e->d_name);
            break;
        }
    }
    closedir(d);
    return found;
}

/* pidfd：内核 5.3+ / Android 11 起，进程退出时 fd 变可读，比 inotify 可靠
 * （inotify 对 /proc/<pid> 目录根本不发 IN_DELETE_SELF，实测过）。
 * 老内核返回 ENOSYS，调用方退回轮询。 */
static int open_pidfd(pid_t pid) {
#ifdef SYS_pidfd_open
    return (int)syscall(SYS_pidfd_open, pid, 0);
#else
    return (int)syscall(434, pid, 0);
#endif
}

static void detach(void) {
    if (pidfd >= 0) close(pidfd);
    pidfd = -1;
}

static int attach(pid_t pid) {
    detach();
    pidfd = open_pidfd(pid);
    if (pidfd < 0) pidfd = -1;
    return pidfd >= 0;
}

/* ---------------- 计数与触发 ---------------- */

static void count_push(time_t ts) {
    time_t lo = ts - WINDOW;
    int k = 0;
    for (int i = 0; i < nstamps; i++) {
        if (stamps[i] >= lo) stamps[k++] = stamps[i];
    }
    nstamps = k;
    if (nstamps >= STAMP_MAX) nstamps = STAMP_MAX - 1;
    stamps[nstamps++] = ts;
}

/* 模块自己换界面引起的那次重启不算崩溃：救砖覆盖完成后写时间戳，
 * 紧随其后的第一条事件跳过。消费即删，超过 5 分钟作废，免得吞掉真崩溃。 */
static int skip_self_restart(time_t ts) {
    if (access(p_selfmark, F_OK) != 0) return 0;
    long long v = read_num(p_selfmark);
    unlink(p_selfmark);
    if (v <= 0) return 0;
    long long age = (long long)ts - v;
    if (age < 0) age = -age;
    return age <= 300;
}

/* 回收所有已结束的子进程。不回收的话 guard 被 kill 后会留成僵尸，
 * 而 kill(zombie, 0) 仍然返回成功，主进程就会以为它活着、永远不补位。 */
static void reap_children(void) {
    pid_t p;
    while ((p = waitpid(-1, NULL, WNOHANG)) > 0) {
        if (p == action_pid) action_pid = 0;
    }
}

/* 够阈值：清计数，交给 actiond 的 --now（抓日志 + fatal 判定 + 音量键） */
static void fire(int n) {
    logmsg(L("wd_restarts"), i18n_num(WINDOW), i18n_num(n));
    nstamps = 0;
    write_state(0);

    /* 上一轮救援还没收尾就不再叠加一个，等它结束 */
    if (action_pid > 0) {
        logmsg(L("wd_busy"));
        return;
    }

    pid_t p = fork();
    if (p < 0) {
        logmsg(L("wd_spawn_fail"));
        return;
    }
    if (p == 0) {
        int fd = open(p_out, O_WRONLY | O_CREAT | O_APPEND, 0644);
        if (fd >= 0) {
            dup2(fd, STDOUT_FILENO);
            dup2(fd, STDERR_FILENO);
            if (fd > STDERR_FILENO) close(fd);
        }
        /* 交给 actiond 的 --now（抓日志 + fatal 判定 + 音量键）。
           argv[0] 仍写 bin/actiond：进程 cmdline 与旧版一致，排查时看得懂 */
        char *argv[] = {p_actiond, "--dir", moddir, "--now", NULL};
        execv(p_hm, argv);
        _exit(127);
    }
    action_pid = p;
}

/* ---------------- 每次重启抓崩溃日志 ---------------- */

/**
 * 界面重启一次 → 让 logd dump 一份。
 *
 * 模块里只允许 logd 一个进程开 logcat，这里不再自己起：
 * 交给它统一抓，拿不到锁（比如救砖正在抓）它自己会跳过，不会重复。
 */
static void dump_crash_log(void) {
    if (!RESTART_LOG || LOG_MODE == 0 || LOG_DIR[0] == 0) return;
    pid_t p = fork();
    if (p != 0) return; /* fork 失败也照常走，别为了日志把守护拖停 */
    char *argv[] = {p_logd, "--dir", moddir, "--dump", NULL};
    execv(p_hm, argv);
    _exit(127);
}

static void on_restart(time_t ts) {
    /* 同一秒内可能连着来 IN_DELETE_SELF 和 IN_IGNORED，只算一次 */
    if (ts == last_event_ts) return;
    last_event_ts = ts;

    detach();
    watched = -1;

    if (skip_self_restart(ts)) {
        // 模块自己换界面那次 actiond 不参与，日志照样记一份
        dump_crash_log();
        logmsg(L("wd_self_restart"));
        return;
    }
    count_push(ts);
    write_state(nstamps);
    logmsg(L("wd_restart_n"), i18n_num(nstamps), i18n_num(WINDOW));
    if (nstamps >= COUNT) {
        // 马上 fire 由 actiond 抓日志，这里不再 dump，免得同一次崩溃两份
        fire(nstamps);
    } else {
        dump_crash_log();
    }
}

/* 对账：pidfd 拿不到（老内核）时全靠它；拿得到也留着兜底，代价是 4 秒扫一次 */
static void verify(void) {
    pid_t p = scan_systemui();
    if (p <= 0) return;
    if (p == watched && pidfd >= 0) return;
    if (watched > 0 && p != watched) {
        on_restart(time(NULL));
        return;
    }
    attach(p);
    watched = p;
}

/* ---------------- 互保 ---------------- */

static void guard_main(void) {
    detach();

    /* 用 flock 保证只有一个保护进程。光靠「读 pid 文件看有没有人」不行：
     * 主进程拉起 guard 之后马上就进循环了，两个实例可能都还没写文件，
     * 于是都认为自己才是唯一的那个，最后养出两个 guard。 */
    int lock = open(p_guard, O_RDWR | O_CREAT, 0644);
    if (lock < 0) _exit(0);
    if (flock(lock, LOCK_EX | LOCK_NB) != 0) _exit(0);
    /* 主进程被 guard 重启时会 exec 一份新的自己，别让锁跟着 fd 继承过去 */
    fcntl(lock, F_SETFD, FD_CLOEXEC);

    if (ftruncate(lock, 0) != 0) { /* 写不进去也继续，只是 App 看不到 pid */ }
    dprintf(lock, "%d\n", (int)getpid());

    time_t last = 0;
    int miss = 0;
    for (;;) {
        sleep((unsigned)TICK);
        reap_children();
        if (access(p_stop, F_OK) == 0) _exit(0);
        pid_t m = read_pid_file(p_pid);
        if (m > 0 && kill(m, 0) == 0) continue;

        time_t now = time(NULL);
        if (now - last > 30) miss = 1;
        else miss++;
        last = now;
        if (miss > 5) {
            logmsg(L("wd_give_up"), i18n_num(miss));
            _exit(0);
        }
        logmsg(L("wd_respawn"), i18n_num(miss));

        pid_t c = fork();
        if (c == 0) {
            setsid();
            /* argv[0] 仍写 bin/watchd：自重启后 cmdline 不变，
               find_by_cmdline("bin/watchd") 才能继续找到它 */
            execl(p_hm, p_self, "--dir", moddir, (char *)NULL);
            _exit(127);
        }
        /* 等它把 pid 写出来，最多 4 秒 */
        for (int i = 0; i < 8; i++) {
            pid_t np = read_pid_file(p_pid);
            if (np > 0 && kill(np, 0) == 0) break;
            msleep(500);
        }
    }
}

static pid_t spawn_guard(void) {
    pid_t g = fork();
    if (g < 0) return 0;
    if (g == 0) {
        setsid();
        guard_main();
        _exit(0);
    }
    return g;
}

/* 保护进程死了就补一个；连续起不来就放弃，别一直 fork */
static void keep_guard(void) {
    static int g_miss = 0;
    static time_t g_last = 0;
    static int g_dead = 0;
    if (g_dead) return;

    pid_t g = read_pid_file(p_guard);
    if (g > 0 && kill(g, 0) == 0) {
        g_miss = 0;
        return;
    }
    time_t now = time(NULL);
    if (now - g_last > 30) g_miss = 1;
    else g_miss++;
    g_last = now;
    if (g_miss > 3) {
        g_dead = 1;
        logmsg(L("wd_guard_fail"));
        return;
    }
    spawn_guard();
}

/* ---------------- 收尾 ---------------- */

static void cleanup(void) {
    static int done = 0;
    if (done) return;
    done = 1;

    FILE *f = fopen(p_stop, "w");
    if (f) fclose(f);

    if (action_pid > 0) {
        kill(action_pid, SIGTERM);
        action_pid = 0;
    }
    pid_t g = read_pid_file(p_guard);
    if (g > 0) kill(g, SIGTERM);

    detach();

    unlink(p_pid);
    unlink(p_guard);
    write_stopped();
    logmsg(L("wd_end"));
}

static void on_signal(int s) {
    (void)s;
    quit = 1;
}

static int limit_reached(void) {
    long long lim = read_num(p_limit);
    if (lim <= 0) return 0;
    return (long long)(time(NULL) - since) >= lim;
}

/* ---------------- 目录与配置 ---------------- */

static void join(char *dst, size_t n, const char *dir, const char *name) {
    snprintf(dst, n, "%s/%s", dir, name);
}

/* 递归建目录：workdir 是 <模块根>/bin/.work，bin 是包内目录一定存在，
   这里递归建主要是兜底。与 ctl.c/logd.c 同款。 */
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

static void resolve_dirs(const char *opt, const char *argv0) {
    char exe[PATH_MAX];
    exe[0] = 0;
    ssize_t n = readlink("/proc/self/exe", exe, sizeof exe - 1);
    if (n > 0) {
        exe[n] = 0;
    } else if (argv0) {
        if (!realpath(argv0, exe)) snprintf(exe, sizeof exe, "%s", argv0);
    }

    if (opt && *opt) {
        snprintf(moddir, sizeof moddir, "%s", opt);
    } else {
        char tmp[PATH_MAX];
        snprintf(tmp, sizeof tmp, "%s", exe);
        char *slash = strrchr(tmp, '/');
        if (slash) *slash = 0; /* bin */
        slash = strrchr(tmp, '/');
        if (slash) *slash = 0; /* 模块根 */
        snprintf(moddir, sizeof moddir, "%s", tmp);
    }
    join(workdir, sizeof workdir, moddir, "bin/.work");
    join(cfgdir, sizeof cfgdir, moddir, "config");

    join(p_state, sizeof p_state, workdir, "watch.state");
    join(p_out, sizeof p_out, workdir, "watch.out");
    join(p_pid, sizeof p_pid, workdir, "watch.pid");
    join(p_guard, sizeof p_guard, workdir, "watch.guard");
    join(p_limit, sizeof p_limit, workdir, "watch.limit");
    join(p_stop, sizeof p_stop, workdir, "watch.stop");
    join(p_selfmark, sizeof p_selfmark, cfgdir, ".self_restart");
    join(p_self, sizeof p_self, moddir, "bin/watchd");   /* 只作 argv[0]，不是真实文件 */
    join(p_actiond, sizeof p_actiond, moddir, "bin/actiond");
    join(p_logd, sizeof p_logd, moddir, "bin/logd");
    join(p_hm, sizeof p_hm, moddir, "bin/hm");
}

/* 取 key= 后面的值：去首尾空白和成对引号。settings.conf 里字符串是带引号的 */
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
        if (sscanf(p, "WATCH_WINDOW=%d", &v) == 1) WINDOW = v;
        else if (sscanf(p, "WATCH_COUNT=%d", &v) == 1) COUNT = v;
        else if (sscanf(p, "WATCH_GUARD_TICK=%d", &v) == 1) TICK = v;
        else if (sscanf(p, "RESTART_LOG=%d", &v) == 1) RESTART_LOG = v != 0;
        else if (sscanf(p, "LOG_MODE=%d", &v) == 1) LOG_MODE = v;
        else if (conf_val(p, "LOG_DIR", sv, sizeof sv)) snprintf(LOG_DIR, sizeof LOG_DIR, "%s", sv);
    }
    fclose(f);

    if (WINDOW < 5 || WINDOW > 600) WINDOW = 30;
    if (COUNT < 1 || COUNT > 20) COUNT = 3;
    if (TICK < 1 || TICK > 60) TICK = 5;
}

/* ---------------- 主进程 ---------------- */

static int supervisor_main(void) {
    /* 防重入：同一时间只跑一个 */
    pid_t old = read_pid_file(p_pid);
    if (old > 0 && old != getpid() && kill(old, 0) == 0) {
        logmsg(L("wd_already_running"), i18n_num(old));
        return 0;
    }

    load_state();
    if (since <= 0) since = time(NULL);

    /* 已经过了设定时长 直接收摊（guard 重启时可能走到这儿） */
    if (limit_reached()) {
        logmsg(L("wd_duration_reached"));
        write_stopped();
        return 0;
    }

    write_pid_file(p_pid, getpid());

    struct sigaction sa;
    memset(&sa, 0, sizeof sa);
    sa.sa_handler = on_signal;
    sigaction(SIGTERM, &sa, NULL);
    sigaction(SIGINT, &sa, NULL);
    sigaction(SIGHUP, &sa, NULL);
    signal(SIGPIPE, SIG_IGN);

    write_state(nstamps);
    logmsg(L("wd_start"), i18n_num(WINDOW), i18n_num(COUNT), i18n_num(TICK));

    /* 上一轮的 guard 还活着就接着用它，不要每次被拉起都再养一个 */
    pid_t g = read_pid_file(p_guard);
    if (g > 0 && kill(g, 0) == 0) logmsg(L("wd_reuse_guard"), i18n_num(g));
    else spawn_guard();

    time_t last_verify = 0;
    while (!quit) {
        if (access(p_stop, F_OK) == 0) break;
        if (limit_reached()) {
            logmsg(L("wd_timeout"));
            break;
        }
        keep_guard();
        reap_children();

        if (watched <= 0) {
            pid_t p = scan_systemui();
            if (p > 0) {
                if (!attach(p)) {
                    /* 老内核没有 pidfd_open，退回每秒扫一次 /proc */
                    static int warned = 0;
                    if (!warned) {
                        warned = 1;
                        logmsg(L("wd_no_pidfd"));
                    }
                }
                watched = p;
                last_verify = time(NULL);
            } else {
                /* 界面正在重启 稍后再找 */
                msleep(500);
                continue;
            }
        }

        if (pidfd >= 0) {
            struct pollfd pf;
            pf.fd = pidfd;
            pf.events = POLLIN;
            pf.revents = 0;
            int r = poll(&pf, 1, 2000);
            if (r > 0 && (pf.revents & POLLIN)) on_restart(time(NULL));
        } else {
            msleep(1000);
        }

        time_t now = time(NULL);
        /* 有 pidfd 时进程退出本身就是内核事件，这里只是对账（pid 复用、漏事件），
         * 10 秒一次足够；没有 pidfd 才得每秒扫，全靠它发现 */
        if (now - last_verify >= (pidfd >= 0 ? 10 : 1)) {
            verify();
            last_verify = now;
        }
    }

    cleanup();
    return 0;
}

int main(int argc, char **argv) {
    int is_guard = 0;
    int want_help = 0;
    const char *opt_dir = NULL;

    for (int i = 1; i < argc; i++) {
        if (!strcmp(argv[i], "--guard")) {
            is_guard = 1;
        } else if (!strcmp(argv[i], "--dir") && i + 1 < argc) {
            opt_dir = argv[++i];
        } else if (!strncmp(argv[i], "--dir=", 6)) {
            opt_dir = argv[i] + 6;
        } else if (!strcmp(argv[i], "--version") || !strcmp(argv[i], "-v")) {
            printf("watchd %s\n", VERSION);
            return 0;
        } else if (!strcmp(argv[i], "--help") || !strcmp(argv[i], "-h")) {
            want_help = 1;
        }
    }

    resolve_dirs(opt_dir, argv[0]);
    i18n_init(moddir);
    if (want_help) { printf("%s", L("wd_usage")); return 0; }
    load_config();
    mkdirs(workdir);

    if (is_guard) {
        guard_main();
        return 0;
    }
    return supervisor_main();
}
