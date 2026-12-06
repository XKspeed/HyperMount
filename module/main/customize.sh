# ============================================================
#  customize.sh —— Magisk / KernelSU 安装入口
#
#  Magisk 规定这个文件必须能被 sh 执行，并且要从这里读下面四个变量，
#  所以它不能换成 ELF。业务逻辑一行都不在这里：
#  安装校验、配置合并、语言裁剪、热同步全在 bin/hm install（单 C 二进制）。
#
#  这里只做两件事：
#    1. 把 hm 的输出逐行交给 ui_print（管理器进度页才看得到）
#    2. 失败时把最后一行（已经是本地化的中止原因）交给 abort
# ============================================================

SKIPMOUNT=false
PROPFILE=true
POSTFSDATA=false
LATESTARTSERVICE=true

MODPATH="${MODPATH:-${0%/*}}"
HM="${MODPATH}/bin/hm"
OUT="${TMPDIR:-/tmp}/hm-install.out"

chmod 755 "$HM" 2>/dev/null

mkdir -p "$(dirname "$OUT")" 2>/dev/null
rm -f "$OUT"
"$HM" install --dir "$MODPATH" > "$OUT" 2>&1
rc=$?

while IFS= read -r line; do
    ui_print "$line"
done < "$OUT"

if [ "$rc" -ne 0 ]; then
    last=$(tail -n 1 "$OUT" 2>/dev/null)
    rm -f "$OUT"
    abort "${last:-安装失败：bin/hm 无法执行}"
fi

rm -f "$OUT"
