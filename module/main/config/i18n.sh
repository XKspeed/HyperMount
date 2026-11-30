#!/system/bin/sh
# ========================================
# 模块文案表
#
# 文案放在 language/zh-cn.json / en-us.json，键值都是扁平的
# "key": "value"，不嵌套、不数组 —— 这里和 C 端（src/i18n.h）
# 各有一份极简读取器，形状越简单越不容易读歪。
#
# 为什么不用 sed 一条一条查：action.sh 的循环里每输出一行就 fork
# 一个 sed，光文案读取就比业务本身还贵。这里在启动时用 awk 一次性
# 把整张表导成 I18N_<key> 变量，之后 t 只做变量取值，零 fork。
#
# 语言判定与 C 端一致：安装时按系统语言只保留一份，运行期直接读存在的
# 那份文件，不再看 config、也不再看 App 传过来的语言。
#
# 用法：. config/i18n.sh 之后 t <key> 取文案（不换行）。
# ========================================

# 模块根目录：运行期是 MODDIR，安装期是 MODPATH
_i18n_root() {
    if [ -n "${I18N_ROOT:-}" ]; then
        printf '%s' "${I18N_ROOT}"
    elif [ -n "${MODDIR:-}" ]; then
        printf '%s' "${MODDIR}"
    elif [ -n "${MODPATH:-}" ]; then
        printf '%s' "${MODPATH}"
    else
        printf '%s' "."
    fi
}

# 把 JSON 拍成 shell 赋值语句：pfx + key = "value"
_i18n_dump() {
    awk -v pfx="$2" '
        /^[ \t]*"[a-zA-Z0-9_]+"[ \t]*:/ {
            k = $0
            sub(/^[ \t]*"/, "", k)
            sub(/".*$/, "", k)

            v = $0
            sub(/^[^:]*:[ \t]*"/, "", v)
            sub(/",?[ \t\r]*$/, "", v)

            # 只用双引号包住值，所以把这几个字符转义掉；
            # 反斜杠保持原样（\n 要留给 printf 去解释）
            gsub(/"/, "\\\"", v)
            gsub(/\$/, "\\$", v)
            gsub(/`/, "\\`", v)

            printf "%s%s=\"%s\"\n", pfx, k, v
        }
    ' "$1"
}

_i18n_load() {
    [ -n "${_I18N_DONE:-}" ] && return 0
    _I18N_DONE=1

    _il_root=$(_i18n_root)
    _il_dir="${_il_root}/language"
    [ -d "${_il_dir}" ] || return 0

    # 中文表在就先装成兜底（英文表漏 key 时回中文）。
    [ -f "${_il_dir}/zh-cn.json" ] && eval "$(_i18n_dump "${_il_dir}/zh-cn.json" I18N_ZH_)"

    if [ -f "${_il_dir}/en-us.json" ]; then
        if [ -f "${_il_dir}/zh-cn.json" ]; then
            # 两份都还在：只可能是安装期（还没裁剪），按系统语言选一次
            _il_loc=$(getprop persist.sys.locale 2>/dev/null)
            [ -z "${_il_loc}" ] && _il_loc=$(getprop ro.product.locale 2>/dev/null)
            case "${_il_loc}" in
                zh*|"") : ;;   # 中文：当前槽留空，t 回落到中文表
                *) eval "$(_i18n_dump "${_il_dir}/en-us.json" I18N_)" ;;
            esac
        else
            # 裁剪后只剩英文：直接读它，不再判断语言
            eval "$(_i18n_dump "${_il_dir}/en-us.json" I18N_)"
        fi
    fi
}

# t <key>：取文案，不换行。缺 key 回中文，再缺回 key 本身
t() {
    [ -n "${_I18N_DONE:-}" ] || _i18n_load
    eval "_it=\"\${I18N_$1:-}\""
    if [ -z "${_it:-}" ]; then
        eval "_it=\"\${I18N_ZH_$1:-}\""
    fi
    # %b：把表里的 \n 解释成真换行。表里只用到这一种转义
    printf '%b' "${_it:-$1}"
    unset _it 2>/dev/null
}

# tl <key>：取一行文案并换行。等价于绝大多数 echo 场景，且不起子进程
tl() {
    t "$1"
    printf '\n'
}

_i18n_load
