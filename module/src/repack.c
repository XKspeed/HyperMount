/*
 * repack.c —— 把当前模块重打成「挂载界面」包（hm repack）
 *
 * 原实现在模块根的 repack.sh（267 行 shell + 两段 heredoc 模板），
 * App 的「保存为挂载模块」调它。现在整段搬进 C：
 *   - 模板逐字保留（repack_templates.h 由原脚本生成）
 *   - 打 zip 直接调用内置 zip_main，不再 exec bin/zip
 *
 * 用法（与原脚本位置参数一致，App 不用改参数顺序）：
 *   hm repack [输出.zip] [名称] [版本] [versionCode] [作者] [简介] [带system.prop]
 *
 * 产物只保留：system/ 界面 apk + module.prop + customize.sh + META-INF
 * （system.prop 仅在开关打开且源文件存在时带上）。
 */
#define _GNU_SOURCE
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <dirent.h>
#include <errno.h>
#include <limits.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <sys/wait.h>

#include "repack_templates.h"

int zip_main(int argc, char **argv);

static char moddir[PATH_MAX];

static void jp(char *dst, size_t n, const char *a, const char *b) {
    snprintf(dst, n, "%s/%s", a, b);
}

static long long fsize(const char *p) {
    struct stat st;
    if (stat(p, &st) != 0) return -1;
    return (long long)st.st_size;
}

static int exists(const char *p) {
    struct stat st;
    return stat(p, &st) == 0;
}

static void mkdirs(const char *p) {
    char buf[PATH_MAX];
    snprintf(buf, sizeof buf, "%s", p);
    for (char *s = buf + 1; *s; s++) {
        if (*s != '/') continue;
        *s = 0;
        mkdir(buf, 0755);
        *s = '/';
    }
    mkdir(buf, 0755);
}

static int copy_file(const char *src, const char *dst) {
    int in = open(src, O_RDONLY);
    if (in < 0) return -1;
    int out = open(dst, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (out < 0) { close(in); return -1; }
    char buf[65536];
    int rc = 0;
    for (;;) {
        ssize_t r = read(in, buf, sizeof buf);
        if (r == 0) break;
        if (r < 0) { if (errno == EINTR) continue; rc = -1; break; }
        ssize_t off = 0;
        while (off < r) {
            ssize_t w = write(out, buf + off, (size_t)(r - off));
            if (w <= 0) { rc = -1; break; }
            off += w;
        }
        if (rc) break;
    }
    close(in);
    close(out);
    return rc;
}

static int write_str(const char *path, const char *data) {
    FILE *f = fopen(path, "wb");
    if (!f) return -1;
    size_t n = strlen(data);
    int rc = fwrite(data, 1, n, f) == n ? 0 : -1;
    if (fclose(f) != 0) rc = -1;
    return rc;
}

static void rm_rf(const char *path) {
    struct stat st;
    if (lstat(path, &st) != 0) return;
    if (!S_ISDIR(st.st_mode)) { unlink(path); return; }
    DIR *d = opendir(path);
    if (d) {
        struct dirent *de;
        while ((de = readdir(d)) != NULL) {
            if (strcmp(de->d_name, ".") == 0 || strcmp(de->d_name, "..") == 0) continue;
            char p[PATH_MAX];
            jp(p, sizeof p, path, de->d_name);
            rm_rf(p);
        }
        closedir(d);
    }
    rmdir(path);
}

int repack_main(int argc, char **argv) {
    setvbuf(stdout, NULL, _IOLBF, 0);

    const char *out = NULL;
    const char *p_name = "系统模块挂载";
    const char *p_ver = "v1";
    const char *p_vcode = "2";
    const char *p_author = "XKspeed";
    const char *p_desc = "挂载系统界面，做好黑屏救砖措施。";
    int p_sysprop = 0;

    int argi = 1;
    const char *dirarg = NULL;
    if (argi < argc && strcmp(argv[argi], "--dir") == 0 && argi + 1 < argc) {
        dirarg = argv[argi + 1];
        argi += 2;
    }
    if (argi < argc) out = argv[argi++];
    if (argi < argc) p_name = argv[argi++];
    if (argi < argc) p_ver = argv[argi++];
    if (argi < argc) p_vcode = argv[argi++];
    if (argi < argc) p_author = argv[argi++];
    if (argi < argc) p_desc = argv[argi++];
    if (argi < argc) p_sysprop = atoi(argv[argi++]);

    if (dirarg && *dirarg) {
        snprintf(moddir, sizeof moddir, "%s", dirarg);
    } else {
        char exe[PATH_MAX];
        ssize_t r = readlink("/proc/self/exe", exe, sizeof exe - 1);
        if (r > 0) {
            exe[r] = 0;
            char *s = strrchr(exe, '/');
            if (s) *s = 0;              /* bin */
            s = strrchr(exe, '/');
            if (s) *s = 0;              /* 模块根 */
            snprintf(moddir, sizeof moddir, "%s", exe);
        } else {
            snprintf(moddir, sizeof moddir, ".");
        }
    }

    char ui[PATH_MAX];
    jp(ui, sizeof ui, moddir, "system/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk");
    if (fsize(ui) <= 0) {
        printf("ERROR 界面文件不存在或为 0 字节：%s\n", ui);
        printf("先把你的 MiuiSystemUI.apk 覆盖到 system/system_ext/priv-app/MiuiSystemUI/ 再运行\n");
        return 1;
    }

    /* 输出路径先转绝对路径：打 zip 时会 chdir 到暂存目录 */
    char out_abs[PATH_MAX];
    if (!out || !*out) {
        char cwd[PATH_MAX];
        if (!getcwd(cwd, sizeof cwd)) snprintf(cwd, sizeof cwd, ".");
        snprintf(out_abs, sizeof out_abs, "%s/SystemUI_mount_挂载界面.zip", cwd);
    } else if (out[0] == '/') {
        snprintf(out_abs, sizeof out_abs, "%s", out);
    } else {
        char cwd[PATH_MAX];
        if (!getcwd(cwd, sizeof cwd)) snprintf(cwd, sizeof cwd, ".");
        snprintf(out_abs, sizeof out_abs, "%s/%s", cwd, out);
    }

    /* 暂存目录建在模块目录内：与界面 apk 同一文件系统，可以硬链接，省一次几十 MB 拷贝 */
    char tmpl[PATH_MAX];
    char *stage = NULL;
    snprintf(tmpl, sizeof tmpl, "%s/.repack.XXXXXX", moddir);
    if (mkdtemp(tmpl)) stage = tmpl;
    if (!stage) {
        char tmp2[] = "/tmp/.repack.XXXXXX";
        if (mkdtemp(tmp2)) {
            snprintf(tmpl, sizeof tmpl, "%s", tmp2);
            stage = tmpl;
        }
    }
    if (!stage) {
        printf("ERROR 无法创建临时目录\n");
        return 1;
    }

    int rc = 1;
    char apkdir[PATH_MAX], dst_apk[PATH_MAX];
    jp(apkdir, sizeof apkdir, stage, "system/system_ext/priv-app/MiuiSystemUI");
    mkdirs(apkdir);
    jp(dst_apk, sizeof dst_apk, apkdir, "MiuiSystemUI.apk");
    if (link(ui, dst_apk) != 0 && copy_file(ui, dst_apk) != 0) {
        printf("ERROR 复制界面文件失败\n");
        goto done;
    }

    char prop[PATH_MAX];
    jp(prop, sizeof prop, stage, "module.prop");
    char propbuf[4096];
    snprintf(propbuf, sizeof propbuf,
             "id=systemui_mount\n"
             "name=%s\n"
             "version=%s\n"
             "versionCode=%s\n"
             "author=%s\n"
             "description=%s\n",
             p_name, p_ver, p_vcode, p_author, p_desc);
    if (write_str(prop, propbuf) != 0) { printf("ERROR 写入 module.prop 失败\n"); goto done; }

    if (p_sysprop == 1) {
        char sp_src[PATH_MAX], sp_dst[PATH_MAX];
        jp(sp_src, sizeof sp_src, moddir, "system.prop");
        jp(sp_dst, sizeof sp_dst, stage, "system.prop");
        if (exists(sp_src)) {
            if (copy_file(sp_src, sp_dst) == 0) chmod(sp_dst, 0644);
        }
    }

    char mdir[PATH_MAX], f_cust[PATH_MAX], f_script[PATH_MAX], f_ub[PATH_MAX];
    jp(mdir, sizeof mdir, stage, "META-INF/com/google/android");
    mkdirs(mdir);
    jp(f_cust, sizeof f_cust, stage, "customize.sh");
    jp(f_script, sizeof f_script, mdir, "updater-script");
    jp(f_ub, sizeof f_ub, mdir, "update-binary");

    if (write_str(f_cust, REPACK_CUSTOMIZE) != 0) { printf("ERROR 写入 customize.sh 失败\n"); goto done; }
    if (write_str(f_script, "#MAGISK\n") != 0) { printf("ERROR 写入 updater-script 失败\n"); goto done; }
    if (write_str(f_ub, REPACK_UPDATE_BINARY) != 0) { printf("ERROR 写入 update-binary 失败\n"); goto done; }
    chmod(f_ub, 0755);

    char outdir[PATH_MAX];
    snprintf(outdir, sizeof outdir, "%s", out_abs);
    char *slash = strrchr(outdir, '/');
    if (slash) { *slash = 0; mkdirs(outdir); }
    unlink(out_abs);

    /* zip 在子进程里跑：zip_main 出错会 exit()，父进程还要负责清理暂存目录 */
    pid_t p = fork();
    if (p == 0) {
        chdir(stage);
        char *zargv[] = {"zip", "-r", "-q", out_abs, ".", NULL};
        _exit(zip_main(5, zargv));
    }
    int st = 0;
    if (p > 0) waitpid(p, &st, 0);
    if (p <= 0 || !WIFEXITED(st) || WEXITSTATUS(st) != 0) {
        printf("ERROR 打 zip 失败\n");
        goto done;
    }
    if (fsize(out_abs) <= 0) {
        printf("ERROR 打出的 zip 是空的\n");
        goto done;
    }

    printf("OK %s\n", out_abs);
    rc = 0;

done:
    rm_rf(stage);
    return rc;
}
