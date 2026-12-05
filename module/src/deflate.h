/*
 * deflate.h —— 精简 raw deflate（fixed Huffman + LZ77 + stored 回退）
 *
 * 只给 zip.c 用。替代静态链入的 libz.a：
 * zlib 的 deflate 目标文件含 stored/fast/slow 三种策略与动态树构建，
 * 三十多 KB 的代码里真正用到的只有 fixed Huffman 那一支。
 * 这里只实现 fixed Huffman 的流式压缩，产出标准 deflate 流，
 * 压缩率与 zlib level 1 基本一致（同一档策略），代码量不到两成。
 *
 * 按 16KB 分块，每块先按 fixed Huffman 编码到内存，若结果不比原文小
 * 就整块退回 stored——apk/zip 这类已压缩数据不会因为重新压缩而膨胀。
 *
 * 限制：单流最大 4GB（zip 本身 csize/usize 是 32 位，同样上限）。
 * 不产生动态 Huffman 块。
 *
 * 用法：
 *     df_t d;
 *     df_init(&d, out, obuf, sizeof obuf);
 *     df_write(&d, buf, n);        // 可多次
 *     df_finish(&d);
 *     uint32_t csize = df_out(&d);
 *
 * 全部 static，随 zip.c 编进同一个目标文件。
 */
#ifndef HM_DEFLATE_H
#define HM_DEFLATE_H

#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define DF_WSIZE  32768u          /* 最大回溯距离 */
#define DF_WBUF   65536u          /* 环形窗口，2 的幂 */
#define DF_WMASK  (DF_WBUF - 1u)
#define DF_HBITS  15
#define DF_HSIZE  (1u << DF_HBITS)
#define DF_HMASK  (DF_HSIZE - 1u)
#define DF_MAXLEN 258
#define DF_MINLEN 3
/* 窗口 64K 要同时装下：回溯 32K + 本块 16K + 前瞻 258，共 49410，够 */
#define DF_BLOCK  16384u

typedef struct {
    FILE *f;
    uint8_t *obuf;            /* 写文件的输出缓冲 */
    size_t ocap, olen;
    uint32_t comp;            /* 已写出的压缩字节 */
    uint8_t *win;             /* DF_WBUF，malloc */
    uint32_t in_total;        /* 已写入窗口的总字节 */
    uint32_t wnext;           /* 下一个待编码的绝对位置 */
    int32_t *head;            /* DF_HSIZE，存位置+1 */
    int32_t *prev;            /* DF_WSIZE，存位置+1 */
    uint32_t bitbuf;
    int bitcnt;
    int started;
} df_t;

/* ---------------- 固定 Huffman 码表（预先反转成 LSB-first） ---------------- */

static uint16_t df_lit_code[288];
static uint8_t df_lit_len[288];
static uint16_t df_dist_code[30];
static uint32_t df_crc_tab[256];
static int df_tab_ready;

static uint32_t df_rev(uint32_t v, int n) {
    uint32_t r = 0;
    while (n-- > 0) { r = (r << 1) | (v & 1); v >>= 1; }
    return r;
}

static void df_tables(void) {
    if (df_tab_ready) return;
    for (int i = 0; i < 288; i++) {
        uint32_t code;
        int len;
        if (i < 144)      { code = 0x30 + (uint32_t)i;        len = 8; }
        else if (i < 256) { code = 0x190 + (uint32_t)(i-144); len = 9; }
        else if (i < 280) { code = (uint32_t)(i - 256);       len = 7; }
        else              { code = 0xC0 + (uint32_t)(i-280);  len = 8; }
        df_lit_code[i] = (uint16_t)df_rev(code, len);
        df_lit_len[i] = (uint8_t)len;
    }
    for (int i = 0; i < 30; i++)
        df_dist_code[i] = (uint16_t)df_rev((uint32_t)i, 5);
    for (uint32_t i = 0; i < 256; i++) {
        uint32_t c = i;
        for (int k = 0; k < 8; k++)
            c = (c & 1) ? (0xEDB88320u ^ (c >> 1)) : (c >> 1);
        df_crc_tab[i] = c;
    }
    df_tab_ready = 1;
}

/* zlib 语义：初值 0，内部取反前后各一次，可连续链式调用 */
static uint32_t df_crc32(uint32_t crc, const void *p, size_t n) {
    df_tables();
    const uint8_t *b = (const uint8_t *)p;
    crc = ~crc;
    while (n--) crc = df_crc_tab[(crc ^ *b++) & 0xFF] ^ (crc >> 8);
    return ~crc;
}

/* ---------------- 输出 ---------------- */

static void df_flush_buf(df_t *d) {
    if (d->olen) {
        fwrite(d->obuf, 1, d->olen, d->f);
        d->comp += (uint32_t)d->olen;
        d->olen = 0;
    }
}

static void df_put(df_t *d, const uint8_t *p, size_t n) {
    while (n > 0) {
        size_t room = d->ocap - d->olen;
        size_t take = n < room ? n : room;
        memcpy(d->obuf + d->olen, p, take);
        d->olen += take;
        p += take;
        n -= take;
        if (d->olen == d->ocap) df_flush_buf(d);
    }
}

/* 块编码缓冲 */
static void df_byte_out(df_t *d, uint8_t b) {
    if (d->olen == d->ocap) df_flush_buf(d);
    d->obuf[d->olen++] = b;
}

static void df_bits(df_t *d, uint32_t v, int n) {
    d->bitbuf |= (v & ((1u << n) - 1u)) << d->bitcnt;
    d->bitcnt += n;
    while (d->bitcnt >= 8) {
        df_byte_out(d, (uint8_t)(d->bitbuf & 0xFF));
        d->bitbuf >>= 8;
        d->bitcnt -= 8;
    }
}

static void df_sym(df_t *d, uint32_t sym) {
    df_bits(d, df_lit_code[sym], df_lit_len[sym]);
}

/* ---------------- LZ77 ---------------- */

static const uint16_t df_len_base[29] = {
    3,4,5,6,7,8,9,10,11,13,15,17,19,23,27,31,35,43,51,59,67,83,99,115,131,163,195,227,258
};
static const uint8_t df_len_extra[29] = {
    0,0,0,0,0,0,0,0,1,1,1,1,2,2,2,2,3,3,3,3,4,4,4,4,5,5,5,5,0
};
static const uint16_t df_dst_base[30] = {
    1,2,3,4,5,7,9,13,17,25,33,49,65,97,129,193,257,385,513,769,
    1025,1537,2049,3073,4097,6145,8193,12289,16385,24577
};
static const uint8_t df_dst_extra[30] = {
    0,0,0,0,1,1,2,2,3,3,4,4,5,5,6,6,7,7,8,8,9,9,10,10,11,11,12,12,13,13
};

static uint32_t df_hash(const uint8_t *w, uint32_t i) {
    uint32_t a = w[i & DF_WMASK];
    uint32_t b = w[(i + 1) & DF_WMASK];
    uint32_t c = w[(i + 2) & DF_WMASK];
    return ((a << 10) ^ (b << 5) ^ c) & DF_HMASK;
}

static void df_insert(df_t *d, uint32_t i) {
    uint32_t h = df_hash(d->win, i);
    d->prev[i & (DF_WSIZE - 1u)] = d->head[h];
    d->head[h] = (int32_t)(i + 1);       /* 存 +1，0 表示空 */
}

/* 环形窗口里比较 a、b 起点的匹配长度，最多 maxlen */
static int df_match_len(const uint8_t *w, uint32_t a, uint32_t b, int maxlen) {
    int n = 0;
    uint32_t ia = a & DF_WMASK, ib = b & DF_WMASK;
    while (n < maxlen) {
        uint32_t ca = DF_WBUF - ia, cb = DF_WBUF - ib;
        uint32_t chunk = (uint32_t)(maxlen - n);
        if (chunk > ca) chunk = ca;
        if (chunk > cb) chunk = cb;
        uint32_t k = 0;
        while (k < chunk && w[ia + k] == w[ib + k]) k++;
        n += (int)k;
        if (k < chunk) break;
        ia = (ia + chunk) & DF_WMASK;
        ib = (ib + chunk) & DF_WMASK;
    }
    return n;
}

static void df_find(df_t *d, uint32_t i, uint32_t maxlen, int *best_len, uint32_t *best_dist) {
    int best = DF_MINLEN - 1;
    uint32_t blen = 0;
    uint32_t h = df_hash(d->win, i);
    int32_t q = d->head[h] - 1;
    int chain = 24;
    while (q >= 0 && chain-- > 0) {
        uint32_t uq = (uint32_t)q;
        if (i - uq > DF_WSIZE) break;
        if (d->win[i & DF_WMASK] == d->win[uq & DF_WMASK]) {
            int l = df_match_len(d->win, i, uq, (int)maxlen);
            if (l > best) {
                best = l;
                blen = i - uq;
                if (l >= (int)maxlen) break;
            }
        }
        q = d->prev[uq & (DF_WSIZE - 1u)] - 1;
    }
    *best_len = (best >= DF_MINLEN) ? best : 0;
    *best_dist = blen;
}

static void df_send_match(df_t *d, int len, uint32_t dist) {
    int li = 28;
    while (li > 0 && df_len_base[li] > (uint16_t)len) li--;
    df_sym(d, (uint32_t)(257 + li));
    if (df_len_extra[li]) df_bits(d, (uint32_t)(len - df_len_base[li]), df_len_extra[li]);

    int di = 29;
    while (di > 0 && df_dst_base[di] > dist) di--;
    df_bits(d, df_dist_code[di], 5);
    if (df_dst_extra[di]) df_bits(d, dist - df_dst_base[di], df_dst_extra[di]);
}

/* ---------------- 块 ---------------- */

/* 把 [wnext, end) 编成一块写出去；final 表示这是整个流的最后一块 */
static void df_enc_block(df_t *d, uint32_t end, int final) {
    uint32_t start = d->wnext;
    uint32_t inlen = end - start;

    /* 块内不能触发 flush，否则压不动时没法回退到块起点 */
    if (d->ocap - d->olen < DF_BLOCK * 2) df_flush_buf(d);
    size_t save_len = d->olen;
    uint32_t save_bits = d->bitbuf;
    int save_cnt = d->bitcnt;

    /* 先按 fixed Huffman 编码，块之间不补齐，bit 位置连续 */
    size_t start_bits = (d->comp + d->olen) * 8u + (size_t)d->bitcnt;
    df_bits(d, (1u << 1) | (final ? 1u : 0u), 3);   /* BFINAL, BTYPE=01 */
    uint32_t i = start;
    while (i < end) {
        int mlen = 0;
        uint32_t mdist = 0;
        /* 匹配上限锁在本块内：跨块的匹配会让 wnext 越过 end，
           下一块再从 end 编一遍，数据就重复了 */
        uint32_t ml = end - i;
        if (ml > DF_MAXLEN) ml = (uint32_t)DF_MAXLEN;
        if (ml >= DF_MINLEN) df_find(d, i, ml, &mlen, &mdist);
        if (mlen >= DF_MINLEN) {
            df_send_match(d, mlen, mdist);
            uint32_t stop = i + (uint32_t)mlen;
            for (uint32_t k = i + 1; k < stop; k++) {
                if (k + DF_MINLEN <= d->in_total) df_insert(d, k);
            }
            i = stop;
        } else {
            df_insert(d, i);
            df_sym(d, d->win[i & DF_WMASK]);
            i++;
        }
    }
    df_sym(d, 256);                                  /* EOB */

    size_t end_bits = (d->comp + d->olen) * 8u + (size_t)d->bitcnt;
    size_t out_bytes = (end_bits - start_bits + 7u) / 8u;
    if (out_bytes >= (size_t)inlen + 5) {
        /* 压不动（apk 这类已压缩数据）→ 丢弃编码结果，整块退回 stored */
        d->olen = save_len;
        d->bitbuf = save_bits;
        d->bitcnt = save_cnt;
        /* stored 头从字节边界开始：先把当前 bit 补齐 */
        if (d->bitcnt > 0) {
            df_byte_out(d, (uint8_t)(d->bitbuf & 0xFF));
            d->bitbuf = 0;
            d->bitcnt = 0;
        }
        uint8_t hdr[5];
        uint16_t len = (uint16_t)inlen;
        uint16_t nlen = (uint16_t)~len;
        hdr[0] = (uint8_t)(final ? 1u : 0u);         /* BFINAL, BTYPE=00 */
        memcpy(hdr + 1, &len, 2);
        memcpy(hdr + 3, &nlen, 2);
        df_put(d, hdr, 5);
        for (uint32_t k = 0; k < inlen; ) {
            uint32_t pos = start + k;
            uint32_t room = DF_WBUF - (pos & DF_WMASK);
            uint32_t take = inlen - k;
            if (take > room) take = room;
            df_put(d, d->win + (pos & DF_WMASK), take);
            k += take;
        }
    }

    d->wnext = end;
}

static void df_encode(df_t *d, uint32_t limit, int final) {
    if (limit <= d->wnext) {
        if (!final) return;
        limit = d->wnext;
    }
    for (;;) {
        uint32_t avail = limit - d->wnext;
        if (!final && avail < DF_BLOCK) break;
        uint32_t end = d->wnext + (avail > DF_BLOCK ? DF_BLOCK : avail);
        df_enc_block(d, end, final && end == limit);
        if (final && end == limit) break;
    }
}

/* ---------------- 对外 ---------------- */

static void df_init(df_t *d, FILE *f, uint8_t *obuf, size_t ocap) {
    df_tables();
    memset(d, 0, sizeof *d);
    d->f = f;
    d->obuf = obuf;
    d->ocap = ocap;
    d->win = (uint8_t *)calloc(DF_WBUF, 1);
    d->head = (int32_t *)calloc(DF_HSIZE, sizeof(int32_t));
    d->prev = (int32_t *)calloc(DF_WSIZE, sizeof(int32_t));
    if (!d->win || !d->head || !d->prev) {
        fprintf(stderr, "zip: 内存不足\n");
        exit(2);
    }
}

static void df_write(df_t *d, const void *p, size_t n) {
    const uint8_t *b = (const uint8_t *)p;
    while (n > 0) {
        /* 窗口里必须一直留着最近 DF_WSIZE 字节当匹配源，
           能写新数据的空间只有后面那一半 */
        uint32_t pending = d->in_total - d->wnext;
        size_t room = DF_WBUF - DF_WSIZE - pending;
        size_t take = n < room ? n : room;
        if (take == 0) {                 /* 理论上不会：encode 后 pending < DF_BLOCK */
            df_encode(d, d->in_total - DF_MAXLEN, 0);
            continue;
        }
        for (size_t k = 0; k < take; k++)
            d->win[(d->in_total + (uint32_t)k) & DF_WMASK] = b[k];
        d->in_total += (uint32_t)take;
        b += take;
        n -= take;
        /* 保留最后 DF_MAXLEN 字节：匹配可能要跨这次写入的边界 */
        if (d->in_total >= DF_MAXLEN)
            df_encode(d, d->in_total - DF_MAXLEN, 0);
    }
}

static void df_finish(df_t *d) {
    if (d->in_total == 0) {
        /* 空输入：仍需一个空的 final 块 */
        df_bits(d, (1u << 1) | 1u, 3);
        df_sym(d, 256);
    } else {
        df_encode(d, d->in_total, 1);
    }
    /* 最后补齐到字节边界 */
    if (d->bitcnt > 0) {
        df_byte_out(d, (uint8_t)(d->bitbuf & 0xFF));
        d->bitbuf = 0;
        d->bitcnt = 0;
    }
    df_flush_buf(d);
    fflush(d->f);
}

static uint32_t df_out(const df_t *d) { return d->comp; }

static void df_free(df_t *d) {
    free(d->win);
    free(d->head);
    free(d->prev);
    d->win = NULL;
    d->head = NULL;
    d->prev = NULL;
}

#endif /* HM_DEFLATE_H */
