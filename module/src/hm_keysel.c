/*
 * hm_keysel.c —— 音量键读键内核
 *
 * 源自 keysel.c（用户提供的可用实现），改成库函数编进单 ELF hm：
 * 去掉 main/getopt/中文提示，保留「EVIOCGBIT 实时扫设备 + select 多路 +
 * 只认 value==1 + getevent 回退」这套可靠读键逻辑。
 *
 * 为什么不用 sysfs capabilities/key 文本位图（旧实现）：
 *   HyperOS / 部分 MIUI 上 /sys/class/input/eventN/device/capabilities/key
 *   的十六进制串按 32 位字打印、高位在前，hexbit 解析在 bit>=64 时经常错位，
 *   结果就是音量-（114）那一位读不到 → 只认出音量+。内核 EVIOCGBIT 直接给
 *   bitmap，没有这个坑。
 *
 * 为什么不信任配置里存的 VOL_UP_DEV / VOL_DOWN_DEV：
 *   eventN 在重启 / OTA 后会漂移，旧路径指向别的设备 → 按了没反应。
 *   这里每次都现扫 /dev/input 下所有支持音量键的设备。
 */

#define _GNU_SOURCE
#include "hm_keysel.h"

#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/wait.h>
#include <sys/select.h>
#include <sys/time.h>
#include <time.h>
#include <unistd.h>

#include <linux/input.h>

#ifndef KEY_VOLUMEUP
#define KEY_VOLUMEUP 115
#endif
#ifndef KEY_VOLUMEDOWN
#define KEY_VOLUMEDOWN 114
#endif

/*
 * 监听的 event 节点上限。真机上音量+/- 可能落在两个不同的 event 设备上
 * （实测：+ 在 event2、- 在 event5），且 EVIOCGBIT 位图不一定声明它实际
 * 会上报的键（event5 位图没 KEY_VOLUMEDOWN 位，却真切上报了）。
 * 所以一律打开全部 /dev/input/eventN 多路监听，不按位图筛；
 * 打开得多无所谓：只认 EV_KEY + value==1 + 音量键 code，其它事件全部丢弃。
 */
#define MAX_FDS 32

static double now_sec(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (double)ts.tv_sec + (double)ts.tv_nsec / 1e9;
}

/*
 * 打开所有 /dev/input/eventN（不按位图筛，理由见上）。
 * fds[] 返回 fd，devs[] 返回对应节点路径，返回设备数（<=max）。
 */
static int open_vol_devices(int *fds, char devs[][64], int max) {
    DIR *d = opendir("/dev/input");
    if (!d) return 0;
    int n = 0;
    struct dirent *de;
    while ((de = readdir(d)) != NULL && n < max) {
        if (strncmp(de->d_name, "event", 5) != 0) continue;
        char path[80];
        snprintf(path, sizeof path, "/dev/input/%.40s", de->d_name);

        int fd = open(path, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
        if (fd < 0) continue;
        fds[n] = fd;
        snprintf(devs[n], 64, "%s", path);
        n++;
    }
    closedir(d);
    return n;
}

/* 取消标记：文件出现即算取消，并删掉它（一次性） */
static int cancelled(const char *cancelFile) {
    if (!cancelFile || !*cancelFile) return 0;
    if (access(cancelFile, F_OK) == 0) {
        unlink(cancelFile);
        return 1;
    }
    return 0;
}

/*
 * evdev 直读：select 多路监听，只认 value==1 的按下。
 * 返回 1=命中(hitCode/hitDev)  0=超时  -1=取消  -2=一个设备都打不开（交给 getevent 回退）
 */
static int wait_evdev(int wantUp, int wantDown, int sec, const char *cancelFile,
                      int *hitCode, char *hitDev, size_t devCap) {
    int fds[MAX_FDS];
    char devs[MAX_FDS][64];
    int n = open_vol_devices(fds, devs, MAX_FDS);
    if (n <= 0) return -2;

    double deadline = now_sec() + (double)sec;
    int result = 0;

    for (;;) {
        if (cancelled(cancelFile)) { result = -1; break; }
        double left = deadline - now_sec();
        if (left <= 0.0) break;

        fd_set rfds;
        FD_ZERO(&rfds);
        int maxfd = -1;
        for (int i = 0; i < n; i++) {
            FD_SET(fds[i], &rfds);
            if (fds[i] > maxfd) maxfd = fds[i];
        }
        /* 分片到 100ms：取消标记要在 100ms 内生效，不能一次 select 等满超时。
         * 这是从旧 probe_key 保留的时序约定，App 点「取消」才不会等 10 秒才停。 */
        double slice = left < 0.1 ? left : 0.1;
        struct timeval tv;
        tv.tv_sec = (time_t)slice;
        tv.tv_usec = (suseconds_t)((slice - (double)tv.tv_sec) * 1e6);
        if (tv.tv_usec >= 1000000) tv.tv_usec = 999999;

        int r = select(maxfd + 1, &rfds, NULL, NULL, &tv);
        if (r < 0) {
            if (errno == EINTR) continue;
            break;
        }
        /* select 只等 100ms 一片（为了让取消标记及时生效），
         * 返回 0 只表示「这一片没有按键」，不是整体超时。
         * 必须回到循环顶部按 deadline 再等下一片——直接 break 会让
         * 用户还没来得及按键就返回「未检测到」，表现为校验没反应。 */
        if (r == 0) continue;

        int hit = 0;
        for (int i = 0; i < n && !hit; i++) {
            if (!FD_ISSET(fds[i], &rfds)) continue;
            struct input_event ev;
            ssize_t got;
            while ((got = read(fds[i], &ev, sizeof ev)) == (ssize_t)sizeof ev) {
                if (ev.type != EV_KEY) continue;
                if (ev.value != 1) continue;  /* 只认按下，忽略抬起(0)/长按重复(2) */
                int code = ev.code;
                int accept = (code == KEY_VOLUMEUP && wantUp) ||
                             (code == KEY_VOLUMEDOWN && wantDown);
                if (!accept) continue;
                if (hitCode) *hitCode = code;
                if (hitDev && devCap) snprintf(hitDev, devCap, "%s", devs[i]);
                hit = 1;
                break;
            }
            (void)got;
        }
        if (hit) { result = 1; break; }
    }

    for (int i = 0; i < n; i++) close(fds[i]);
    return result;
}

/*
 * getevent 回退：一个 event 设备都打不开时（权限 / SELinux）走这条。
 * 起一个 getevent -l 子进程，poll 读管道文本，匹配键名 + " DOWN"。
 * 必须带 " DOWN"：KEY_VOLUMEDOWN 键名本身含 DOWN，单看 DOWN 会把抬起算成按下。
 *
 * 不用 popen("timeout ...")：那会 fork /system/bin/sh，违背模块去 shell 的约定，
 * 且 KSU 下 sh 路径不稳。直接 exec getevent，超时/取消在本进程内控制。
 */
static int wait_getevent(int wantUp, int wantDown, int sec, const char *cancelFile,
                         int *hitCode, char *hitDev, size_t devCap) {
    int pfd[2];
    if (pipe(pfd) != 0) return 0;
    pid_t c = fork();
    if (c == 0) {
        close(pfd[0]);
        dup2(pfd[1], STDOUT_FILENO);
        dup2(pfd[1], STDERR_FILENO);
        if (pfd[1] > STDERR_FILENO) close(pfd[1]);
        setsid();
        execl("/system/bin/getevent", "getevent", "-l", (char *)NULL);
        execlp("getevent", "getevent", "-l", (char *)NULL);
        _exit(127);
    }
    close(pfd[1]);
    if (c < 0) { close(pfd[0]); return 0; }
    int fl = fcntl(pfd[0], F_GETFL, 0);
    fcntl(pfd[0], F_SETFL, fl | O_NONBLOCK);

    double deadline = now_sec() + (double)sec;
    int result = 0;
    static char line[4096];
    size_t llen = 0;
    for (;;) {
        if (cancelled(cancelFile)) { result = -1; break; }
        double left = deadline - now_sec();
        if (left <= 0.0) break;
        int slice = left < 0.1 ? (int)(left * 1000) : 100;
        struct pollfd pf = { pfd[0], POLLIN, 0 };
        int pr = poll(&pf, 1, slice);
        if (pr < 0) { if (errno == EINTR) continue; break; }
        if (pr == 0) continue;

        char tmp[2048];
        ssize_t nr;
        while ((nr = read(pfd[0], tmp, sizeof tmp - 1)) > 0) {
            for (ssize_t k = 0; k < nr; k++) {
                char ch = tmp[k];
                if (ch == '\n') {
                    line[llen] = 0;
                    const char *downcol = strstr(line, " DOWN");
                    if (downcol) {
                        if (wantUp && strstr(line, "KEY_VOLUMEUP")) {
                            if (hitCode) *hitCode = KEY_VOLUMEUP;
                            if (hitDev && devCap) snprintf(hitDev, devCap, "getevent");
                            result = 1;
                        } else if (wantDown && strstr(line, "KEY_VOLUMEDOWN")) {
                            if (hitCode) *hitCode = KEY_VOLUMEDOWN;
                            if (hitDev && devCap) snprintf(hitDev, devCap, "getevent");
                            result = 1;
                        }
                    }
                    llen = 0;
                    if (result) break;
                } else if (llen < sizeof line - 1) {
                    line[llen++] = ch;
                }
            }
            if (result) break;
        }
        if (result) break;
    }

    kill(c, SIGTERM);
    kill(-c, SIGTERM);
    usleep(200000);
    kill(c, SIGKILL);
    kill(-c, SIGKILL);
    int st;
    while (waitpid(c, &st, 0) < 0 && errno == EINTR) {}
    close(pfd[0]);
    return result;
}

int hm_key_scan_devs(char *out, size_t cap) {
    if (!out || !cap) return 0;
    out[0] = 0;
    int fds[MAX_FDS];
    char devs[MAX_FDS][64];
    int n = open_vol_devices(fds, devs, MAX_FDS);
    for (int i = 0; i < n; i++) {
        close(fds[i]);
        if (out[0]) strncat(out, " ", cap - strlen(out) - 1);
        strncat(out, devs[i], cap - strlen(out) - 1);
    }
    return n;
}

int hm_key_wait(int wantUp, int wantDown, int sec, const char *cancelFile,
                int *hitCode, char *hitDev, size_t devCap) {
    if (hitCode) *hitCode = 0;
    if (hitDev && devCap) hitDev[0] = 0;
    if (sec <= 0) sec = 10;

    if (cancelled(cancelFile)) return -1;

    int r = wait_evdev(wantUp, wantDown, sec, cancelFile, hitCode, hitDev, devCap);
    /* 只在一个 event 设备都打不开时回退 getevent。超时(0)和取消(-1)直接返回，
     * 否则 10s 超时再叠 10s 回退 = 20 秒，和 keysel.c 原版语义也不一致。 */
    if (r == -2) {
        r = wait_getevent(wantUp, wantDown, sec, cancelFile, hitCode, hitDev, devCap);
    }
    return r;
}
