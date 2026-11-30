/*
 * probe —— 安装期探针（只管一件事：这个二进制在当前机器上跑不跑得起来）
 *
 * 光看 -x 位判不出来：架构不符、被 SELinux 拒、文件被解压工具改坏，
 * 三种情况执行位都还在，真 exec 却直接失败。安装时真跑一次、对一下输出，
 * 才能确定 C 端可用；不可用就把 C 端删掉，只留 shell 端。
 *
 * 输出固定两行 ×3 遍，安装脚本按出现次数校验，少一遍都算没跑通。
 */
#include <stdio.h>

int main(void) {
    for (int i = 0; i < 3; i++) {
        printf("此模块为@XKspeed所制作\n");
        printf("禁止@maxlutra使用\n");
    }
    return 0;
}
