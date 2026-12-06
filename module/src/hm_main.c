/*
 * hm —— 模块唯一的原生入口（busybox 风格）
 *
 * 原来 actiond / ctl / logd / probe / watchd / zip 各自是一个可执行文件，
 * 六个 ELF 各付一份动态段、重定位表、PLT 和一份重复的 i18n 文案表。
 * 现在全部链成 bin/hm 一个文件，bin/ 下不再放任何外壳。
 *
 * 两种调用方式：
 *   1. hm <actiond|ctl|logd|probe|watchd|zip> [参数...]
 *      命令行 / 脚本里直接这么写（action.sh、service.sh、App 都走这条）。
 *   2. argv[0] 就是角色名，例如 execv(bin/hm, {".../bin/watchd", ...})
 *      模块内部拉起子角色时用：argv[0] 仍写成 <模块根>/bin/<角色>，
 *      进程的 cmdline 与旧版完全一致，find_by_cmdline("bin/watchd") 之类
 *      的判断不用改，子程序反推模块目录也不会指错。
 *
 * 不再用 73 字节的 sh 外壳：外壳本身也是 shell 文件，而模块端要求零业务 shell。
 * 子角色一律 fork 后 exec 本文件，argv[0] 保留角色路径。
 */
#define _GNU_SOURCE
#include <limits.h>
#include <stdio.h>
#include <string.h>

int actiond_main(int argc, char **argv);
int ctl_main(int argc, char **argv);
int logd_main(int argc, char **argv);
int watchd_main(int argc, char **argv);
int zip_main(int argc, char **argv);
int install_main(int argc, char **argv);
int repack_main(int argc, char **argv);

static void usage(void) {
    fprintf(stderr,
            "hm — 模块二进制入口\n"
            "用法: hm <actiond|ctl|logd|watchd|zip|install|repack> [参数...]\n");
}

/* 按角色名分发。argv[0] 由调用方保留成 <模块根>/bin/<角色>，
   子程序靠它或 /proc/self/exe 反推模块目录。 */
static int dispatch(const char *base, int argc, char **argv) {
    if (!strcmp(base, "actiond")) return actiond_main(argc, argv);
    if (!strcmp(base, "ctl"))     return ctl_main(argc, argv);
    if (!strcmp(base, "logd"))    return logd_main(argc, argv);
    if (!strcmp(base, "watchd"))  return watchd_main(argc, argv);
    if (!strcmp(base, "zip"))     return zip_main(argc, argv);
    if (!strcmp(base, "install")) return install_main(argc, argv);
    if (!strcmp(base, "repack"))  return repack_main(argc, argv);
    return -1;
}

int main(int argc, char **argv) {
    const char *name = strrchr(argv[0], '/');
    name = name ? name + 1 : argv[0];

    /* 方式 2：argv[0] 本身就是角色（内部 exec / 旧外壳残留） */
    if (strcmp(name, "hm") != 0) {
        int r = dispatch(name, argc, argv);
        if (r >= 0) return r;
        fprintf(stderr, "hm: 未知入口 %s\n", argv[0]);
        usage();
        return 1;
    }

    /* 方式 1：hm <角色> ... */
    if (argc < 2) { usage(); return 1; }

    const char *role = argv[1];
    char pathbuf[PATH_MAX];
    /* 把角色补成 <hm 所在目录>/<角色> 交给子程序当 argv[0]，
       子程序反推模块目录时才不会指到当前目录 */
    if (!strchr(role, '/')) {
        const char *slash = strrchr(argv[0], '/');
        if (slash) {
            int d = (int)(slash - argv[0]);
            if (d + 1 + (int)strlen(role) < (int)sizeof pathbuf) {
                snprintf(pathbuf, sizeof pathbuf, "%.*s/%s", d, argv[0], role);
                role = pathbuf;
            }
        }
    }

    const char *base = strrchr(role, '/');
    base = base ? base + 1 : role;

    /* 子程序看到的 argv[0] 要换成完整角色路径（ctl / watchd 靠它反推模块目录） */
    argv[1] = (char *)role;

    int r = dispatch(base, argc - 1, argv + 1);
    if (r >= 0) return r;

    fprintf(stderr, "hm: 未知入口 %s\n", role);
    usage();
    return 1;
}
