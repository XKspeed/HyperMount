#!/system/bin/sh
# ============================================================
#  repack.sh —— 把「日志版」模块重打成给新用户用的「挂载界面」包
#
#  给谁用：
#    还没装挂载模块、只想让系统界面带上别人改好的 MiuiSystemUI 的人。
#    产物按用户提供的 KSU 挂载包模板生成：完整版 update-binary +
#    极简 customize.sh + module.prop，仅把当前界面 apk 塞进 system/。
#    App 的「保存为挂载模块」调这个脚本，再把产物打 zip 分享。
#
#  为什么内置安装脚本：
#    Magisk 装模块时把 customize.sh 放临时目录执行，装完就删，
#    已装模块目录里根本没有它；META-INF 同样不进模块目录。
#    所以这里把 customize.sh + META-INF 一起内置进新包，否则装不上。
#
#  用法：
#    sh repack.sh                                            打 zip 到当前目录
#    sh repack.sh <输出.zip>                                 指定输出路径（App 用这个）
#    sh repack.sh <输出.zip> <n> <v> <vc> <au> <desc> <sp>   5 字段写 module.prop；sp=1 时带 system.prop
#
#  产物只保留：system/ 界面 apk + module.prop
#              + 内置的 customize.sh + META-INF（+ system.prop，仅 sp=1）
# ============================================================

set -u
MODDIR=$(cd "$(dirname "$0")" && pwd) || exit 1
OUT="${1:-}"

# module.prop 字段：App 表单传入，缺省对齐上传的挂载包模板（author 默认 XKspeed）
P_NAME="${2:-系统模块挂载}"
P_VERSION="${3:-v1}"
P_VCODE="${4:-2}"
P_AUTHOR="${5:-XKspeed}"
P_DESC="${6:-挂载系统界面，做好黑屏救砖措施。}"
# system.prop 开关：1=带上当前模块的属性覆盖，其余=不带
P_SYSPROP="${7:-0}"

UI_SRC="${MODDIR}/system/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk"
if [ ! -s "${UI_SRC}" ]; then
    echo "ERROR 界面文件不存在或为 0 字节：${UI_SRC}"
    echo "先把你的 MiuiSystemUI.apk 覆盖到 system/system_ext/priv-app/MiuiSystemUI/ 再运行"
    exit 1
fi

if [ -z "${OUT}" ]; then
    OUT="$(pwd)/SystemUI_mount_挂载界面.zip"
fi

# STAGE 建在模块目录内：和界面 apk 同一文件系统，apk 可以直接硬链接，
# 省掉一次几十 MB 的拷贝（打包是用户点一下就同步等的操作）。跨文件系统或
# 文件系统不支持硬链接时自动回退到 cp，行为不变。
STAGE=$(mktemp -d "${MODDIR}/.repack.XXXXXX" 2>/dev/null) || STAGE=$(mktemp -d) || exit 1
trap 'rm -rf "${STAGE}"' EXIT INT TERM

# ---- 只拷要留的东西 ----
mkdir -p "${STAGE}/system/system_ext/priv-app/MiuiSystemUI" 2>/dev/null
if ! ln "${UI_SRC}" "${STAGE}/system/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk" 2>/dev/null; then
    cp -f "${UI_SRC}" "${STAGE}/system/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk" 2>/dev/null || exit 1
fi

# module.prop 按上传的挂载包模板生成；id 固定，其余取表单值（缺省即模板默认）
cat > "${STAGE}/module.prop" <<PROP_EOF
id=systemui_mount
name=${P_NAME}
version=${P_VERSION}
versionCode=${P_VCODE}
author=${P_AUTHOR}
description=${P_DESC}
PROP_EOF

# system.prop 开关：这类用户通常不改界面，默认不带；开关打开且源文件存在时才带上
if [ "${P_SYSPROP}" = "1" ] && [ -f "${MODDIR}/system.prop" ]; then
    cp -f "${MODDIR}/system.prop" "${STAGE}/system.prop" 2>/dev/null
    chmod 644 "${STAGE}/system.prop" 2>/dev/null
fi

# ---- 内置安装脚本：照搬用户提供的 KSU 挂载包模板 ----
# customize.sh 只有 4 个变量 + print_modname（无防黑屏、无守护、无日志）
cat > "${STAGE}/customize.sh" <<'CUSTOMIZE_EOF'
SKIPMOUNT=false
PROPFILE=true
POSTFSDATA=false
LATESTARTSERVICE=true

print_modname() {
ui_print "
**************************************************************
- 模块: $MODNAME
- 模块ID: $MODID
- 作者: $MODAUTHOR
- 介绍: $MODdescription
**************************************************************
 "
}
CUSTOMIZE_EOF

# update-binary 完整版：与上传包逐字一致，唯一改动是 unzip 时补上 system.prop，
# 让模板里 $PROPFILE && cp .../system.prop 这段在开关打开、包里带 prop 时生效。
mkdir -p "${STAGE}/META-INF/com/google/android" 2>/dev/null
printf '#MAGISK\n' > "${STAGE}/META-INF/com/google/android/updater-script"
cat > "${STAGE}/META-INF/com/google/android/update-binary" <<'UB_EOF'
#!/sbin/sh

umask 022

# Global vars
TMPDIR=/dev/tmp
var_Android="`grep_prop ro.build.version.release`"
if [ $var_Android = 11 ];then
  PERSISTDIR=/dev/*/.magisk/mirror/persist
else
  PERSISTDIR=/sbin/.magisk/mirror/persist
fi

rm -rf $TMPDIR 2>/dev/null
mkdir -p $TMPDIR

# echo before loading util_functions
ui_print() { echo "$1"; }

require_new_magisk() {
  ui_print "*******************************"
  ui_print " 请安装面具版本 v19.0+! "
  ui_print "*******************************"
  exit 1
}

OUTFD=$2
ZIPFILE=$3

mount /data 2>/dev/null

# Load utility functions
[ -f /data/adb/magisk/util_functions.sh ] || require_new_magisk
. /data/adb/magisk/util_functions.sh
[ $MAGISK_VER_CODE -gt 18100 ] || require_new_magisk

# Preperation for flashable zips
setup_flashable

# Mount partitions
mount_partitions

# Detect version and architecture
api_level_arch_detect

# Setup busybox and binaries
$BOOTMODE && boot_actions || recovery_actions

##############
# 准备
##############

# Extract prop file
unzip -o "$ZIPFILE" module.prop -d $TMPDIR >&2
[ ! -f $TMPDIR/module.prop ] && abort "! 无法解压zip包!"

$BOOTMODE && MODDIRNAME=modules_update || MODDIRNAME=modules
MODULEROOT=$NVBASE/$MODDIRNAME
MODID=`grep_prop id $TMPDIR/module.prop`
MODPATH=$MODULEROOT/$MODID
MODNAME=`grep_prop name $TMPDIR/module.prop`
MODversion=`grep_prop version $TMPDIR/module.prop`
MODAUTHOR=`grep_prop author $TMPDIR/module.prop`
MODdescription=`grep_prop description $TMPDIR/module.prop`
Device="`getprop ro.fota.oem`"
device="`getprop ro.product.device`"
MIUI="`getprop ro.miui.ui.version.name`"
Version="`getprop ro.build.version.incremental`"
Android="`getprop ro.build.version.release`"
Sdk="`getprop ro.build.version.sdk`"

# Create mod paths
rm -rf $MODPATH 2>/dev/null
mkdir -p $MODPATH

##########
# Install
##########
  unzip -oj "$ZIPFILE" module.prop customize.sh uninstall.sh system.prop 'common/*' -d $TMPDIR >&2
  unzip -o "$ZIPFILE" 'system/*' -d $MODPATH >&2
  ui_print " "
  # Load install script
  . $TMPDIR/customize.sh

  # Callbacks
  print_modname
  on_install
  
  # Custom uninstaller
  [ -f $TMPDIR/uninstall.sh ] && cp -af $TMPDIR/uninstall.sh $MODPATH/uninstall.sh
  
  # Skip mount
  $SKIPMOUNT && touch $MODPATH/skip_mount

  # prop file
  $PROPFILE && cp -af $TMPDIR/system.prop $MODPATH/system.prop

  # Module info
  cp -af $TMPDIR/module.prop $MODPATH/module.prop

  # post-fs-data scripts
  $POSTFSDATA && cp -af $TMPDIR/post-fs-data.sh $MODPATH/post-fs-data.sh

  # service scripts
  $LATESTARTSERVICE && cp -af $TMPDIR/service.sh $MODPATH/service.sh

  ui_print " "
  ui_print "- 设置模块权限"
  set_permissions

# Handle replace folders
for TARGET in $REPLACE; do
  ui_print "- 替换目标文件: $TARGET"
  mktouch $MODPATH$TARGET/.replace
done

if $BOOTMODE; then
  # Update info for Magisk Manager
  mktouch $NVBASE/modules/$MODID/update
  cp -af $MODPATH/module.prop $NVBASE/modules/$MODID/module.prop
fi

# Copy over custom sepolicy rules
if [ -f $MODPATH/sepolicy.rule -a -e $PERSISTDIR ]; then
  ui_print "- 正在安装自定义sepolicy修补程序"
  PERSISTMOD=$PERSISTDIR/magisk/$MODID
  mkdir -p $PERSISTMOD
  cp -af $MODPATH/sepolicy.rule $PERSISTMOD/sepolicy.rule
fi

# Remove stuffs that don't belong to modules
rm -rf \
$MODPATH/system/placeholder $MODPATH/customize.sh \
$MODPATH/README.md $MODPATH/.git* 2>/dev/null

##############
# Finalizing
##############

cd /
$BOOTMODE || recovery_cleanup
rm -rf $TMPDIR

ui_print "- 完成"
exit 0
UB_EOF
chmod 755 "${STAGE}/META-INF/com/google/android/update-binary" 2>/dev/null

# ---- 打 zip（只用模块自带的 bin/zip）----
# 安卓系统没有 zip 命令（toybox / Magisk busybox 都不带 zip applet），
# 所以模块内置一个静态 zip，走 MODDIR 下的 bin/zip，不依赖环境。
ZIP_BIN="${MODDIR}/bin/zip"
if [ ! -x "${ZIP_BIN}" ]; then
    echo "ERROR 找不到内置 zip：${ZIP_BIN}"
    exit 1
fi
mkdir -p "$(dirname "${OUT}")" 2>/dev/null
rm -f "${OUT}"
(cd "${STAGE}" && "${ZIP_BIN}" -r -q "${OUT}" .) || {
    echo "ERROR 打 zip 失败"
    exit 1
}
[ -s "${OUT}" ] || { echo "ERROR 打出的 zip 是空的"; exit 1; }

echo "OK ${OUT}"
exit 0
