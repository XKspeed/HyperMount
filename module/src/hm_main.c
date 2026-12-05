/*
 * hm —— 模块二进制的统一入口（busybox 风格）
 *
 * 原来 actiond / ctl / logd / probe / watchd / zip 各自是一个可执行文件，
 * 六个 ELF 各付一份动态段、重定位表、PLT 和一份重复的 i18n 文案表。
 * 现在全部链成 bin/hm 一个文件，bin/ 下的同名文件只留 73 字节的 sh 外壳：
 *
 *     取自身目录 → exec hm 原路径 参数
 *
 * 外壳把「自己原来叫什么路径」作为 argv[1] 传进来，这里按 basename 分发，
 * 并把这个完整路径继续当作子程序的 argv[0] —— ctl / watchd 都靠 argv[0]
 * 或 /proc/self/exe 反推模块目录，路径不能丢。
 *
 * 不用符号链接：模块包由自带的 zip 写出，符号链接存不住；外壳是普通文件，
 * 解压工具怎么处理都不影响。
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
int probe_main(void);

static void usage(void) {
    fprintf(stderr,
            "hm — 模块二进制入口\n"
            "用法: hm <actiond|ctl|logd|probe|watchd|zip> [参数...]\n"
            "一般通过 bin/ 下的同名外壳调用，不用直接执行 hm\n");
}

int main(int argc, char **argv) {
    if (argc < 2) { usage(); return 1; }

    const char *me = argv[1];
    char pathbuf[PATH_MAX];
    /* 直接 `hm ctl ...` 时 argv[1] 只是名字，补上 hm 所在目录，
       子程序反推模块目录才不会指错 */
    if (!strchr(me, '/')) {
        const char *slash = strrchr(argv[0], '/');
        if (slash) {
            int d = (int)(slash - argv[0]);
            if (d + 1 + (int)strlen(me) < (int)sizeof pathbuf) {
                snprintf(pathbuf, sizeof pathbuf, "%.*s/%s", d, argv[0], me);
                me = pathbuf;
            }
        }
    }
    argv[1] = (char *)me;             /* 子程序看到的 argv[0] 仍是完整路径 */

    const char *base = strrchr(me, '/');
    base = base ? base + 1 : me;

    if (!strcmp(base, "actiond")) return actiond_main(argc - 1, argv + 1);
    if (!strcmp(base, "ctl"))     return ctl_main(argc - 1, argv + 1);
    if (!strcmp(base, "logd"))    return logd_main(argc - 1, argv + 1);
    if (!strcmp(base, "watchd"))  return watchd_main(argc - 1, argv + 1);
    if (!strcmp(base, "zip"))     return zip_main(argc - 1, argv + 1);
    if (!strcmp(base, "probe"))   return probe_main();

    fprintf(stderr, "hm: 未知入口 %s\n", me);
    usage();
    return 1;
}
