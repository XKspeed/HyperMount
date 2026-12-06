#!/system/bin/sh
# ============================================================
#  service.sh —— 开机入口，转交壳
#
#  Magisk 用 sh 执行这个文件，所以它必须存在；
#  真正的逻辑在 bin/hm（ctl boot-start）：
#    起开机日志、按需拉起全局救砖的等待器，然后立刻返回
#    （Magisk 会等 service.sh 结束，所以不能在壳里 sleep）
#
#  没有 shell 兜底：hm 起不来就是模块没装对，宁可让管理器看到失败，
#  也不在设备上留第二套实现。
# ============================================================

case "$0" in
    */*) MODDIR="${0%/*}" ;;
    *)   MODDIR="." ;;
esac

exec "$MODDIR/bin/hm" ctl --dir "$MODDIR" boot-start
