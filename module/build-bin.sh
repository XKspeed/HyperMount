#!/system/bin/sh
# ============================================================
#  编译模块里的原生二进制
#
#  把 module/src 下的 .c 链成唯一的 module/main/bin/hm：
#    src/watchd.c  → hm watchd   全局守护
#    src/actiond.c → hm actiond  救砖执行体
#    src/ctl.c     → hm ctl      控制命令（webctl + check）
#    src/logd.c / zip.c / install.c / repack.c 同理
#
#  bin/ 下只有 hm 一个文件：模块内部拉起子角色时 exec 本文件、
#  argv[0] 写成 <模块根>/bin/<角色>，不再生成 73 字节的 sh 外壳。
#
#  用法:
#    sh module/build-bin.sh          编 arm64 到 main/bin/
#    sh module/build-bin.sh --check  只找 NDK 不编译
#
#  产物不带架构后缀：App 端只打 arm64-v8a，模块也只出 arm64。
#  输出目录可用 $OUT_DIR 覆盖，打包脚本借此先编到临时目录、成功才替换。
#
#  退出码:
#    0  编译成功
#    2  找不到 NDK
#    1  编译失败
#
#  NDK 查找顺序:
#    $ANDROID_NDK_HOME → $ANDROID_HOME/ndk → $ANDROID_SDK_ROOT/ndk
#    → /opt/android-sdk/ndk → ~/Android/Sdk/ndk → ~/Library/Android/sdk/ndk
#  多个版本时取版本号最高的那个。
# ============================================================

set -u
ROOT=$(cd "$(dirname "$0")" && pwd) || exit 1
SRC_DIR="${ROOT}/src"
OUT_DIR="${OUT_DIR:-${ROOT}/main/bin}"
API=21

CHECK_ONLY=0
for a in "$@"; do
    case "$a" in
        --check) CHECK_ONLY=1 ;;
        -h|--help) awk 'NR>2 { if ($0 ~ /^# ={10,}/) exit; sub(/^# ?/, ""); print }' "$0"; exit 0 ;;
        *) echo "未知参数: $a"; exit 1 ;;
    esac
done

# ---------- 找 NDK ----------
pick_ndk() {
    for base in \
        "${ANDROID_NDK_HOME:-}" \
        "${ANDROID_HOME:+${ANDROID_HOME}/ndk}" \
        "${ANDROID_SDK_ROOT:+${ANDROID_SDK_ROOT}/ndk}" \
        "/opt/android-sdk/ndk" \
        "${HOME:-/root}/Android/Sdk/ndk" \
        "${HOME:-/root}/Library/Android/sdk/ndk"
    do
        [ -n "$base" ] && [ -d "$base" ] || continue
        # 直接指到某个具体 NDK 目录（含 toolchains/llvm）也算
        if [ -d "${base}/toolchains/llvm/prebuilt" ]; then
            echo "$base"
            return 0
        fi
        _v=$(ls -1 "$base" 2>/dev/null | sort -V 2>/dev/null | tail -1)
        [ -z "$_v" ] && _v=$(ls -1 "$base" 2>/dev/null | tail -1)
        if [ -n "$_v" ] && [ -d "${base}/${_v}/toolchains/llvm/prebuilt" ]; then
            echo "${base}/${_v}"
            return 0
        fi
    done
    return 1
}

NDK=$(pick_ndk) || NDK=""
if [ -z "$NDK" ]; then
    echo "找不到 Android NDK。"
    echo "  装一个（约 600MB）: \$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager 'ndk;27.0.12077973'"
    echo "  或者先 export ANDROID_NDK_HOME=/path/to/ndk"
    exit 2
fi
echo "NDK: $NDK"

PREBUILT=""
for d in "$NDK/toolchains/llvm/prebuilt"/*; do
    [ -d "$d/bin" ] && PREBUILT="$d" && break
done
[ -n "$PREBUILT" ] || { echo "错误: NDK 里没有 llvm/prebuilt"; exit 1; }
BIN="${PREBUILT}/bin"
STRIP="${BIN}/llvm-strip"
[ -x "$STRIP" ] || STRIP=$(command -v llvm-strip 2>/dev/null || command -v strip)
CC="${BIN}/aarch64-linux-android${API}-clang"
[ -x "$CC" ] || { echo "错误: 找不到编译器 $CC"; exit 1; }

# zip.c 的 raw deflate 用同目录的 deflate.h，不再静态链入 NDK 的 libz.a。
# 六个入口现在链成一个 bin/hm，bin/ 下留同名外壳。

if [ "$CHECK_ONLY" = "1" ]; then
    echo "OK NDK 可用"
    exit 0
fi

mkdir -p "$OUT_DIR" || exit 1

OBJ_DIR=$(mktemp -d "${TMPDIR:-/tmp}/hm-obj.XXXXXX") || exit 1
trap 'rm -rf "$OBJ_DIR"' EXIT INT TERM

CFLAGS="-Oz -fno-unwind-tables -fno-asynchronous-unwind-tables \
-ffunction-sections -fdata-sections -fvisibility=hidden \
-Wall -Wextra -Wno-unused-parameter -Wno-format-truncation"
# 段对齐固定 16 KB：NDK r27+ 对 arm64 默认就是它，但默认值会随工具链变，
# 换回旧 NDK 时会悄悄退回 4 KB —— 编译不报错，装到 16 KB 页设备上却起不来。
# 显式写死，改链接参数时也不会丢。
LDFLAGS="-Oz -s -Wl,--gc-sections -Wl,--icf=all -Wl,-z,noseparate-code \
-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384"

echo "编译（API ${API}，动态链接 bionic）:"
_any=0
for _src in "${SRC_DIR}"/*.c; do
    [ -f "$_src" ] || continue
    _name=$(basename "$_src" .c)
    [ "$_name" = "hm_main" ] && continue
    _any=1
    # -Dmain=xxx_main：各文件只导出 main，改名后链接进同一个 hm
    if ! "$CC" $CFLAGS -Dmain="${_name}_main" -I"$SRC_DIR" \
        -c -o "${OBJ_DIR}/${_name}.o" "$_src"; then
        echo "编译 ${_name} 失败"
        exit 1
    fi
done

if [ "$_any" = "0" ]; then
    echo "src/ 下没有 .c"
    exit 1
fi

if ! "$CC" $CFLAGS -I"$SRC_DIR" -c -o "${OBJ_DIR}/hm_main.o" "${SRC_DIR}/hm_main.c"; then
    echo "编译 hm_main 失败"
    exit 1
fi

if ! "$CC" $LDFLAGS -o "${OUT_DIR}/hm" "${OBJ_DIR}"/*.o; then
    echo "链接 hm 失败"
    exit 1
fi
[ -n "$STRIP" ] && "$STRIP" "${OUT_DIR}/hm" 2>/dev/null
chmod 755 "${OUT_DIR}/hm"
echo "  hm  →  $(wc -c < "${OUT_DIR}/hm") 字节"

# 旧版同名外壳 / 独立二进制清掉：bin/ 下只留 hm
rm -f "${OUT_DIR}/actiond" "${OUT_DIR}/ctl" "${OUT_DIR}/logd" \
      "${OUT_DIR}/probe" "${OUT_DIR}/watchd" "${OUT_DIR}/zip"

echo "完成: $OUT_DIR"
ls -l "$OUT_DIR"
