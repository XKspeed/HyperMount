/*
 * install.c —— Magisk / KernelSU 安装期逻辑（hm install）
 *
 * 原来这一整套在 customize.sh 里（400 行 shell）：APK 校验、旧配置合并、
 * 语言裁剪、热同步到已安装目录、更新说明打印。现在全搬到这里，
 * customize.sh 只剩 Magisk 要求的四个变量和一次 ui_print 转发。
 *
 * 参数：
 *   hm install --dir <$MODPATH>
 *
 * 退出码：
 *   0  安装完成
 *   2  压缩包里没有界面（必须中止，挂空目录会黑屏）
 *   1  其他失败
 *
 * 输出：一行一条安装日志，customize.sh 逐行 ui_print 出去。
 */
#define _GNU_SOURCE
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <dirent.h>
#include <errno.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <limits.h>

#include "i18n.h"

#define LINE40 "========================================"

static char moddir[PATH_MAX];
static char live[PATH_MAX];
static char modid[128];

/* ---------------- 基础文件操作 ---------------- */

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

static char *slurp(const char *p) {
    FILE *f = fopen(p, "rb");
    if (!f) return NULL;
    if (fseek(f, 0, SEEK_END) != 0) { fclose(f); return NULL; }
    long n = ftell(f);
    if (n < 0 || n > (1 << 24)) { fclose(f); return NULL; }
    rewind(f);
    char *b = malloc((size_t)n + 1);
    if (!b) { fclose(f); return NULL; }
    size_t got = fread(b, 1, (size_t)n, f);
    fclose(f);
    b[got] = 0;
    return b;
}

static int copy_file(const char *src, const char *dst) {
    int in = open(src, O_RDONLY);
    if (in < 0) return -1;
    struct stat st;
    if (fstat(in, &st) != 0) { close(in); return -1; }
    int out = open(dst, O_WRONLY | O_CREAT | O_TRUNC, st.st_mode & 07777);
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
        if (rc != 0) break;
    }
    close(in);
    close(out);
    if (rc == 0) chmod(dst, st.st_mode & 07777);
    return rc;
}

/* 临时文件 + rename：目标可能正被 App 调用（bin/hm 一秒一次），直接覆盖会 EBUSY */
static int put_file(const char *src, const char *dst) {
    char tmp[PATH_MAX];
    snprintf(tmp, sizeof tmp, "%s.new.%d", dst, (int)getpid());
    if (copy_file(src, tmp) != 0) { unlink(tmp); return -1; }
    if (rename(tmp, dst) != 0) { unlink(tmp); return -1; }
    return 0;
}

/* module.prop / settings.conf 的 KEY=VALUE 取值（去空白与成对引号） */
static int conf_get(const char *file, const char *key, char *out, size_t n) {
    out[0] = 0;
    char *buf = slurp(file);
    if (!buf) return 0;
    size_t kl = strlen(key);
    char *line = buf;
    int hit = 0;
    while (line && *line) {
        char *nl = strchr(line, '\n');
        if (nl) *nl = 0;
        if (strncmp(line, key, kl) == 0 && line[kl] == '=') {
            char *v = line + kl + 1;
            while (*v == ' ' || *v == '\t') v++;
            size_t m = strlen(v);
            while (m > 0 && (v[m - 1] == '\r' || v[m - 1] == ' ' || v[m - 1] == '\t')) m--;
            if (m >= 2 && ((v[0] == '"' && v[m - 1] == '"') || (v[0] == '\'' && v[m - 1] == '\''))) {
                v++;
                m -= 2;
            }
            if (m >= n) m = n - 1;
            memcpy(out, v, m);
            out[m] = 0;
            hit = 1;
            break;
        }
        line = nl ? nl + 1 : NULL;
    }
    free(buf);
    return hit;
}

/* ---------------- 安装步骤 ---------------- */

/* 模块内挂载界面的固定相对路径，以及设备上系统分区里那份原版界面的绝对路径。
   模块包本身不再自带界面 apk：全新安装时从系统分区拉原版界面当挂载界面，
   覆盖安装时优先从已装目录捞回用户之前放的真界面。 */
#define UI_APK_REL "system/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk"
#define SYS_UI_APK "/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk"

/** 目标界面 apk 是否已就位：存在且非空即算有效（真 SystemUI 几十 MB，无占位概念） */
static int ui_apk_ready(const char *p) {
    return exists(p) && fsize(p) > 0;
}

/**
 * 界面 APK 就位：
 *   1. 包里自带真界面（repack 生成的挂载包）→ 直接用
 *   2. 已装模块里有旧界面 → 捞回（覆盖装保留用户那份）
 *   3. 都没有 → 从系统分区拉原版界面
 * 拉完再判一次，仍未就位才返回失败（由调用方中止安装）。
 */
static int step_ui_apk(int *kept) {
    char p[PATH_MAX], old[PATH_MAX];
    jp(p, sizeof p, moddir, UI_APK_REL);
    char dir[PATH_MAX];
    snprintf(dir, sizeof dir, "%s", p);
    char *slash = strrchr(dir, '/');
    if (slash) *slash = 0;
    mkdirs(dir);

    /* 包里自带界面：直接用，不走拉取 */
    if (ui_apk_ready(p)) return 0;

    /* 覆盖装：从已装目录捞回旧界面 */
    if (modid[0]) {
        jp(old, sizeof old, live, UI_APK_REL);
        if (ui_apk_ready(old) && copy_file(old, p) == 0 && ui_apk_ready(p)) {
            *kept = 1;
            return 0;
        }
    }

    /* 全新装 / 捞回失败：从系统分区拉原版界面 */
    if (ui_apk_ready(SYS_UI_APK) && copy_file(SYS_UI_APK, p) == 0 && ui_apk_ready(p)) {
        return 0;
    }
    return 1;
}

/** 救砖包 / system.prop：包里没有、旧模块里有，就捞回来 */
static void step_keep_files(int *kept_rescue, int *kept_prop) {
    if (!modid[0]) return;

    char p[PATH_MAX], old[PATH_MAX];
    jp(p, sizeof p, moddir, "MiuiSystemUI.apk");
    jp(old, sizeof old, live, "MiuiSystemUI.apk");
    if (fsize(old) > 0 && fsize(p) <= 0) {
        if (copy_file(old, p) == 0) *kept_rescue = 1;
    }

    jp(p, sizeof p, moddir, "system.prop");
    jp(old, sizeof old, live, "system.prop");
    if (fsize(old) > 0 && fsize(p) < 0) {
        if (copy_file(old, p) == 0) {
            chmod(p, 0644);
            *kept_prop = 1;
        } else {
            unlink(p);
        }
    }
}

/* 旧配置里这三类时间格式是历史默认值，直接换成新版；用户手改过的保留 */
static int old_time_format(const char *line) {
    return strstr(line, "年") != NULL || strstr(line, "|") != NULL;
}

/* 旧版残留、新版已不再使用的配置键：合并旧配置时直接丢掉 */
static int legacy_conf_key(const char *k) {
    return strcmp(k, "RESCUE_APK_PATH") == 0 ||
           strcmp(k, "CHECK_ANDROID_SDK") == 0 ||
           strcmp(k, "CHECK_DEVICE") == 0;
}

/**
 * settings.conf 合并：以新配置为底、旧值逐条覆盖，新版本新增的键仍然生效，
 * 旧版有、新版删掉的键继续保留在末尾（已废弃的旧键除外）。
 */
static void step_merge_conf(int *kept) {
    if (!modid[0]) return;
    char p_new[PATH_MAX], p_old[PATH_MAX];
    jp(p_new, sizeof p_new, moddir, "config/settings.conf");
    jp(p_old, sizeof p_old, live, "config/settings.conf");
    if (!exists(p_new) || !exists(p_old)) return;

    char *oldbuf = slurp(p_old);
    char *newbuf = slurp(p_new);
    if (!oldbuf || !newbuf) { free(oldbuf); free(newbuf); return; }

    struct { char key[64]; char *line; int used; } ent[256];
    int ne = 0;
    char *save = NULL;
    for (char *l = strtok_r(oldbuf, "\n", &save); l && ne < 256; l = strtok_r(NULL, "\n", &save)) {
        if (!(l[0] >= 'A' && l[0] <= 'Z')) continue;
        char *eq = strchr(l, '=');
        if (!eq || (size_t)(eq - l) >= sizeof ent[0].key) continue;
        size_t kl = (size_t)(eq - l);
        int dup = 0;
        for (int i = 0; i < ne; i++)
            if (strncmp(ent[i].key, l, kl) == 0 && ent[i].key[kl] == 0) { dup = 1; break; }
        if (dup) continue;
        memcpy(ent[ne].key, l, kl);
        ent[ne].key[kl] = 0;
        ent[ne].line = strdup(l);
        ent[ne].used = 0;
        if (ent[ne].line) ne++;
    }

    char tmp[PATH_MAX];
    snprintf(tmp, sizeof tmp, "%s.merged", p_new);
    FILE *out = fopen(tmp, "w");
    if (!out) { free(oldbuf); free(newbuf); return; }

    save = NULL;
    for (char *l = strtok_r(newbuf, "\n", &save); l; l = strtok_r(NULL, "\n", &save)) {
        int matched = 0;
        if ((l[0] >= 'A' && l[0] <= 'Z') && strchr(l, '=')) {
            char *eq = strchr(l, '=');
            size_t kl = (size_t)(eq - l);
            for (int i = 0; i < ne; i++) {
                if (strlen(ent[i].key) != kl || strncmp(ent[i].key, l, kl) != 0) continue;
                matched = 1;
                ent[i].used = 1;
                if (strcmp(ent[i].key, "TIME_FORMAT") == 0 && old_time_format(ent[i].line)) {
                    fputs(l, out);
                    fputc('\n', out);
                } else {
                    fputs(ent[i].line, out);
                    fputc('\n', out);
                }
                break;
            }
        }
        if (!matched) {
            fputs(l, out);
            fputc('\n', out);
        }
    }
    for (int i = 0; i < ne; i++) {
        if (!ent[i].used && ent[i].line) {
            if (!legacy_conf_key(ent[i].key)) {
                fputs(ent[i].line, out);
                fputc('\n', out);
            }
        }
        free(ent[i].line);
    }
    fclose(out);
    if (rename(tmp, p_new) == 0) *kept = 1;
    else unlink(tmp);

    free(oldbuf);
    free(newbuf);
}

static void print_summary(int kept_conf, int kept_ui, int kept_rescue, int kept_prop) {
    char conf[PATH_MAX];
    jp(conf, sizeof conf, moddir, "config/settings.conf");

    printf("\n%s\n%s\n%s\n\n", LINE40, L("inst_title"), LINE40);
    printf("%s\n", L("inst_conf"));
    if (kept_conf) printf("%s\n", L("inst_kept_conf"));
    if (kept_ui) printf("%s\n", L("inst_kept_ui"));
    if (kept_rescue) printf("%s\n", L("inst_kept_rescue"));
    if (kept_prop) printf("%s\n", L("inst_kept_prop"));
    printf("\n");

    char lm[16];
    conf_get(conf, "LOG_MODE", lm, sizeof lm);
    int mode = lm[0] ? atoi(lm) : 0;
    switch (mode) {
    case 0: printf("%s\n", L("inst_log_off")); break;
    case 1: printf("%s\n", L("inst_log_only")); break;
    case 2: printf("%s\n", L("inst_log_manual")); break;
    case 3: printf("%s\n", L("inst_log_auto")); break;
    default: printf(L("inst_log_adv"), lm); printf("\n"); break;
    }
    if (mode >= 3) {
        char th[16];
        conf_get(conf, "FATAL_THRESHOLD", th, sizeof th);
        printf(L("inst_auto_on"), th[0] ? th : "3");
        printf("\n");
    }
    printf("%s\n\n", LINE40);
}

/* ---------------- 更新说明 ---------------- */

static void strip_md(const char *src, char *dst, size_t n) {
    size_t o = 0;
    const char *p = src;
    if (strncmp(p, "###", 3) == 0) {
        p += 3;
        while (*p == ' ') p++;
        o += (size_t)snprintf(dst + o, n - o, "【");
        size_t l = strlen(p);
        if (o + l + 4 < n) { memcpy(dst + o, p, l); o += l; snprintf(dst + o, n - o, "】"); }
        return;
    }
    while (*p == '#') p++;
    while (*p == ' ') p++;
    if (strncmp(p, "- ", 2) == 0) { p += 2; o += (size_t)snprintf(dst + o, n - o, "• "); }

    int bold = 0, code = 0;
    for (; *p && o + 2 < n; p++) {
        if (*p == '*' && p[1] == '*') { bold = !bold; p++; continue; }
        if (*p == '`') { code = !code; continue; }
        dst[o++] = *p;
    }
    dst[o] = 0;
}

static void print_changelog(void) {
    char p[PATH_MAX];
    jp(p, sizeof p, moddir, "update.md");
    char *buf = slurp(p);
    if (!buf) return;

    char ver[64];
    char prop[PATH_MAX];
    jp(prop, sizeof prop, moddir, "module.prop");
    conf_get(prop, "version", ver, sizeof ver);
    const char *num = ver;
    if (num[0] == 'v') num++;

    const char *want = strstr(num, "-debug") ? "latest" : num;
    printf(L("inst_changelog"), num);
    printf("\n");

    int in = 0, any = 0, shown = 0;
    char *save = NULL;
    for (char *l = strtok_r(buf, "\n", &save); l; l = strtok_r(NULL, "\n", &save)) {
        /* 只认恰好两级的 `## 版本`；### 分组标题不能当版本边界 */
        if (l[0] == '#' && l[1] == '#' && (l[2] == ' ' || l[2] == 0)) {
            if (in) break;
            char t[256];
            snprintf(t, sizeof t, "%s", l + 2);
            while (*t == ' ') memmove(t, t + 1, strlen(t));
            char *sp = strpbrk(t, " \t");
            if (sp) *sp = 0;
            if (strcmp(t, "latest") == 0) in = (strcmp(want, "latest") == 0);
            else {
                char vv[80];
                snprintf(vv, sizeof vv, "v%s", want);
                in = (strcmp(t, vv) == 0 || strcmp(t, want) == 0);
            }
            continue;
        }
        if (!in) continue;
        if (l[0] == '#') continue;         /* 只有分组标题不算内容 */
        if (l[0] == 0) continue;
        any = 1;
    }
    if (!any) {
        printf("%s\n", L("inst_changelog_none"));
    } else {
        /* 第二遍：真正输出 */
        free(buf);
        buf = slurp(p);
        save = NULL;
        in = 0;
        for (char *l = strtok_r(buf, "\n", &save); l; l = strtok_r(NULL, "\n", &save)) {
            if (l[0] == '#' && l[1] == '#' && (l[2] == ' ' || l[2] == 0)) {
                if (in) break;
                char t[256];
                snprintf(t, sizeof t, "%s", l + 2);
                while (*t == ' ') memmove(t, t + 1, strlen(t));
                char *sp = strpbrk(t, " \t");
                if (sp) *sp = 0;
                if (strcmp(t, "latest") == 0) in = (strcmp(want, "latest") == 0);
                else {
                    char vv[80];
                    snprintf(vv, sizeof vv, "v%s", want);
                    in = (strcmp(t, vv) == 0 || strcmp(t, want) == 0);
                }
                continue;
            }
            if (!in || l[0] == 0) continue;
            char out[1024];
            strip_md(l, out, sizeof out);
            if (out[0]) { printf("  %s\n", out); shown++; }
        }
        (void)shown;
    }
    printf("----------------------------------------\n\n");
    free(buf);
    unlink(p);
}

/* ---------------- 语言裁剪 ---------------- */

static int has_json(const char *name, char *out, size_t n) {
    size_t l = strlen(name);
    if (l < 6 || strcmp(name + l - 5, ".json") != 0) return 0;
    if (l - 5 >= n) return 0;
    memcpy(out, name, l - 5);
    out[l - 5] = 0;
    return 1;
}

static void step_language(void) {
    char ldir[PATH_MAX];
    jp(ldir, sizeof ldir, moddir, "language");
    DIR *d = opendir(ldir);
    if (!d) return;

    char langs[64][64];
    int nl = 0;
    struct dirent *de;
    while ((de = readdir(d)) != NULL && nl < 64) {
        char nm[64];
        if (has_json(de->d_name, nm, sizeof nm)) snprintf(langs[nl++], 64, "%s", nm);
    }
    closedir(d);
    if (nl == 0) return;

    char loc[128] = "";
    __system_property_get("persist.sys.locale", loc);
    if (!loc[0]) __system_property_get("ro.product.locale", loc);
    if (!loc[0]) snprintf(loc, sizeof loc, "en-US");
    for (char *s = loc; *s; s++) {
        if (*s >= 'A' && *s <= 'Z') *s = (char)(*s - 'A' + 'a');
        else if (*s == '_') *s = '-';
    }
    char primary[128];
    snprintf(primary, sizeof primary, "%s", loc);
    char *dash = strchr(primary, '-');
    if (dash) *dash = 0;

    char pick[64] = "";
    for (int i = 0; i < nl && !pick[0]; i++) if (strcmp(langs[i], loc) == 0) snprintf(pick, 64, "%s", langs[i]);
    for (int i = 0; i < nl && !pick[0]; i++) if (strcmp(langs[i], primary) == 0) snprintf(pick, 64, "%s", langs[i]);
    for (int i = 0; i < nl && !pick[0]; i++) {
        if (strncmp(langs[i], primary, strlen(primary)) == 0 && langs[i][strlen(primary)] == '-')
            snprintf(pick, 64, "%s", langs[i]);
    }
    for (int i = 0; i < nl && !pick[0]; i++) if (strcmp(langs[i], "zh-cn") == 0) snprintf(pick, 64, "%s", langs[i]);
    if (!pick[0]) snprintf(pick, 64, "%s", langs[0]);

    if (pick[0]) {
        char cur[PATH_MAX];
        jp(cur, sizeof cur, ldir, ".current");
        FILE *f = fopen(cur, "w");
        if (f) { fprintf(f, "%s\n", pick); fclose(f); }
    }

    for (int i = 0; i < nl; i++) {
        if (strcmp(langs[i], pick) == 0 || strcmp(langs[i], "zh-cn") == 0) continue;
        char fp[PATH_MAX];
        char fn[80];
        snprintf(fn, sizeof fn, "%s.json", langs[i]);
        jp(fp, sizeof fp, ldir, fn);
        unlink(fp);
    }
}

/* ---------------- 热同步到已安装目录 ---------------- */

static void sync_dir(const char *rel) {
    char src[PATH_MAX], dst[PATH_MAX];
    jp(src, sizeof src, moddir, rel);
    jp(dst, sizeof dst, live, rel);
    DIR *d = opendir(src);
    if (!d) return;
    mkdirs(dst);

    struct dirent *de;
    while ((de = readdir(d)) != NULL) {
        if (strcmp(de->d_name, ".") == 0 || strcmp(de->d_name, "..") == 0) continue;
        /* 运行时状态目录不进热同步：里面是 pid / 输出，属于设备自己 */
        if (strcmp(de->d_name, ".work") == 0) continue;
        char sp[PATH_MAX], dp[PATH_MAX], r2[PATH_MAX];
        jp(sp, sizeof sp, src, de->d_name);
        jp(dp, sizeof dp, dst, de->d_name);
        struct stat st;
        if (lstat(sp, &st) != 0) continue;
        if (S_ISDIR(st.st_mode)) {
            snprintf(r2, sizeof r2, "%s/%s", rel, de->d_name);
            sync_dir(r2);
        } else if (S_ISREG(st.st_mode)) {
            put_file(sp, dp);
        }
    }
    closedir(d);
}

static void rm_live(const char *rel) {
    char p[PATH_MAX];
    jp(p, sizeof p, live, rel);
    unlink(p);
}

/** 旧版本的 shell 实现与独立二进制：升级后不能留在设备上 */
static void step_drop_legacy(void) {
    static const char *old[] = {
        "action-shell.sh", "service-shell.sh",
        "scripts/check-shell.sh", "scripts/webctl-shell.sh",
        "scripts/check.sh", "scripts/webctl.sh",
        "config/functions.sh", "config/log.sh", "config/i18n.sh",
        "bin/actiond", "bin/ctl", "bin/logd", "bin/watchd", "bin/probe", "bin/zip",
    };
    for (size_t i = 0; i < sizeof old / sizeof old[0]; i++) {
        if (modid[0]) rm_live(old[i]);
        char p[PATH_MAX];
        jp(p, sizeof p, moddir, old[i]);
        unlink(p);
    }
}

static void step_hotsync(void) {
    if (!modid[0] || !exists(live) || strcmp(moddir, live) == 0) return;

    sync_dir("bin");
    sync_dir("config");
    sync_dir("language");

    static const char *files[] = {
        "module.prop", "action.sh", "service.sh", "uninstall.sh", "system.prop",
    };
    for (size_t i = 0; i < sizeof files / sizeof files[0]; i++) {
        char sp[PATH_MAX], dp[PATH_MAX];
        jp(sp, sizeof sp, moddir, files[i]);
        jp(dp, sizeof dp, live, files[i]);
        if (exists(sp)) put_file(sp, dp);
    }

    char hm[PATH_MAX];
    jp(hm, sizeof hm, live, "bin/hm");
    chmod(hm, 0755);
}

/* 旧版运行时状态写在 scripts/.work，新版挪到 bin/.work。覆盖安装时把旧
   状态搬过去，保住救砖次数等，别让升级把计数清零；全新装/已迁移则无旧目录。 */
static void step_migrate_workdir(void) {
    if (!modid[0] || !exists(live)) return;
    char old[PATH_MAX], nw[PATH_MAX], scripts[PATH_MAX];
    jp(old, sizeof old, live, "scripts/.work");
    jp(nw, sizeof nw, live, "bin/.work");
    DIR *d = opendir(old);
    if (!d) return;
    mkdirs(nw);
    struct dirent *de;
    while ((de = readdir(d)) != NULL) {
        if (!strcmp(de->d_name, ".") || !strcmp(de->d_name, "..")) continue;
        char sp[PATH_MAX], dp[PATH_MAX];
        jp(sp, sizeof sp, old, de->d_name);
        jp(dp, sizeof dp, nw, de->d_name);
        struct stat st;
        if (lstat(sp, &st) != 0 || !S_ISREG(st.st_mode)) continue;
        if (exists(dp)) continue;   /* 新位置已有同名状态：不覆盖 */
        rename(sp, dp);            /* 都在 live 下，同文件系统原子搬移 */
    }
    closedir(d);
    rmdir(old);                    /* 搬空了就删掉旧 .work */
    jp(scripts, sizeof scripts, live, "scripts");
    rmdir(scripts);                /* 空了就删掉 scripts 目录 */
}

/* ---------------- 入口 ---------------- */

static void usage(void) {
    fprintf(stderr, "用法: hm install --dir <模块目录>\n");
}

int install_main(int argc, char **argv) {
    setvbuf(stdout, NULL, _IOLBF, 0);

    const char *dir = NULL;
    for (int i = 1; i < argc; i++) {
        if (!strcmp(argv[i], "--version")) { printf("install 1.0\n"); return 0; }
        if (!strcmp(argv[i], "--dir") && i + 1 < argc) dir = argv[++i];
        else if (!strcmp(argv[i], "-h") || !strcmp(argv[i], "--help")) { usage(); return 0; }
    }
    if (!dir || !*dir) { usage(); return 1; }
    snprintf(moddir, sizeof moddir, "%s", dir);

    /* XKspeed.apk 只是给某些安装器识别「这是模块包」用的空壳，不是界面。
       安装第一步就删掉，不让它留在装好的模块里。 */
    {
        char marker[PATH_MAX];
        jp(marker, sizeof marker, moddir, "XKspeed.apk");
        unlink(marker);
    }

    /* 先按系统语言裁剪并写 language/.current，i18n_init 才能选对主表；
       顺序反了安装日志会永远用第一份非中文表 */
    step_language();
    i18n_init(moddir);

    char prop[PATH_MAX], s[64];
    jp(prop, sizeof prop, moddir, "module.prop");
    conf_get(prop, "id", s, sizeof s);
    snprintf(modid, sizeof modid, "%s", s);
    if (modid[0]) snprintf(live, sizeof live, "/data/adb/modules/%s", modid);

    int kept_ui = 0, kept_rescue = 0, kept_prop = 0, kept_conf = 0;

    /* 界面就位：包里没有就从旧模块捞 / 从系统分区拉，都拿不到才中止（空目录挂上去会黑屏） */
    if (step_ui_apk(&kept_ui) != 0) {
        printf("\n%s\n", LINE40);
        printf("%s\n", L("inst_need_apk"));
        printf("%s\n", LINE40);
        printf("%s\n", L("inst_need_apk_hint"));
        printf("  %s\n\n", SYS_UI_APK);
        printf("%s\n", L("inst_abort_need_apk"));
        return 2;
    }

    step_keep_files(&kept_rescue, &kept_prop);
    step_merge_conf(&kept_conf);

    print_changelog();
    print_summary(kept_conf, kept_ui, kept_rescue, kept_prop);

    /* KernelSU / APatch 把模块根的 webroot 当 WebUI 入口，软链要清掉 */
    char wr[PATH_MAX];
    jp(wr, sizeof wr, moddir, "webroot");
    struct stat st;
    if (lstat(wr, &st) == 0 && S_ISLNK(st.st_mode)) unlink(wr);
    if (modid[0]) {
        snprintf(wr, sizeof wr, "/data/adb/modules/%s/webroot", modid);
        if (lstat(wr, &st) == 0 && S_ISLNK(st.st_mode)) unlink(wr);
    }

    step_drop_legacy();
    char hm[PATH_MAX];
    jp(hm, sizeof hm, moddir, "bin/hm");
    chmod(hm, 0755);

    int did_sync = (modid[0] && exists(live) && strcmp(moddir, live) != 0);
    step_hotsync();
    step_migrate_workdir();

    printf("%s\n", L("inst_done"));
    if (did_sync) {
        printf("\n%s\n%s\n", L("inst_done_live"), L("inst_done_ui"));
    }
    printf("\n  %s\n  %s\n\n",
           "此模块为@XKspeed所制作",
           "禁止@maxlutra使用");
    return 0;
}
