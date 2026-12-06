#!/system/bin/sh
# 模块管理器的「操作」按钮（KernelSU / Magisk）只认模块根的 action.sh。
# Magisk 规定这个文件必须能被 sh 执行，所以它只能是个入口；
# 业务逻辑全在 bin/hm（单 C 二进制），这里只做一次 exec，不留第二个进程。

case "$0" in
    */*) MODDIR="${0%/*}" ;;
    *)   MODDIR="." ;;
esac
MODDIR=$(cd "$MODDIR" && pwd)

exec "$MODDIR/bin/hm" actiond --dir "$MODDIR" "$@"
