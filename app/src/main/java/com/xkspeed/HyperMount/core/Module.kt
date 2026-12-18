package com.xkspeed.HyperMount.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.xkspeed.HyperMount.i18n.t

/** 日志 + 救砖模式的崩溃上限 比系统默认的 12 宽 给音量键留出反应时间 */
const val CRASH_LIMIT_MANUAL = 30

/** 屏蔽系统救援时写入的崩溃上限：累计崩溃次数永远够不着 系统不会自己收走界面 */
const val RESCUE_BLOCK_LIMIT = 999999

/**
 * 全局常驻救砖的当前状态（对应 webctl.sh watch status）
 *
 * [since] 是守护启动时的秒级时间戳，[limit] 是这一轮的时长（0 表示无限制）。
 * 剩余时间由界面自己用 since + limit - now 算 脚本不维护倒计时 ——
 * 这样 App 杀掉重开也能接上，不用脚本再写一份到期时间。
 */
data class WatchStatus(
    /** 模块里有没有 watch 这条命令：老模块只会回「未知操作」 界面要能说清 */
    val supported: Boolean = false,
    val running: Boolean = false,
    val since: Long = 0L,
    val limit: Long = 0L,
    val count: Int = 0,
) {
    /** 剩余秒数；无限制返回 -1，已经到点返回 0 */
    fun remaining(nowSec: Long = System.currentTimeMillis() / 1000): Long = when {
        !running -> 0L
        limit <= 0L -> -1L
        else -> (since + limit - nowSec).coerceAtLeast(0L)
    }
}

/**
 * 守护通知要用的轻量状态
 *
 * 守护通知要反复取值，走 [Module.readState] 那套（boot + 两次 cat）太贵；
 * 这里一条命令只取几个数：全局守护在不在跑、它从哪秒开始、设了多长、
 * 测试进程在不在跑、累计救砖几次。
 */
data class DaemonStatus(
    val watching: Boolean = false,
    val watchSince: Long = 0L,
    /** 全局守护这一轮的时长上限（秒），0 = 无限制 */
    val watchLimit: Long = 0L,
    val testing: Boolean = false,
    val testSince: Long = 0L,
    val protectCount: Int = 0,
) {
    /** 有任一守护在跑：通知留着，两个都停了就该收掉 */
    val active: Boolean get() = watching || testing

    /** 标题：全局守护点明对象，App 里点测试就短一点 */
    val title: String get() = if (watching) t("SystemUI守护中", "SystemUI guarded") else t("守护中", "Guarded")

    /** 时长从哪秒开始算：两个都在跑时以全局守护为准（它才是长时间那个） */
    val since: Long get() = when {
        watching && watchSince > 0L -> watchSince
        testing && testSince > 0L -> testSince
        else -> 0L
    }

    /** 上限只对全局守护有意义：点测试那轮不设时长 */
    val limit: Long get() = if (watching) watchLimit else 0L
}

/** 一次 boot 取回的全部状态（对应 webctl.sh boot 的 ## 分节输出 + settings.conf） */
data class ModuleState(
    // ##VERSION
    val version: String = "",
    // module.prop 的 versionCode：更新检查靠它和清单里的模块版本比大小
    val versionCode: String = "",
    // module.prop 的 author：不是 XKspeed 就不是这套脚本 调不了 sh
    val moduleAuthor: String = "",
    // ##PID
    val pid: String = "",
    // ##STATUS
    val running: String = "",
    val rescueSize: Long = 0L,
    val targetPath: String = "",
    val targetSize: Long = 0L,
    val targetOk: Boolean = false,
    val targetTime: String = "",
    // ##RESCUE
    val crashLimit: String = "",
    // ##ENV
    val androidVer: String = "",
    val androidSdk: String = "",
    val osName: String = "",
    val model: String = "",
    // ##KEYS
    val keyUp: String = "",
    val keyDown: String = "",
    // ##ENV saved_assess：conf 里真的做过校验（VOLUME_CHECK_ASSESS=1）才为 true
    // 不能拿 keyUp/keyDown 非空当已校验 —— webctl 没校验过也会按能力位扫出设备
    val volumeAssessed: Boolean = false,
    // settings.conf
    val logMode: String = "0",
    val keyTimeout: String = "30",
    val fatalThreshold: String = "3",
    // 全局常驻守护：多少秒的窗口内重启几次才算反复崩
    val watchWindow: String = "30",
    val watchCount: String = "3",
    // 开机行为：开机记录 60 秒崩溃日志 / 开机自动开始常驻守护
    val bootLog: Boolean = true,
    val bootWatch: Boolean = false,
    // 守护运行期间每次 SystemUI 重启都抓一份崩溃日志
    val restartLog: Boolean = false,
    val protectCount: String = "0",
    val logDir: String = "",
    // 日志保留天数（模块端按它清理日志目录下的 .log）
    val logRetentionDays: String = "1",
) {
    val rescueReady: Boolean get() = rescueSize > 0
    val daemonRunning: Boolean get() = running.isNotBlank()
    val rescueLimitText: String get() = if (crashLimit.isBlank()) "—" else crashLimit

    /**
     * 系统救援是否已屏蔽：直接看 AMS 当前崩溃上限是不是屏蔽时写入的那个值。
     *
     * 不再用「上限不等于系统默认 12」之类的宽泛判断——「日志 + 救砖」会把上限抬到 30，
     * 那种值不是屏蔽；只有明确写成 [RESCUE_BLOCK_LIMIT] 才算屏蔽。
     */
    val rescueOff: Boolean
        get() = crashLimit.toIntOrNull()?.let { it >= RESCUE_BLOCK_LIMIT } == true

    /** 开机自启守护的前提：运行模式到「日志 + 救砖」且选了日志目录，否则 actiond 起来就退 */
    val bootWatchReady: Boolean get() = (logMode.toIntOrNull() ?: 0) >= 2 && logDir.isNotBlank()

    /**
     * 界面的乐观更新：把待写入的一项先盖到旧状态上。
     *
     * 开关和下拉不能等 root shell 跑完再动，点了就得有反应；
     * 真实写入交给后台，1 秒后 readState 回读，对不上再按实际值把界面拉回来。
     */
    fun withConf(key: String, value: String): ModuleState = when (key) {
        "LOG_MODE" -> copy(logMode = value.ifBlank { "0" })
        "KEY_TIMEOUT" -> copy(keyTimeout = value)
        "FATAL_THRESHOLD" -> copy(fatalThreshold = value)
        "WATCH_WINDOW" -> copy(watchWindow = value)
        "WATCH_COUNT" -> copy(watchCount = value)
        "BOOT_LOG" -> copy(bootLog = value != "0")
        "BOOT_WATCH" -> copy(bootWatch = value != "0")
        "RESTART_LOG" -> copy(restartLog = value != "0")
        "LOG_DIR" -> copy(logDir = value)
        "LOG_RETENTION_DAYS" -> copy(logRetentionDays = value.ifBlank { "1" })
        "TARGET_APK_PATH" -> copy(targetPath = value)
        // 下面两个不是 settings.conf 里的键 是对应写操作的占位 用于写前先把界面改掉
        // 屏蔽状态由崩溃上限派生：写 RESCUE_OFF 等价于把上限写成屏蔽值 / 恢复值
        "RESCUE_OFF" -> copy(
            crashLimit = if (value == "1") RESCUE_BLOCK_LIMIT.toString()
            else CRASH_LIMIT_MANUAL.toString(),
        )
        "CRASH_LIMIT" -> copy(crashLimit = value)
        else -> this
    }

    /** 用一份 settings.conf 回读结果更新状态：只动它认识的键 其余保持原样 */
    fun mergeConf(conf: Map<String, String>): ModuleState =
        conf.entries.fold(this) { acc, (k, v) -> acc.withConf(k, v) }

    /** 回读校验用：取这一项在状态里的当前值 */
    fun confValue(key: String): String = when (key) {
        "LOG_MODE" -> logMode
        "KEY_TIMEOUT" -> keyTimeout
        "FATAL_THRESHOLD" -> fatalThreshold
        "WATCH_WINDOW" -> watchWindow
        "WATCH_COUNT" -> watchCount
        "BOOT_LOG" -> if (bootLog) "1" else "0"
        "BOOT_WATCH" -> if (bootWatch) "1" else "0"
        "RESTART_LOG" -> if (restartLog) "1" else "0"
        "LOG_DIR" -> logDir
        "LOG_RETENTION_DAYS" -> logRetentionDays
        "TARGET_APK_PATH" -> targetPath
        "RESCUE_OFF" -> if (rescueOff) "1" else "0"
        "CRASH_LIMIT" -> crashLimit
        else -> ""
    }
}

/** 目录项（对应 webctl.sh ls 的 名称|类型|大小） */
data class DirEntry(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
)

object Module {

    /** 上一次记过日志的 LOG_DIR：值没变就不再写 防止守护每 2 秒刷新时刷屏 */
    @Volatile
    private var lastLogDirLogged: String? = null

    /**
     * 读 AMS 当前崩溃上限（DeviceConfig → global → dumpsys 依次退）
     *
     * 屏蔽系统救援完全由 App 直接写 AMS 实现，状态也由 App 自己读这个值判定；
     * 模块端已不再参与 AMS 上限的读写（原 `ctl rescue` 与 DeviceConfig 相关代码已移除）。
     */
    private const val AMS_READ_SH =
        "L=\$(cmd device_config get activity_manager process_crash_count_limit 2>/dev/null); " +
            "case \"\$L\" in ''|null) L=\$(settings get global activity_manager_constants 2>/dev/null " +
            "| sed -n 's/.*process_crash_count_limit=\\([0-9][0-9]*\\).*/\\1/p');; esac; " +
            "case \"\$L\" in ''|*[!0-9]*) L=\$(dumpsys activity settings 2>/dev/null " +
            "| grep -oE 'process_crash_count_limit=[0-9]+' | cut -d= -f2 | head -1);; esac; " +
            "echo \"\$L\""

    /** AMS 上限读回来有进程开销 后台轮询不必每次读；写入时会立刻刷新这个缓存 */
    private const val AMS_LIMIT_REFRESH_MS = 5000L
    @Volatile private var amsLimitCached: String = ""
    @Volatile private var amsLimitReadAt: Long = 0L

    /**
     * 只回读 settings.conf
     *
     * 写配置后的校验用：值全在这一个文件里 没必要再跑 webctl boot 和 cat module.prop
     * （那两样一次要多拉好几个进程）。结果交给 [ModuleState.mergeConf] 并进现有状态。
     */
    suspend fun readConf(): Map<String, String> = withContext(Dispatchers.IO) {
        parseConf(Root.exec("cat ${Root.q(Root.CONF)} 2>/dev/null"))
    }

    /**
     * 读取完整状态：boot + 配置 + module.prop（顺带按节流读一次 AMS 崩溃上限）
     *
     * 三条命令拼成一条发出去。libsu 是常驻 shell，每条命令都要写一次、等一次回显，
     * 分开跑就是三次往返；拼起来只等一次，守护运行时每 2 秒调一次差价就出来了。
     * 分段用 `##::CONF::` 这种带冒号的标记，配置文件里不会出现。
     */
    suspend fun readState(): ModuleState = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val readLimit = now - amsLimitReadAt >= AMS_LIMIT_REFRESH_MS
        val raw = Root.exec(
            "${Root.q(Root.HM)} ctl boot; " +
                "echo '##::CONF::'; cat ${Root.q(Root.CONF)} 2>/dev/null; " +
                "echo '##::PROP::'; cat ${Root.q(Root.MODULE_PROP)} 2>/dev/null" +
                if (readLimit) "; echo '##::LIMIT::'; $AMS_READ_SH" else ""
        )
        val boot = raw.substringBefore("##::CONF::")
        val conf = rawSection(raw, "::CONF::")
        val prop = rawSection(raw, "::PROP::")
        val sec = parseSections(boot)
        val c = parseConf(conf)
        val p = parseConf(prop)

        val st = sec["STATUS"].orEmpty()
        val env = sec["ENV"].orEmpty()
        val keys = sec["KEYS"].orEmpty()

        if (readLimit) {
            val measured = rawSection(raw, "::LIMIT::").trim().lineSequence().firstOrNull().orEmpty()
            amsLimitCached = measured
            amsLimitReadAt = System.currentTimeMillis()
        }
        // 上限只看 App 自己读到的 AMS 值（模块端已不再提供 RESCUE 段）
        val crashLimit = amsLimitCached

        // 日志目录不再兜底：模块默认就是空的 空着就按「未设置」处理
        // 以前兜底到 /data/adb 下的隐藏目录 用户既不知道日志在哪 也管不了
        val logDir = c["LOG_DIR"].orEmpty().trim()
        // 界面显示的就是这里读出来的值：只在值变化时记一条 避免守护刷新时刷屏
        if (logDir != lastLogDirLogged) {
            lastLogDirLogged = logDir
            AppLog.d("状态", "LOG_DIR=${logDir.ifBlank { "(未设置)" }}")
        }

        return@withContext ModuleState(
            version = sec["VERSION"]?.get("version").orEmpty(),
            versionCode = p["versionCode"].orEmpty(),
            moduleAuthor = p["author"].orEmpty(),
            pid = sec["PID"]?.get("pid").orEmpty(),
            running = st["running"].orEmpty(),
            rescueSize = st["rescue"]?.toLongOrNull() ?: 0L,
            targetPath = c["TARGET_APK_PATH"].orEmpty(),
            targetSize = st["targetsize"]?.toLongOrNull() ?: 0L,
            targetOk = st["targetok"] == "1",
            targetTime = st["targettime"].orEmpty(),
            crashLimit = crashLimit,
            androidVer = env["android_ver"].orEmpty(),
            androidSdk = env["android_sdk"].orEmpty(),
            osName = env["os_name"].orEmpty(),
            model = env["model"].orEmpty(),
            keyUp = keys["up"].orEmpty(),
            keyDown = keys["down"].orEmpty(),
            volumeAssessed = env["saved_assess"] == "1",
            logMode = c["LOG_MODE"].orEmpty().ifBlank { "0" },
            keyTimeout = c["KEY_TIMEOUT"].orEmpty().ifBlank { "30" },
            fatalThreshold = c["FATAL_THRESHOLD"].orEmpty().ifBlank { "3" },
            watchWindow = c["WATCH_WINDOW"].orEmpty().ifBlank { "30" },
            watchCount = c["WATCH_COUNT"].orEmpty().ifBlank { "3" },
            // 老配置里没有这两项：与模块端 service.sh 的缺省保持一致
            bootLog = c["BOOT_LOG"].orEmpty().ifBlank { "1" } != "0",
            bootWatch = c["BOOT_WATCH"].orEmpty().ifBlank { "0" } != "0",
            restartLog = c["RESTART_LOG"].orEmpty().ifBlank { "0" } != "0",
            protectCount = c["PROTECT_COUNT"].orEmpty().ifBlank { "0" },
            logDir = logDir,
            logRetentionDays = c["LOG_RETENTION_DAYS"].orEmpty().ifBlank { "1" },
        )
    }

    /**
     * 只读模块版本（名 + versionCode）。
     *
     * 检查更新可能在首屏状态拉回来之前就完成，那时 [ModuleState.version] 还是空的；
     * 单独读一次 module.prop 比为了比版本号去跑整个 boot 便宜得多。
     * 没装模块 / 没 root 时返回空串与 0，调用方据此跳过模块判定。
     */
    suspend fun propVersion(): Pair<String, Int> = withContext(Dispatchers.IO) {
        val prop = Root.exec("cat ${Root.q(Root.MODULE_PROP)} 2>/dev/null")
        val p = parseConf(prop)
        val name = p["version"].orEmpty()
        val code = p["versionCode"]?.toIntOrNull() ?: 0
        name to code
    }

    /** 写一个配置项 值里的 sed 元字符先转义 避免路径带 & # 时把文件写坏  */
    suspend fun setConf(key: String, value: String): Boolean = withContext(Dispatchers.IO) {
        if (!key.matches(Regex("^[A-Z_]+$"))) return@withContext false
        val sedEsc = value
            .replace("\\", "\\\\")
            .replace("&", "\\&")
            .replace("#", "\\#")
        val f = Root.q(Root.CONF)
        val cmd = buildString {
            append("if grep -q \"^$key=\" $f 2>/dev/null; then ")
            append("sed -i \"s#^$key=.*#$key=$sedEsc#\" $f; ")
            append("else printf '%s\\n' \"$key=$value\" >> $f; fi")
        }
        Root.exec(cmd)
        // 读回确认 不假设 sed 一定成功
        val back = Root.exec("grep \"^$key=\" $f 2>/dev/null | tail -1").trim()
        val ok = back == "$key=$value"
        // 排查「改了没生效」：文件里实际是什么、命令是否报错 都留痕
        if (ok) {
            AppLog.d("配置", "setConf $key 写入成功 back=$back")
        } else {
            AppLog.w("配置", "setConf $key 写入失败 期望=$value 实际=${back.ifBlank { "(空)" }}")
        }
        ok
    }

    /**
     * 跑一次脚本，把命令和输出都抄进应用日志
     *
     * 界面页的日志区只展示模块自己的日志文件；webctl 的 OK/FAIL、pm install 的报错
     * 以前只在界面上一闪而过，事后翻 app.log 什么都看不到。
     */
    private suspend fun logged(label: String, block: suspend () -> String): String {
        val out = runCatching { block() }.getOrElse { t ->
            AppLog.e("脚本", "$label 执行异常", t)
            return "ERROR ${t.message ?: t.javaClass.simpleName}"
        }
        AppLog.d("脚本", "$label\n${out.ifBlank { "(无输出)" }}")
        return out
    }

    /** 把 APK 复制到模块根并统一命名为 MiuiSystemUI.apk */
    suspend fun prepare(src: String): String = logged("prepare ${src.substringAfterLast('/')}") {
        Root.ctl("prepare ${Root.q(src)}")
    }

    /**
     * 手动把组件退回系统预装版
     *
     * `pm uninstall` 删掉 /data 里的更新层，PMS 自己回到 /product 那份预装版，
     * 不用我们备份、也不用救砖包。只对 `pm install` 装上去的更新有效；
     * 如果是 Magisk 挂载替换，根本没有更新层，这里会失败并说明原因。
     *
     * 返回 null = 成功，否则是一句能直接显示的原因。
     */
    suspend fun rollbackComponent(): String? = withContext(Dispatchers.IO) {
        val pkg = Logcat.PLUGIN_PKG
        val out = logged("rollback $pkg") {
            Root.exec(
                "pm uninstall $pkg 2>&1; " +
                    "echo PATH=\$(pm path $pkg 2>/dev/null | head -n 1)",
            )
        }
        val path = out.lineSequence()
            .firstOrNull { it.startsWith("PATH=") }
            ?.removePrefix("PATH=")
            ?.trim()
            .orEmpty()
        when {
            path.contains("/product/") || path.contains("/system/") -> {
                // 界面要重载才会换成预装组件
                Root.exec("killall com.android.systemui 2>/dev/null")
                null
            }
            path.isBlank() -> t("组件已卸载，但没找到预装版", "Component removed, no preinstalled build found")
            else -> t("没回到预装版：$path", "Still not the preinstalled build: $path")
        }
    }

    /**
     * 救回系统界面组件（组件守护观察期按音量+ 时触发）
     *
     * 有救砖组件 [rescueApk] 就装回它（先复制到 /data/local/tmp 绕开 fuse，和脚本
     * recover() 一致），没有就走 [rollbackComponent] 回系统预装版。区别是这里由用户
     * 按键触发、不走崩溃自动判定。
     *
     * 返回 null = 成功，否则一句能直接显示的原因。
     */
    suspend fun rescueComponent(rescueApk: String): String? = withContext(Dispatchers.IO) {
        if (rescueApk.isBlank() || !Logcat.exists(rescueApk)) {
            return@withContext rollbackComponent()
        }
        val cmd = """
            RAPK=${Root.q(rescueApk)}
            TMP=/data/local/tmp/hm_rescue.apk
            rm -f "@TMP"
            cp -f "@RAPK" "@TMP" 2>/dev/null || { echo "FAIL 救砖组件复制失败"; exit 1; }
            [ -s "@TMP" ] || { echo "FAIL 救砖组件为空"; exit 1; }
            pm install -r -d -t "@TMP" >/dev/null 2>&1
            RC=@?
            rm -f "@TMP"
            [ "@RC" -eq 0 ] || { echo "FAIL 装回失败 exit=@RC"; exit 1; }
            killall com.android.systemui 2>/dev/null
            echo "OK"
        """.trimIndent().replace("@", "$")
        val out = logged("rescue component") { Root.exec(cmd) }
        when {
            out.lineSequence().any { it.trim() == "OK" } -> null
            else -> out.lineSequence().firstOrNull { it.contains("FAIL") }?.trim()
                ?: t("装回组件失败", "Failed to restore component")
        }
    }

    /**
     * 直接救砖（SystemUI 本体）
     *
     * 把模块根那份已经选好的救砖包 MiuiSystemUI.apk 原地覆盖回挂载点，再重启 SystemUI。
     * 不经过崩溃检测、不等音量键 —— 专门给 MCP 的「直接救砖」用。
     *
     * 覆盖方式跟模块 action-shell.sh 的 cover_test_apk 一致：挂载点是单文件 bind，
     * 绑的是 inode，源一旦被换成新 inode 就写不进去。所以先比对修复 bind，
     * 再用重定向原地写（不换 inode），最后校验大小、重启界面。
     *
     * 整段走 App 自己的 root shell，不调模块脚本 —— 模块安装时 C/shell 二选一，
     * 走脚本就得在两边各实现一遍；走这里则两种机器都能用。
     *
     * 返回 null = 成功，否则是一句能直接显示的原因。
     */
    suspend fun directRescueSystemUi(): String? = withContext(Dispatchers.IO) {
        val cmd = """
            RESCUE="${Root.RESCUE_APK}"
            AIM="${Root.AIM_APK}"
            MNT="/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk"
            [ -f "@RESCUE" ] || { echo "FAIL 救砖包不存在"; exit 1; }
            RS=@(stat -c%s "@RESCUE" 2>/dev/null || echo 0)
            [ "@RS" -gt 0 ] || { echo "FAIL 救砖包为空"; exit 1; }
            mkdir -p "@(dirname "@AIM")" 2>/dev/null
            SRC=@(readlink -f "@AIM" 2>/dev/null)
            [ -n "@SRC" ] || SRC="@AIM"
            if [ -f "@MNT" ] && [ -f "@SRC" ]; then
                MI=@(stat -c %i "@MNT" 2>/dev/null)
                SI=@(stat -c %i "@SRC" 2>/dev/null)
                if [ -n "@MI" ] && [ -n "@SI" ] && [ "@MI" != "@SI" ]; then
                    umount "@MNT" 2>/dev/null
                    mount --bind "@SRC" "@MNT" 2>/dev/null || { echo "FAIL 重新绑定挂载失败"; exit 1; }
                fi
            fi
            cat "@RESCUE" > "@AIM" 2>/dev/null || { echo "FAIL 写入挂载点失败"; exit 1; }
            chmod 644 "@AIM" 2>/dev/null
            ACT=@(stat -c%s "@AIM" 2>/dev/null || echo 0)
            [ "@ACT" = "@RS" ] || { echo "FAIL 大小不符 @ACT/@RS"; exit 1; }
            killall com.android.systemui 2>/dev/null
            echo "OK @RS"
        """.trimIndent().replace("@", "$")
        val out = logged("direct rescue systemui") { Root.exec(cmd) }
        when {
            out.lineSequence().any { it.trim().startsWith("OK ") } -> null
            else -> out.lineSequence().firstOrNull { it.contains("FAIL") }?.trim()
                ?: t("覆盖失败：$out", "Overwrite failed: $out")
        }
    }

    /** 界面的实际挂载点：单文件 bind，内容就是模块里那份 apk */
    private const val MOUNTED_APK = "/system_ext/priv-app/MiuiSystemUI/MiuiSystemUI.apk"

    /**
     * 待测包与「当前正在使用的界面」是否同一份
     *
     * 内容完全相同时，原地覆盖不会让 SystemUI 已映射的页失效，界面根本不会重启，
     * 后面等 PID 只会白等到超时。true = 相同，false = 不同，null = 判断不了（不拦）。
     */
    suspend fun sameAsCurrent(target: String): Boolean? = withContext(Dispatchers.IO) {
        runCatching {
            val out = Root.exec("md5sum ${Root.q(target)} ${Root.q(MOUNTED_APK)} 2>/dev/null")
            val sums = out.lineSequence()
                .map { it.trim().substringBefore(' ') }
                .filter { it.length == 32 && it.all { c -> c.isDigit() || c in 'a'..'f' } }
                .toList()
            if (sums.size == 2) sums[0].equals(sums[1], ignoreCase = true) else null
        }.getOrNull()
    }

    /**
     * 启动测试
     *
     * 救砖文件直接传模块根那份（用户已经在主页选过）
     * webctl 内部会用 cmp 判断是否需要重新复制
     */
    suspend fun testRun(target: String): String =
        logged("test-run ${target.substringAfterLast('/')}") {
            Root.ctl("test-run ${Root.q(Root.RESCUE_APK)} ${Root.q(target)}")
        }

    suspend fun stop(): String = logged("stop") { Root.ctl("stop") }

    /**
     * 拉起全局常驻救砖
     *
     * [seconds] 0 表示不限制；其余交给 timeout 到点收尾。
     * 脚本只负责监测 PID 变化，崩够次数才抓日志、交给 action.sh
     */
    suspend fun watchStart(seconds: Int): String =
        logged("watch start ${if (seconds > 0) "${seconds}s" else "无限制"}") {
            Root.ctl("watch start ${seconds.coerceAtLeast(0)}")
        }

    suspend fun watchStop(): String = logged("watch stop") { Root.ctl("watch stop") }

    /** App 存活看门狗：任一全局常驻开着时启用，App 被杀后由模块 root 进程拉回前台 */
    suspend fun keepAliveStart(): String = logged("keepalive start") {
        Root.ctl("keepalive start")
    }

    suspend fun keepAliveStop(): String = logged("keepalive stop") {
        Root.ctl("keepalive stop")
    }

    data class KeepAliveStatus(val supported: Boolean, val running: Boolean, val enabled: Boolean)

    suspend fun keepAliveStatus(): KeepAliveStatus = withContext(Dispatchers.IO) {
        val out = runCatching { Root.ctl("keepalive status") }.getOrDefault("")
        var st = KeepAliveStatus(false, false, false)
        out.lineSequence().forEach { line ->
            val key = line.substringBefore('=', "")
            val value = line.substringAfter('=', "").trim()
            st = when (key) {
                "support" -> st.copy(supported = value == "1")
                "running" -> st.copy(running = value == "1" || value.toLongOrNull()?.let { it > 0 } == true)
                "enabled" -> st.copy(enabled = value == "1")
                else -> st
            }
        }
        st
    }

    /**
     * 对账 App 存活看门狗：任一全局常驻（模块 watchd / 组件常驻）开着就启用。
     * 两个开关互斥，切完任意一个都调一次，避免各自维护状态打架。
     */
    suspend fun syncKeepAlive() {
        val interfaceOn = runCatching { watchStatus().running }.getOrDefault(false)
        val want = interfaceOn || ComponentWatch.enabled
        val cur = runCatching { keepAliveStatus() }.getOrDefault(KeepAliveStatus(false, false, false))
        if (want && !cur.enabled) keepAliveStart()
        else if (!want && cur.enabled) keepAliveStop()
    }

    suspend fun watchStatus(): WatchStatus = withContext(Dispatchers.IO) {
        val out = runCatching { Root.ctl("watch status") }.getOrDefault("")
        var st = WatchStatus()
        out.lineSequence().forEach { line ->
            val key = line.substringBefore('=', "")
            val value = line.substringAfter('=', "").trim()
            st = when (key) {
                "support" -> st.copy(supported = value == "1")
                "running" -> st.copy(supported = true, running = value == "1")
                "since" -> st.copy(since = value.toLongOrNull() ?: 0L)
                "limit" -> st.copy(limit = value.toLongOrNull() ?: 0L)
                "count" -> st.copy(count = value.toIntOrNull() ?: 0)
                else -> st
            }
        }
        st
    }

    /**
     * 守护通知用的轻量查询
     *
     * 走 [readState] 那套（boot + 两次 cat）太贵，这里一条命令只取四个数：
     * watch / action 在不在跑、各自从哪秒开始、累计救砖几次。
     * 全程只用 shell 内建（read 读文件、[ -s ] 判存在、kill -0 探活），
     * 外部命令只剩取 mtime 的那一个 stat —— 原来 cat/tr/grep 一趟要起九个进程。
     */
    suspend fun daemonStatus(): DaemonStatus = withContext(Dispatchers.IO) {
        val work = Root.workDir()
        val wp = Root.q("$work/watch.pid")
        val ws = Root.q("$work/watch.state")
        val wl = Root.q("$work/watch.limit")
        val ap = Root.q("$work/action.pid")
        val cmd = buildString {
            append("W=; A=; L=0; S=; P=; ")
            append("[ -s $wp ] && { IFS= read -r W < $wp || :; }; ")
            append("[ -s $wl ] && { IFS= read -r L < $wl || :; }; ")
            append("[ -s $ap ] && { IFS= read -r A < $ap || :; }; ")
            append("while IFS='=' read -r k v; do [ \"\$k\" = since ] && S=\$v; done 2>/dev/null < $ws; ")
            append("while IFS='=' read -r k v; do [ \"\$k\" = PROTECT_COUNT ] && P=\$v; done 2>/dev/null < ${Root.q(Root.CONF)}; ")
            append("if [ -n \"\$W\" ] && kill -0 \"\$W\" 2>/dev/null; then echo watching=1; else echo watching=0; fi; ")
            append("[ -n \"\$S\" ] && echo \"since=\$S\"; ")
            append("echo \"limit=\${L:-0}\"; ")
            append("if [ -n \"\$A\" ] && kill -0 \"\$A\" 2>/dev/null; then echo testing=1; ")
            append("echo \"atest=\$(stat -c%Y $ap 2>/dev/null)\"; else echo testing=0; fi; ")
            append("[ -n \"\$P\" ] && echo \"PROTECT_COUNT=\$P\"; true")
        }
        var st = DaemonStatus()
        Root.exec(cmd).lineSequence().forEach { line ->
            val key = line.substringBefore('=', "")
            val value = line.substringAfter('=', "").trim()
            st = when (key) {
                "watching" -> st.copy(watching = value == "1")
                "since" -> st.copy(watchSince = value.toLongOrNull() ?: st.watchSince)
                "limit" -> st.copy(watchLimit = value.toLongOrNull() ?: 0L)
                "testing" -> st.copy(testing = value == "1")
                "atest" -> st.copy(testSince = value.toLongOrNull() ?: st.testSince)
                "PROTECT_COUNT" -> st.copy(protectCount = value.toIntOrNull() ?: 0)
                else -> st
            }
        }
        st
    }

    /**
     * 音量键校验（hm ctl check）
     * up / down 会阻塞到用户按键或 10 秒超时 所以必须放在 IO 线程
     */
    suspend fun check(sub: String): String = withContext(Dispatchers.IO) {
        logged("check $sub") {
            Root.exec("${Root.q(Root.HM)} ctl check $sub")
        }
    }

    /**
     * 异步按键探测：命令立刻返回 STARTED，后台进程等键并把结果写进文件。
     *
     * 为什么不用 [check]：libsu 的 shell 是全局串行的，`check up` 阻塞 10 秒期间
     * 新的探测只能排队，用户取消后那一下按键会被旧进程接走，表现为「要按两次」。
     */
    suspend fun checkProbe(which: String): String = withContext(Dispatchers.IO) {
        Root.exec("${Root.q(Root.HM)} ctl check probe $which")
    }

    /**
     * 观察期持续等键：立即返回 STARTED，后台同时盯音量+/−，[seconds] 秒超时。
     * 结果用 [checkResult] 取（UP / DOWN / TIMEOUT / CANCELLED），[checkCancel] 可掐掉。
     * 和 checkProbe 共用一套 pid/out/cancel 文件，同一时刻只跑一条。
     */
    suspend fun checkWatch(seconds: Int): String = withContext(Dispatchers.IO) {
        Root.exec("${Root.q(Root.HM)} ctl check watch $seconds")
    }

    /** 取异步探测结果：`WAIT` 还在等键；`OK <设备>` / `UP` / `DOWN` / `TIMEOUT` / `CANCELLED` */
    suspend fun checkResult(): String = withContext(Dispatchers.IO) {
        Root.exec("${Root.q(Root.HM)} ctl check result")
    }

    /** 掐掉后台探测进程（取消 / 离开页面） */
    suspend fun checkCancel(): String = withContext(Dispatchers.IO) {
        Root.exec("${Root.q(Root.HM)} ctl check cancel")
    }

    /**
     * 校验通过后落盘：写上 VOLUME_CHECK_ASSESS=1 和时间/环境快照
     * 顺手把实测到的设备路径存下来 救砖时就不用再猜
     */
    suspend fun saveVolumeCheck(upDev: String = "", downDev: String = ""): String =
        withContext(Dispatchers.IO) {
            logged("check save") {
                Root.exec(
                    "${Root.q(Root.HM)} ctl check save " +
                        Root.q(upDev) + " " + Root.q(downDev)
                )
            }
        }

    /**
     * 屏蔽 / 恢复系统救援
     *
     * 直接由 App 写 AMS 崩溃上限实现（模块端不再处理 AMS）：
     * 屏蔽写 [RESCUE_BLOCK_LIMIT]，恢复写回 [CRASH_LIMIT_MANUAL]（与「日志 + 救砖」对齐，
     * 写 12 会让救砖还没轮到系统就把界面收了）。
     * 状态也由 App 自己读 AMS 上限判定（见 [ModuleState.rescueOff]）。
     */
    suspend fun setRescueOff(off: Boolean): String =
        setCrashLimit(if (off) RESCUE_BLOCK_LIMIT else CRASH_LIMIT_MANUAL)

    /**
     * 直接把 AMS 崩溃上限改成指定值
     *
     * 日志 + 救砖模式用 30：系统默认 12 太早
     * SystemUI 反复崩几次就到顶 音量键还没按下去就被系统收走了
     * 屏蔽系统救援写 999999 走 [setRescueOff] 这里不重复实现。
     *
     * 两条路径都写：global settings 和 DeviceConfig（新系统 DeviceConfig 优先），
     * 写完全量回读确认，回读值写进 App 的 AMS 缓存 让状态卡立即对上。
     */
    suspend fun setCrashLimit(limit: Int): String = withContext(Dispatchers.IO) {
        logged("崩溃上限 $limit") {
            Root.exec(
                "settings put global activity_manager_constants " +
                    "\"process_crash_count_limit=$limit,min_crash_interval=120000," +
                    "process_crash_count_reset_interval=43200000\" 2>/dev/null; " +
                    "cmd device_config put activity_manager process_crash_count_limit $limit >/dev/null 2>&1 || " +
                    "device_config put activity_manager process_crash_count_limit $limit >/dev/null 2>&1; " +
                    "cmd device_config put activity_manager min_crash_interval 120000 >/dev/null 2>&1; " +
                    "cmd device_config put activity_manager process_crash_count_reset_interval 43200000 >/dev/null 2>&1; " +
                    "sleep 0.3",
            )
        }
        val back = Root.exec(AMS_READ_SH)
            .lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }.orEmpty()
        amsLimitCached = back
        amsLimitReadAt = System.currentTimeMillis()
        AppLog.d("脚本", "崩溃上限回读 ${back.ifBlank { "unknown" }}")
        if (back == limit.toString()) t("OK 崩溃上限已设为 $limit", "OK crash limit set to $limit")
        else t("FAIL 设置未生效（当前 ${back.ifBlank { "unknown" }}）", "FAIL setting didn't take effect (current ${back.ifBlank { "unknown" }})")
    }

    /** 目录列表（root 权限 能看到 /data 下的东西） */
    suspend fun ls(dir: String): List<DirEntry> {
        val out = Root.ctl("ls ${Root.q(dir)}")
        if (out.startsWith("FAIL")) return emptyList()
        return out.lineSequence().mapNotNull { line ->
            val p = line.split('|')
            if (p.size < 3) return@mapNotNull null
            val name = p[0]
            if (name.isBlank()) return@mapNotNull null
            DirEntry(
                name = name,
                path = if (dir.endsWith("/")) "$dir$name" else "$dir/$name",
                isDir = p[1] == "d",
                size = p[2].toLongOrNull() ?: 0L,
            )
        }.sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() })).toList()
    }

    /**
     * 运行流水抄进 app.log 的游标：记住上次已写进去的最后一行原文。
     *
     * `action.out` 在模块侧，App 只能经 `hm ctl output` 取回尾部文本
     * （没有像组件页 runLog() 那样的本地文件，没法按字节 drain），
     * 所以按行去重：每次只追加游标之后的新行，避免每轮把整段重写一遍。
     * 新一轮开始时调 [resetTailLogCursor] 清掉游标。
     */
    private var loggedTailLine: String? = null

    /** 新一轮测试开始时重置运行流水的抄写游标 */
    fun resetTailLogCursor() {
        loggedTailLine = null
    }

    /** 把 tail 文本里还没写进 app.log 的新行抄进去（INFO 级，默认可见） */
    private fun drainTailToAppLog(text: String) {
        if (text.isBlank()) return
        val lines = text.lines()
        if (lines.isEmpty()) return
        val cursor = loggedTailLine
        val newLines = if (cursor == null) {
            lines
        } else {
            val idx = lines.lastIndexOf(cursor)
            if (idx < 0) lines else lines.drop(idx + 1)
        }
        if (newLines.isNotEmpty()) {
            AppLog.i("运行流水", newLines.joinToString("\n"))
        }
        loggedTailLine = lines.lastOrNull()
    }

    /**
     * 运行流水：只读 action.sh 自己的 stdout（`action.out`）
     *
     * 不要拿日志目录里最新的 `*.log`：那是 logcat 抓下来的崩溃堆栈，
     * 当成运行输出显示会把「跑到哪一步」冲掉，翻半天找不到流程走到哪。
     * 顺带把新行抄进 app.log，方便不截图直接从应用日志取现场数据。
     */
    suspend fun tailLog(lines: Int = 400): String = withContext(Dispatchers.IO) {
        // 走日志专用 shell：业务命令（复制 apk、装组件）占着默认会话时 这里也能刷
        val text = Root.execLog("${Root.q(Root.HM)} ctl output $lines")
        drainTailToAppLog(text)
        text
    }

    fun fmtSize(bytes: Long): String = when {
        bytes >= 1073741824L -> String.format("%.1f GB", bytes / 1073741824.0)
        bytes >= 1048576L -> String.format("%.1f MB", bytes / 1048576.0)
        bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    /** 日志时间戳形如"2026-10-25 20:58:31.123456789 +0800" 只留到分钟 */
    fun tidyTime(raw: String): String =
        if (raw.length >= 16) raw.substring(0, 16) else raw

    // ---------- 解析 ----------

    /** "##SECTION" 分节 节内是 key=value */
    /**
     * 取合并输出里某一段的原文（给配置这种要保留引号/注释的用）
     *
     * 和 [parseSections] 的区别：那个拆成 key=value 映射，这里原样留着整段。
     */
    private fun rawSection(text: String, name: String): String {
        val sb = StringBuilder()
        var on = false
        text.lineSequence().forEach { raw ->
            val line = raw.trimEnd('\r')
            if (line.startsWith("##")) {
                on = line.removePrefix("##").trim() == name
                return@forEach
            }
            if (on) sb.appendLine(line)
        }
        return sb.toString()
    }

    private fun parseSections(text: String): Map<String, Map<String, String>> {
        val out = LinkedHashMap<String, MutableMap<String, String>>()
        var cur: String? = null
        text.lineSequence().forEach { raw ->
            val line = raw.trimEnd('\r')
            if (line.startsWith("##")) {
                cur = line.removePrefix("##").trim()
                out[cur] = LinkedHashMap()
                return@forEach
            }
            val i = line.indexOf('=')
            if (i <= 0 || cur == null) return@forEach
            out.getValue(cur)[line.substring(0, i)] = line.substring(i + 1)
        }
        return out
    }

    /** settings.conf：忽略注释与空行 去掉值两端引号 */
    private fun parseConf(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        text.lineSequence().forEach { raw ->
            val line = raw.trimEnd('\r')
            if (line.isBlank() || line.trimStart().startsWith("#")) return@forEach
            val i = line.indexOf('=')
            if (i <= 0) return@forEach
            var v = line.substring(i + 1).trim()
            if (v.length >= 2 && ((v.first() == '"' && v.last() == '"') ||
                        (v.first() == '\'' && v.last() == '\''))
            ) {
                v = v.substring(1, v.length - 1)
            }
            out[line.substring(0, i)] = v
        }
        return out
    }
}
