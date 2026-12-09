/*
 * hm_keysel —— 音量键读键内核（keysel.c 的算法，编进单 ELF hm）
 *
 * 相比旧的 sysfs 位图 / getevent -pl 设备发现：
 *   - 用内核 EVIOCGBIT 直接问每个 /dev/input/eventN 支持哪些 key bit，
 *     不读配置里存的旧设备路径（重启后 eventN 漂移也能读对），
 *     也不靠 sysfs 文本位图的字符解析。
 *   - select 多路同时监听所有支持音量键的设备，谁先按下(value==1)返回谁；
 *     忽略抬起(value==0)和长按重复(value==2)。
 *   - 一个设备都打不开时退回 getevent -l 读管道文本。
 *
 * 返回：1=命中（hitCode / hitDev 写出）  0=超时或没设备  -1=取消（cancelFile 出现）
 */
#ifndef HM_KEYSEL_H
#define HM_KEYSEL_H

#include <stddef.h>

/*
 * 等一次音量键。
 *   wantUp / wantDown : 1=接受音量+ / 音量-；两个都传 1 = 谁先按返回谁（keysel 语义）
 *   sec               : 超时秒数
 *   cancelFile        : 可选，文件出现则立刻取消返回 -1（App 取消探测用）；NULL=不启用
 *   hitCode           : 命中键的 keycode（KEY_VOLUMEUP / KEY_VOLUMEDOWN）
 *   hitDev            : 命中设备节点（如 /dev/input/event4），可 NULL
 *   devCap            : hitDev 容量
 */
int hm_key_wait(int wantUp, int wantDown, int sec,
                const char *cancelFile, int *hitCode, char *hitDev, size_t devCap);

/*
 * 实时扫描所有支持音量上/下任一键的 /dev/input/eventN，空格分隔写入 out。
 * 供需要自己异步监听（getevent 管道）的调用方拿设备列表用——
 * 替代旧的「信配置里存的 VOL_*_DEV / sysfs 文本位图」设备发现。
 * 返回找到的设备数。
 */
int hm_key_scan_devs(char *out, size_t cap);

#endif
