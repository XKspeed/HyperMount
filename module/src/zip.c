/*
 * zip —— 极简 zip 打包器，专供 repack.sh 导出挂载模块用。
 *
 * 只实现 repack.sh 需要的那一种调用：
 *     zip -r -q OUT.zip .
 * 即：递归把当前目录下所有普通文件/目录打进 zip，静默，一级压缩。
 *
 * 为什么不用系统的 zip：toybox / Magisk busybox 都不带 zip applet，
 * 所以模块必须自带一个。这里用 NDK 自带 zlib（静态链入）编动态版，
 * 只依赖 libc + libdl（Android 标配），体积 ~59KB。
 *
 * ZIP 结构：
 *   [local file header + 数据] ... [central directory] ... [EOCD]
 * 用 zlib raw deflate（deflateInit2 窗口 -15）对应 zip 的 deflate(8)，
 * 压缩等级 Z_BEST_SPEED（一级，和旧版一致）。目录写成 store 空条目。
 *
 * 大文件（MiuiSystemUI.apk 可达几十 MB、本身已压缩、一级 deflate 压不动）
 * 必须流式处理：先写 crc/csize/usize=0 的 local header 占位，边压边把数据
 * 直接写文件，最后 seek 回填三个字段。绝不能把整文件压缩结果攒在固定
 * 缓冲里——apk 压不动时输出会超缓冲，deflate 返回 Z_BUF_ERROR 直接把
 * 导出弄坏（曾导致只写出几层空目录的残缺包）。
 *
 * 时间用固定 DOS 值 1980-01-01，相同内容打出完全一致的 zip。
 */
#define _GNU_SOURCE
#include <dirent.h>
#include <fcntl.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>
#include <zlib.h>

#define DOS_TIME 0
#define DOS_DATE 0x0021
#define IO_BUF (64 * 1024)

static void wr(FILE *f, const void *p, size_t n) { fwrite(p, 1, n, f); }

typedef struct {
    char *name;
    uint32_t crc, csize, usize, off;
    uint16_t method;
    int isdir;
} Ent;
static Ent *ents;
static size_t nent, capent;

static void add_ent(const char *name, uint32_t crc, uint32_t cs, uint32_t us,
                    uint32_t off, uint16_t method, int isdir) {
    if (nent == capent) {
        capent = capent ? capent * 2 : 64;
        Ent *e = realloc(ents, capent * sizeof *ents);
        if (!e) exit(2);
        ents = e;
    }
    Ent *e = &ents[nent++];
    e->name = strdup(name);
    if (!e->name) exit(2);
    e->crc = crc; e->csize = cs; e->usize = us; e->off = off;
    e->method = method; e->isdir = isdir;
}

static void write_local(FILE *out, const char *name, uint32_t crc,
                        uint32_t cs, uint32_t us, uint16_t method) {
    uint8_t h[30] = {0};
    h[0]=0x50; h[1]=0x4b; h[2]=0x03; h[3]=0x04;
    h[4]=20;
    h[8]=(uint8_t)method;
    h[10]=(uint8_t)DOS_TIME; h[11]=(uint8_t)(DOS_TIME>>8);
    h[12]=(uint8_t)DOS_DATE; h[13]=(uint8_t)(DOS_DATE>>8);
    uint32_t nl=(uint32_t)strlen(name);
    memcpy(h+14, &crc, 4);
    memcpy(h+18, &cs, 4);
    memcpy(h+22, &us, 4);
    memcpy(h+26, &nl, 4);
    wr(out, h, sizeof h);
    wr(out, name, nl);
}

/* 写一个普通文件条目：占位 header → 流式压缩直写 → seek 回填 crc/size。 */
static void write_file(FILE *out, const char *path, const char *zname,
                       uint8_t *in, uint8_t *cmp) {
    uint32_t off = (uint32_t)ftello(out);
    write_local(out, zname, 0, 0, 0, 8);   /* 占位，稍后回填 */

    int fd = open(path, O_RDONLY);
    if (fd < 0) { fprintf(stderr, "zip: 打不开 %s\n", path); exit(2); }
    z_stream zs;
    memset(&zs, 0, sizeof zs);
    if (deflateInit2(&zs, 1, Z_DEFLATED, -15, 8, Z_DEFAULT_STRATEGY) != Z_OK) {
        fprintf(stderr, "zip: deflateInit 失败\n"); exit(2);
    }
    uint32_t crc = 0, total = 0, comp = 0;
    ssize_t n;
    while ((n = read(fd, in, IO_BUF)) > 0) {
        crc = (uint32_t)crc32(crc, in, (unsigned)n);
        total += (uint32_t)n;
        zs.next_in = in; zs.avail_in = (unsigned)n;
        do {
            zs.next_out = cmp; zs.avail_out = IO_BUF;  /* 每次全新缓冲 */
            int r = deflate(&zs, Z_NO_FLUSH);
            if (r != Z_OK) { fprintf(stderr, "zip: deflate 失败\n"); exit(2); }
            size_t produced = IO_BUF - zs.avail_out;
            if (produced) wr(out, cmp, produced);       /* 立即写走，不累积 */
            comp += (uint32_t)produced;
        } while (zs.avail_in > 0 || zs.avail_out == 0);
    }
    close(fd);
    zs.next_in = NULL; zs.avail_in = 0;
    for (;;) {
        zs.next_out = cmp; zs.avail_out = IO_BUF;
        int r = deflate(&zs, Z_FINISH);
        size_t produced = IO_BUF - zs.avail_out;
        if (produced) wr(out, cmp, produced);
        comp += (uint32_t)produced;
        if (r == Z_STREAM_END) break;
        if (r != Z_OK) { fprintf(stderr, "zip: deflate finish 失败\n"); exit(2); }
    }
    deflateEnd(&zs);

    /* 回填 local header @14 crc / @18 csize / @22 usize */
    long end = ftello(out);
    if (fseek(out, (long)off + 14, SEEK_SET) != 0) { perror("zip: seek"); exit(2); }
    uint8_t fix[12];
    memcpy(fix,     &crc,  4);
    memcpy(fix + 4, &comp, 4);
    memcpy(fix + 8, &total, 4);
    wr(out, fix, 12);
    if (fseek(out, end, SEEK_SET) != 0) { perror("zip: seek"); exit(2); }

    add_ent(zname, crc, comp, total, off, 8, 0);
}

/* 递归遍历 base，rel 为相对路径（无 ./ 前缀） */
static void walk(FILE *out, const char *base, const char *rel,
                 uint8_t *in, uint8_t *cmp) {
    char dirpath[4096];
    if (rel[0]) snprintf(dirpath, sizeof dirpath, "%s/%s", base, rel);
    else snprintf(dirpath, sizeof dirpath, "%s", base);
    DIR *d = opendir(dirpath);
    if (!d) return;
    struct dirent *e;
    while ((e = readdir(d)) != NULL) {
        if (!strcmp(e->d_name, ".") || !strcmp(e->d_name, "..")) continue;
        char relchild[4096];
        if (rel[0]) snprintf(relchild, sizeof relchild, "%s/%s", rel, e->d_name);
        else snprintf(relchild, sizeof relchild, "%s", e->d_name);
        char full[4096];
        snprintf(full, sizeof full, "%s/%s", dirpath, e->d_name);
        struct stat st;
        if (lstat(full, &st) != 0) continue;
        if (S_ISDIR(st.st_mode)) {
            char zname[4100];
            snprintf(zname, sizeof zname, "%s/", relchild);
            uint32_t off = (uint32_t)ftello(out);
            write_local(out, zname, 0, 0, 0, 0);
            add_ent(zname, 0, 0, 0, off, 0, 1);
            walk(out, base, relchild, in, cmp);
        } else if (S_ISREG(st.st_mode)) {
            write_file(out, full, relchild, in, cmp);
        }
        /* 符号链接跳过：导出包里用不到 */
    }
    closedir(d);
}

int main(int argc, char **argv) {
    const char *outpath = NULL;
    for (int i = 1; i < argc; i++) {
        if (argv[i][0] == '-') continue; /* -r -q -1 -9 -X -y 等一律忽略 */
        if (!outpath) outpath = argv[i];
    }
    if (!outpath) {
        fprintf(stderr, "用法: zip -r -q OUT.zip .\n");
        return 1;
    }
    FILE *out = fopen(outpath, "wb");
    if (!out) { perror("zip: 无法创建输出"); return 2; }

    uint8_t *in = malloc(IO_BUF), *cmp = malloc(IO_BUF);
    if (!in || !cmp) { fclose(out); return 2; }
    walk(out, ".", "", in, cmp);
    free(in); free(cmp);

    uint32_t cd_off = (uint32_t)ftello(out), cd_size = 0;
    for (size_t i = 0; i < nent; i++) {
        Ent *e = &ents[i];
        size_t nl = strlen(e->name);
        uint8_t ch[46] = {0};
        ch[0]=0x50; ch[1]=0x4b; ch[2]=0x01; ch[3]=0x02;
        ch[4]=20; ch[6]=20;              /* version made by / needed @4/@6 */
        /* flags@8 = 0 */
        ch[10]=(uint8_t)e->method;       /* method @10 */
        ch[12]=(uint8_t)DOS_TIME; ch[13]=(uint8_t)(DOS_TIME>>8);  /* time @12 */
        ch[14]=(uint8_t)DOS_DATE; ch[15]=(uint8_t)(DOS_DATE>>8);  /* date @14 */
        memcpy(ch+16, &e->crc, 4);       /* crc @16 */
        memcpy(ch+20, &e->csize, 4);     /* csize @20 */
        memcpy(ch+24, &e->usize, 4);     /* usize @24 */
        uint32_t nl32=(uint32_t)nl;
        memcpy(ch+28, &nl32, 4);         /* namelen @28 */
        uint16_t ext=(uint16_t)(e->isdir ? 0x10 : 0);
        memcpy(ch+38, &ext, 2);          /* external attr @38 */
        memcpy(ch+42, &e->off, 4);       /* local offset @42 */
        wr(out, ch, sizeof ch);
        wr(out, e->name, nl);
        cd_size += 46 + (uint32_t)nl;
        free(e->name);
    }
    free(ents);

    uint8_t eocd[22] = {0};
    eocd[0]=0x50; eocd[1]=0x4b; eocd[2]=0x05; eocd[3]=0x06;
    uint16_t ne=(uint16_t)nent;
    memcpy(eocd+8, &ne, 2);
    memcpy(eocd+10, &ne, 2);
    memcpy(eocd+12, &cd_size, 4);
    memcpy(eocd+16, &cd_off, 4);
    wr(out, eocd, sizeof eocd);

    if (fclose(out) != 0) { perror("zip: 关闭输出"); return 2; }
    return 0;
}
