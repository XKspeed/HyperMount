package com.xkspeed.HyperMount.core

import android.content.Context
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import com.xkspeed.HyperMount.i18n.t
import java.util.Date
import java.util.Locale

/**
 * 主页的测试流程
 *
 * 逻辑照搬「双兼容版 logcat.sh」：
 * 1. 后台先 pm install 待测 apk（装 SystemUI 要几秒 不能卡住主流程）
 * 2. 装完等 2 秒再开抓：安装期间那批 events（清数据 / dexopt / 装包回调）跟崩溃无关
 * 3. 只抓 crash 缓冲区（FATAL EXCEPTION 与 native tombstone）不抓 events
 * 4. 同时盯着文件大小 超过阈值就执行救砖
 * 5. 救砖直接用私有目录里的救砖包 pm install -r -d -t 最后重启 SystemUI
 *
 * 和模块守护完全解耦：脚本、pid、运行日志、抓到的日志全部落在 App 私有目录
 * files/test/ 下，不碰系统临时目录，卸载即清干净。
 * 脚本和 pid 放在应用缓存里 跑完即删 用户目录里不会留下 .sh
 * 抓到的 crash 日志写进设置里的日志目录 和模块日志放在一起
 *
 * 两份 apk 的策略不同：
 * 待测：一个字节都不复制，root 直接读用户选的原路径
 * 救砖：必须复制到 files/rescueapk/，只用这份副本——用户随时可能清下载目录，
 *       真崩了却找不到包就等于没有救砖；换包时替换掉旧的那份
 */
object Logcat {

    private var app: Context? = null

    /** start / stop 串行执行：两轮测试挨得太近时不能互相踩 PID 文件 */
    private val lifecycle = Mutex()

    /** 给 [AutomationBridge] 用：外部进程调进来时要拿私有目录 */
    fun appContext(): Context? = app

    /** Application.onCreate 里调一次 之后所有路径都基于私有目录 */
    fun install(context: Context) {
        app = context.applicationContext
        CacheConfig.load(context)
        LastRun.load(context)
        // 上一版会在 files/test 里留 apk 副本与脚本 这里顺手清掉
        // 现在的流程一个副本都不放 目录里只该剩运行流水
        runCatching {
            listOf(
                java.io.File(context.filesDir, "test"),
                java.io.File(context.cacheDir, "test"),
            ).forEach { dir ->
                dir.listFiles()?.forEach { f ->
                    val n = f.name
                    if (f.isFile && (n.endsWith(".apk") || n.endsWith(".sh"))) f.delete()
                }
            }
            // 上次异常退出留下的待测副本 平时留着给下次复用 只有超限才修剪
            pruneStage()
            // 老版本放救砖副本的目录（files/apk） 迁移到 files/rescueapk 后整块清掉
            java.io.File(context.filesDir, ApkStore.LEGACY_DIR).deleteRecursively()
        }
    }

    /** 测试工作目录 files/test/ 只放运行流水 用户可见性低 */
    fun workDir(): String {
        val ctx = app ?: return ""
        val dir = java.io.File(ctx.filesDir, "test").apply { mkdirs() }
        return dir.absolutePath
    }

    /**
     * 待测 apk 的临时中转目录（cache/stage）
     *
     * 原文件不动：pm install 由 system_server 打开路径，直接读 /storage/emulated/0
     * 下的 fuse 文件会被 SELinux 拒（avc denied ... fuse）。这里先复制到 cache，
     * 脚本再用 `pm install -S` 从 stdin 喂给 pm，装完把副本删掉。
     */
    fun stageDir(): java.io.File? =
        app?.let { java.io.File(it.cacheDir, STAGE_DIR).apply { mkdirs() } }

    /** 脚本与 pid 走缓存目录 跑完删掉 不留在任何用户能翻到的目录里 */
    private fun cacheDir(): String {
        val ctx = app ?: return ""
        val dir = java.io.File(ctx.cacheDir, "test").apply { mkdirs() }
        return dir.absolutePath
    }

    private fun cachePath(name: String): String {
        val dir = cacheDir()
        return if (dir.isBlank()) "" else "$dir/$name"
    }

    private fun scriptFile(): String =
        cachePath("sui_test_${System.currentTimeMillis()}.sh")

    /**
     * pid 文件放 files 目录 不放 cache。
     *
     * cache 随时可能被系统按「缓存」清掉（装大包时存储紧张最容易触发），
     * 一旦被删，轮询会以为脚本已经结束、直接退出，日志块就永久停在安装那一行。
     * files 目录不会被当缓存回收，代价只是卸载时一起删掉。
     */
    private fun pidFile(): String {
        val dir = workDir()
        return if (dir.isBlank()) "" else "$dir/sui_test.pid"
    }

    /**
     * logcat 子进程自己的 pid 文件。
     *
     * 主脚本 pid 被 kill -9 时 EXIT/TERM trap 来不及跑，logcat 会变孤儿一直写
     * （设备上见过跑了半小时不停的）。把 logcat 的 pid 单独落盘，start() 启动前
     * 和 stop() 收尾时按它把残留 logcat 一并掐掉。
     */
    private fun logcatPidFile(): String {
        val dir = workDir()
        return if (dir.isBlank()) "" else "$dir/sui_test.logcat.pid"
    }

    fun runLog(): String {
        val dir = workDir()
        return if (dir.isBlank()) "" else "$dir/sui_test.log"
    }

    /**
     * 把外部（音量键快捷救砖）的决定同步进脚本的 RESULT_FILE。
     *
     * 脚本收尾时会读它打「结果: X」，主流程的 LastRun 落盘也读这一行。
     * 不写的话：音量键已经救砖，脚本却按 no_crash 收尾，会把 LastRun 覆盖回去。
     */
    suspend fun writeResult(result: String) = withContext(Dispatchers.IO) {
        val run = runLog()
        if (run.isBlank()) return@withContext
        val resultFile = "${run.substringBeforeLast('/')}/last_result"
        Root.exec("echo ${Root.q(result)} > $resultFile 2>/dev/null")
    }

    const val DEFAULT_PKG = "com.android.systemui"

    /** 待测包是它时 额外盯界面的崩溃次数 / 日志疯长 / 堆栈占比 */
    const val PLUGIN_PKG = "miui.systemui.plugin"
    const val DEFAULT_SECONDS = 30
    const val MIN_SECONDS = 5
    const val MAX_SECONDS = 60

    /** 待测 apk 的缓存副本目录（装完不删 下次同内容直接复用） */
    const val STAGE_DIR = "stage"

    /** 按日志大小判定的阈值（KB）：1 到 10 之间调 */
    const val DEFAULT_SIZE_KB = 5
    const val MIN_SIZE_KB = 1
    const val MAX_SIZE_KB = 10

    /** 流水超过这么久没更新就认定脚本已经死了（抓取阶段最长静默 60 秒） */
    private const val RUN_IDLE_MS = 150_000L
    /** pid 文件消失后的宽限：这期间日志还在长就继续当运行中 */
    private const val RUN_GRACE_MS = 15_000L

    /** @ 代表 $ 写脚本时不用一路转义 落盘前统一换回来 */
    private val SCRIPT_BODY: String = """
        #!/system/bin/sh
        # 抓崩溃日志 + 崩溃自动回滚
        # $1 日志输出 $2 运行日志 $3 pid 文件 $4 目标包名
        # $5 抓取秒 $6 待测 apk 副本 $7 1=崩溃后回滚到系统预装组件
        # $8 日志大小判定阈值（字节） 0 表示关闭
        # $9 1=plugin 增强判定（崩溃次数/日志疯长/堆栈占比）
        # $10 plugin 模式下累计崩溃几次触发（SystemUI fatal 行数）
        # $11 组件救砖 apk 路径 空 = 回滚到系统预装版
        # $12 logcat 子进程 pid 文件（主脚本被强杀时用它清残留 logcat）
        OUT="@1"
        RUN="@2"
        PIDF="@3"
        LPIDF="@{12}"
        PKG="@4"
        DUR="@5"
        TARGET_APK="@6"
        ROLLBACK="@7"
        case "@ROLLBACK" in 1) ROLLBACK=1 ;; *) ROLLBACK=0 ;; esac
        SELF="@0"
        STATE="@(dirname "@RUN")/rescue_state"
        COUNT_FILE="@(dirname "@RUN")/rescue_count"
        RESULT_FILE="@(dirname "@RUN")/last_result"
        THRESHOLD="@8"
        case "@THRESHOLD" in ''|*[!0-9]*) THRESHOLD=0 ;; esac
        PLUGIN="@9"
        case "@PLUGIN" in 1) PLUGIN=1 ;; *) PLUGIN=0 ;; esac
        # 位置参数超过 9 必须写 @{n}：裸 @10 会被 mksh 当成 @{1}0（日志路径+0），
        # RAPK 就指向不存在的文件、永远回滚到预装组件
        FATAL_TH="@{10}"
        case "@FATAL_TH" in ''|*[!0-9]*|0) FATAL_TH=3 ;; esac
        RAPK="@{11}"
        FLOOD_BYTES=2097152
        if [ -n "@PKG" ]; then NAME="@PKG"; else NAME="全部进程"; fi
        GUARD=300
        RESULT=no_crash

        trap 'rm -f "@SELF"' EXIT
        mkdir -p "@(dirname "@RUN")" 2>/dev/null
        echo @@ > "@PIDF"
        : > "@OUT"
        : > "@RUN"
        exec >>"@RUN" 2>&1

        log() { echo "[@(date +%H:%M:%S)] @1"; }

        # 起一路 logcat 抓 crash 缓冲，追加到同一个 OUT（不截断）。
        # 一次测试全程只有 OUT 这一个日志文件：界面崩溃重启导致 PID 变化时，
        # 先收掉上一路 logcat 再用 >> 复用同一文件重抓，不会出现第二个 log 文件。
        # 当前 logcat 的 pid 写进 LPIDF：主脚本被强杀、trap 来不及跑时，
        # App 启动前/停止时按 LPIDF 把残留 logcat 一并掐掉（修孤儿进程泄漏）。
        start_logcat() {
            _old=@(cat "@LPIDF" 2>/dev/null)
            if [ -n "@_old" ]; then
                kill "@_old" 2>/dev/null
                sleep 0.3
                kill -9 "@_old" 2>/dev/null
            fi
            logcat -b crash -v threadtime >> "@OUT" 2>/dev/null &
            LPID=@!
            echo "@LPID" > "@LPIDF"
            log "logcat 启动 PID: @LPID"
        }

        # 装包：pm 放后台跑 前台每 5 秒写一行进度 最多等 180 秒
        # 之前直接 R=@(pm install ...) 会把输出全攒在变量里 pm 不返回就一行都不写
        # 日志块因此停在「安装...」那行不动 看起来像卡死
        # 现在安装期间持续有输出 结束时必定补一行「安装完成」或「安装未完成」
        install_apk() {
            _apk="@1"
            _tag="@2"
            _sz=@(stat -c%s "@_apk" 2>/dev/null || echo 0)
            log "@_tag @((_sz / 1048576))MB"
            _out="@RUN.install"
            _rc="@RUN.install.rc"
            rm -f "@_out" "@_rc"
            _t0=@(date +%s)
            if [ "@_sz" -gt 0 ]; then
                ( pm install -r -d -t -S "@_sz" < "@_apk" > "@_out" 2>&1; echo @? > "@_rc" ) &
            else
                ( pm install -r -d -t "@_apk" > "@_out" 2>&1; echo @? > "@_rc" ) &
            fi
            _pm=@!
            _waited=0
            while kill -0 "@_pm" 2>/dev/null; do
                sleep 1
                _waited=@((_waited + 1))
                [ -f "@_rc" ] && break
                if [ "@_waited" -ge 180 ]; then
                    log "安装超时 已等 180 秒 放弃等待"
                    kill -9 "@_pm" 2>/dev/null
                    break
                fi
                if [ @((_waited % 5)) -eq 0 ]; then
                    log "安装中 已等待 @{_waited} 秒"
                fi
            done
            wait "@_pm" 2>/dev/null
            _cost=@(( @(date +%s) - _t0 ))
            if [ ! -f "@_rc" ]; then
                log "安装未完成 已等 @{_cost} 秒 继续抓取"
                rm -f "@_out" "@_rc"
                return 124
            fi
            _code=@(cat "@_rc" 2>/dev/null || echo 1)
            _msg=@(cat "@_out" 2>/dev/null)
            [ -z "@_msg" ] && _msg="(无输出)"
            if [ "@_code" -eq 0 ]; then
                log "安装完成 耗时 @{_cost} 秒"
            else
                log "安装失败 耗时 @{_cost} 秒 exit=@{_code}: @_msg"
            fi
            rm -f "@_out" "@_rc"
            return "@_code"
        }

        # 回滚守卫每轮重新计时：上一轮回滚过 不影响这一轮能不能再回滚
        # 只有本轮内已回滚过一次 才按 GUARD 拦住连环回滚
        rm -f "@STATE"

        # 日志目录写不进去就别静默跑一趟：宁可当场退出 留下一行原因
        OUTDIR=@(dirname "@OUT")
        if ! mkdir -p "@OUTDIR" 2>/dev/null; then
            log "日志目录建不出来: @OUTDIR"
            [ "@(cat "@PIDF" 2>/dev/null)" = "@@" ] && rm -f "@PIDF"
            log "结果: dir_unwritable"
            exit 3
        fi
        PROBE="@OUTDIR/.hm_probe_@@"
        if ! : > "@PROBE" 2>/dev/null; then
            log "日志目录不可写: @OUTDIR"
            [ "@(cat "@PIDF" 2>/dev/null)" = "@@" ] && rm -f "@PIDF"
            log "结果: dir_unwritable"
            exit 3
        fi
        rm -f "@PROBE"

        # 两路判定 任一命中就救：
        #   1) 按包名：crash 缓冲里的 Process:（Java 崩溃）/ name:（native 崩溃）
        #   2) 按大小：crash 日志超过阈值也算崩（兜住拿不到包名的机型）
        crash_hit() {
            [ -f "@LOG_FILE" ] || return 1
            if [ -n "@PKG" ]; then
                grep -qF "Process: @PKG" "@LOG_FILE" 2>/dev/null && return 0
                # native tombstone：name: 后跟线程名，包名在 >>> ... <<< 里，
                # 只匹配 name: @PKG 会漏判（fatal_lines 也用这个模式）
                grep -qF ">>> @PKG <<<" "@LOG_FILE" 2>/dev/null && return 0
            fi
            if [ "@THRESHOLD" -gt 0 ]; then
                SZ=@(stat -c%s "@LOG_FILE" 2>/dev/null || echo 0)
                [ "@SZ" -gt "@THRESHOLD" ] && return 0
            fi
            return 1
        }

        # plugin 模式：只数界面自己的 fatal 特征行
        # 待测包崩了不一定影响界面 真正要救的是界面起不来
        fatal_lines() {
            [ -f "@LOG_FILE" ] || { echo 0; return; }
            _fc=@(grep -cE "Process: com.android.systemui|Fatal signal.*systemui|FATAL SIGNAL.*systemui|WATCHDOG KILLING|ANR in com.android.systemui|Process com.android.systemui has died" "@LOG_FILE" 2>/dev/null)
            [ -z "@_fc" ] && _fc=0
            echo "@_fc"
        }

        # 堆栈占比：StackOverflow 时日志几乎全是 at 行
        stack_flood() {
            [ -f "@LOG_FILE" ] || return 1
            _sz=@(stat -c%s "@LOG_FILE" 2>/dev/null || echo 0)
            [ "@_sz" -gt 1048576 ] || return 1
            _t=@(wc -l < "@LOG_FILE" 2>/dev/null)
            _s=@(grep -c "AndroidRuntime: 	at " "@LOG_FILE" 2>/dev/null)
            [ -z "@_t" ] && _t=0
            [ -z "@_s" ] && _s=0
            [ "@_t" -gt 0 ] || return 1
            [ "@_s" -gt 5000 ] || return 1
            [ @((_s * 100 / _t)) -gt 80 ] && return 0
            return 1
        }

        # 崩溃后的恢复：有救砖包先装回去，没有才卸更新层回预装版
        # RECOVERED 记录实际走了哪条路，结果文案要区分「装回来」和「回滚」
        RECOVERED=""
        recover() {
            if [ -n "@RAPK" ] && [ -f "@RAPK" ]; then
                LAST=@(cat "@STATE" 2>/dev/null || echo 0)
                case "@LAST" in ''|*[!0-9]*) LAST=0 ;; esac
                NOW=@(date +%s)
                LEFT=@((NOW - LAST))
                if [ "@LEFT" -lt "@GUARD" ]; then
                    log "距上次恢复 @LEFT 秒 未满 @GUARD 秒 跳过"
                    return 2
                fi
                log "开始装回救砖组件"
                # 救砖包常在 /storage 的 fuse 目录 系统进程读不到会装失败
                # 先复制到不受限的 /data/local/tmp 再装 装完删掉临时副本
                _tmp="/data/local/tmp/hm_rescue.apk"
                rm -f "@_tmp"
                if cp -f "@RAPK" "@_tmp" 2>/dev/null && [ -s "@_tmp" ]; then
                    install_apk "@_tmp" "装回救砖组件"
                    RC=@?
                    rm -f "@_tmp"
                else
                    log "救砖包复制到 /data/local/tmp 失败"
                    RC=1
                fi
                if [ "@RC" -eq 0 ]; then
                    @(date +%s) > "@STATE"
                    CNT=@(cat "@COUNT_FILE" 2>/dev/null || echo 0)
                    echo @((CNT + 1)) > "@COUNT_FILE"
                    RECOVERED=rescue
                    log "救砖成功 重启 SystemUI"
                    (sleep 3; killall com.android.systemui 2>/dev/null) &
                    return 0
                fi
                log "救砖失败 (exit=@RC)"
                return 1
            fi
            rollback
            RR=@?
            [ "@RR" = "0" ] && RECOVERED=rollback
            return @RR
        }

        # 返回 0 成功 / 1 失败 / 2 距上次回滚太近 跳过
        # 回滚 = 卸掉 /data 里的更新层，界面自动回到系统分区自带的组件
        rollback() {
            LAST=@(cat "@STATE" 2>/dev/null || echo 0)
            case "@LAST" in ''|*[!0-9]*) LAST=0 ;; esac
            NOW=@(date +%s)
            LEFT=@((NOW - LAST))
            if [ "@LEFT" -lt "@GUARD" ]; then
                log "距上次回滚 @LEFT 秒 未满 @GUARD 秒 跳过"
                return 2
            fi
            log "开始回滚到系统预装组件..."
            R=@(pm uninstall miui.systemui.plugin 2>&1)
            RC=@?
            PP=@(pm path miui.systemui.plugin 2>/dev/null | head -n 1)
            case "@PP" in
                *"/data/"*)
                    log "回滚失败 仍在更新层 (exit=@RC): @R @PP"
                    return 1 ;;
            esac
            if [ "@RC" -ne 0 ] && [ -z "@PP" ]; then
                log "没有更新层 无需回滚 已经是预装版 (exit=@RC)"
                return 0
            fi
            @(date +%s) > "@STATE"
            CNT=@(cat "@COUNT_FILE" 2>/dev/null || echo 0)
            echo @((CNT + 1)) > "@COUNT_FILE"
            log "回滚成功 已是预装版: @PP"
            (sleep 3; killall com.android.systemui 2>/dev/null) &
            return 0
        }

        watch_crash() {
            log "崩溃监控已启动 目标: @NAME 大小阈值: @THRESHOLD 字节"
            [ "@PLUGIN" = "1" ] && log "plugin 增强判定已开 崩溃 @FATAL_TH 次 / 日志疯长 / 堆栈占比"
            END=@(( @(date +%s) + DUR ))
            LAST_CNT_SIZE=-1
            LAST_SIZE=-1
            FLOOD=0
            STACK_TICK=0
            while [ @(date +%s) -lt "@END" ]; do
                HIT=""
                _now=@(stat -c%s "@LOG_FILE" 2>/dev/null || echo 0)
                if crash_hit; then
                    HIT="@NAME 崩溃"
                elif [ "@PLUGIN" = "1" ]; then
                    # 1) 累计崩溃次数：界面反复重启也算
                    if [ "@_now" != "@LAST_CNT_SIZE" ]; then
                        _cnt=@(fatal_lines)
                        LAST_CNT_SIZE="@_now"
                        [ "@_cnt" -ge "@FATAL_TH" ] && HIT="界面累计崩溃 @_cnt 次"
                    fi
                    # 2) 日志疯长：黑屏卡死时 PID 不变 只有日志在涨
                    [ "@LAST_SIZE" -lt 0 ] && LAST_SIZE="@_now"
                    _growth=@((_now - LAST_SIZE))
                    if [ "@_growth" -gt "@FLOOD_BYTES" ]; then
                        FLOOD=@((FLOOD + 1))
                    else
                        FLOOD=0
                    fi
                    LAST_SIZE="@_now"
                    [ -z "@HIT" ] && [ "@FLOOD" -ge 2 ] && HIT="日志疯长"
                    # 3) 堆栈占比：StackOverflow 特征 大文件扫起来慢 5 秒查一次
                    STACK_TICK=@((STACK_TICK + 1))
                    if [ -z "@HIT" ] && [ @((STACK_TICK % 5)) -eq 0 ] && stack_flood; then
                        HIT="堆栈占满"
                    fi
                fi
                if [ -n "@HIT" ]; then
                    if [ -n "@RAPK" ] && [ -f "@RAPK" ]; then
                        log "检测到 @HIT 先停日志再装回救砖组件"
                    else
                        log "检测到 @HIT 先停日志再回滚"
                    fi
                    # 先落一个占位结果：主循环见 RESULT_FILE 非 no_crash 就不再按 PID 重抓，
                    # 否则 recover 里 killall SystemUI 引起的 PID 变化会让它误重抓、灌进装包流水。
                    # 真正结果在 recover 完成后覆盖。
                    echo recovering > "@RESULT_FILE"
                    # 从 LPIDF 读当前 pid：PID 变化重抓后 LPID 变量已更新，但 watch_crash
                    # 是独立子进程 看不到主 shell 的变量，读文件才拿得到最新那一路
                    kill "@(cat "@LPIDF" 2>/dev/null)" 2>/dev/null
                    log "日志抓取已停止 开始恢复"
                    recover
                    RR=@?
                    case "@RR" in
                        0) [ "@RECOVERED" = "rescue" ] && RESULT=rescued || RESULT=rolled_back ;;
                        1) RESULT=rollback_failed ;;
                        2) RESULT=crash ;;
                    esac
                    echo "@RESULT" > "@RESULT_FILE"
                    log "恢复流程结束 日志不再抓取"
                    return 0
                fi
                sleep 1
            done
            log "监控时间到期"
        }

        LOG_FILE="@OUT"
        log "目标应用: @NAME"
        if [ "@ROLLBACK" = "1" ]; then
            if [ -n "@RAPK" ] && [ -f "@RAPK" ]; then
                log "崩溃后装回救砖组件: @RAPK"
            else
                log "崩溃后回滚到系统预装组件"
            fi
        else
            log "未开启自动回滚 只抓日志"
        fi

        echo no_crash > "@RESULT_FILE"
        # 装包前先清一次 crash 缓冲：上一轮留下的旧崩溃不能算进这次的结果
        logcat -c -b crash 2>/dev/null

        if [ -n "@TARGET_APK" ] && [ -f "@TARGET_APK" ]; then
            install_apk "@TARGET_APK" "安装待测apk"
            RC=@?
        else
            log "没有待测apk 跳过安装"
        fi

        # 装完先静 2 秒再开抓：安装这一段系统在清旧数据 dexopt 拉起新进程
        # 早开一秒 文件前几百行就全是装包流水 真崩溃被埋在里面翻不出来
        # 这 2 秒内真崩了也没关系 还躺在缓冲里 开抓时一起落盘
        log "等待 2 秒后开始抓取"
        sleep 2

        OLD=@(pidof "@PKG" 2>/dev/null)
        if [ -n "@OLD" ]; then
            log "当前PID: @OLD"
        else
            log "当前PID: 无（未运行）"
        fi

        # 起第一路 logcat（start_logcat 复用同一 OUT，pid 写 LPIDF）
        # 只读 crash 缓冲：FATAL EXCEPTION 与 native tombstone 都在这里
        # events 缓冲全是 system_server 的装包事件 跟崩溃无关 之前那些安装日志就是从这来的
        start_logcat
        log "开始抓 @DUR 秒"

        # 强杀主脚本时 trap 也要清掉当前 logcat（从 LPIDF 读，重抓后仍是最新一路）
        trap 'kill @(cat "@LPIDF" 2>/dev/null) 2>/dev/null; [ -n "@MON" ] && kill @MON 2>/dev/null; rm -f "@LPIDF"; [ "@(cat "@PIDF" 2>/dev/null)" = "@@" ] && rm -f "@PIDF"; exit 0' TERM INT

        MON=""
        if [ "@ROLLBACK" = "1" ]; then
            watch_crash &
            MON=@!
        else
            log "没有开启自动回滚 跳过崩溃监控"
        fi

        # 抓取主循环：按秒计满 DUR。期间目标进程 PID 变化（组件崩溃导致界面重启）
        # 就复用同一个 OUT 重抓一路 logcat——先杀旧的避免两路同时写同一文件。
        # watch_crash 命中后会把 RESULT_FILE 改成非 no_crash 并停日志，这时不再重抓。
        _T=0
        _LAST_PID="@OLD"
        while [ "@_T" -lt "@DUR" ]; do
            sleep 1
            _T=@((_T + 1))
            _res=@(cat "@RESULT_FILE" 2>/dev/null)
            [ "@_res" != "no_crash" ] && break
            _cur=@(pidof "@PKG" 2>/dev/null | awk '{print @1}')
            if [ -n "@_cur" ] && [ "@_cur" != "@_LAST_PID" ]; then
                log "目标PID变化 @_LAST_PID -> @_cur 复用同一日志重抓"
                _LAST_PID="@_cur"
                start_logcat
            fi
        done

        kill "@(cat "@LPIDF" 2>/dev/null)" 2>/dev/null
        if [ -n "@MON" ]; then kill "@MON" 2>/dev/null; fi
        sleep 1
        kill -9 "@(cat "@LPIDF" 2>/dev/null)" 2>/dev/null
        if [ -n "@MON" ]; then kill -9 "@MON" 2>/dev/null; fi
        rm -f "@LPIDF"

        NEW=@(pidof "@PKG" 2>/dev/null)
        if [ -n "@NEW" ]; then
            log "结束PID: @NEW"
        else
            log "结束PID: 无（未运行）"
        fi

        SIZE=@(stat -c%s "@OUT" 2>/dev/null || echo 0)
        log "抓取完成 大小: @((SIZE / 1024))KB"
        if [ "@SIZE" -eq 0 ]; then
            rm -f "@OUT"
            log "日志为0字节 已删除"
        fi

        CNT=@(cat "@COUNT_FILE" 2>/dev/null || echo 0)
        log "累计回滚次数: @CNT"
        RESULT=@(cat "@RESULT_FILE" 2>/dev/null || echo no_crash)
        log "结果: @RESULT"
        # 只删自己的 pid 文件：提前结束时新一轮可能已经写进去了
        [ "@(cat "@PIDF" 2>/dev/null)" = "@@" ] && rm -f "@PIDF"
        rm -f "@SELF"
        exit 0
    """.trimIndent().replace("@", "$")

    data class Session(
        val pkg: String,
        val seconds: Int,
        val file: String,
        val runFile: String = Logcat.runLog(),
        val startedAt: Long = System.currentTimeMillis(),
    )

    /** 待测 apk 进缓存的结果 */
    sealed interface StageResult {
        data class Ok(val path: String) : StageResult
        data class Fail(val reason: String) : StageResult
    }

    /** 起测试的结果：要么拿到会话，要么带一句能直接显示的原因 */
    sealed interface StartResult {
        data class Ok(val session: Session) : StartResult
        data class Fail(val reason: String) : StartResult
    }

    /**
     * 起一次测试
     *
     * 先探一次日志目录：写不进去就当场返回原因，不让脚本在后台静默跑一趟空的。
     *
     * @param targetApk 待测 apk 的 cache 副本 空则跳过安装
     * @param autoRollback 崩溃后自动恢复：有 [rescueApk] 就装回去，没有就卸更新层回预装版
     * @param rescueApk 组件救砖包路径 空 = 回滚到系统预装版
     * @param dir 设置里的日志目录 抓到的 crash 日志写这里
     * @param pluginMode 待测包是 miui.systemui.plugin：额外开崩溃次数 / 日志疯长 / 堆栈占比三路判定
     * @param fatalThreshold plugin 模式下界面累计崩几次触发回滚
     */
    suspend fun start(
        pkg: String,
        seconds: Int,
        sizeLimitKb: Int,
        targetApk: String,
        autoRollback: Boolean,
        rescueApk: String,
        pluginMode: Boolean,
        fatalThreshold: Int,
        dir: String,
    ): StartResult = withContext(Dispatchers.IO) {
        // 和 stop 串行：手动停止还没收完尾就点开始 会互相踩 PID 文件
        lifecycle.withLock {
            // 目录空着就不跑：兜底到隐藏目录 只会在用户不知道的地方堆一堆日志
            if (dir.isBlank()) return@withContext StartResult.Fail(t("未指定日志目录", "No log directory set"))
            val target = dir
            val SCRIPT = scriptFile()
            val PID_FILE = pidFile()
            val LPID_FILE = logcatPidFile()
            val RUN_LOG = runLog()
            if (SCRIPT.isBlank() || PID_FILE.isBlank()) {
                return@withContext StartResult.Fail(t("应用私有目录不可用", "App-private storage is unavailable"))
            }

            // 日志目录探针：logcat -f 写不进去不会报错 只会整轮 0 字节
            val probe = Root.exec(
                "mkdir -p ${Root.q(target)} 2>/dev/null; " +
                    ": > ${Root.q("$target/.hm_probe")} 2>/dev/null && echo PROBE_OK; " +
                    "rm -f ${Root.q("$target/.hm_probe")} 2>/dev/null",
            )
            if (!probe.contains("PROBE_OK")) {
                return@withContext StartResult.Fail(t("日志目录不可写 $target", "Log directory is not writable: $target"))
            }

            val file = "$target/logcat_${safeName(pkg)}_${stamp()}.log"
            val b64 = Base64.encodeToString(SCRIPT_BODY.toByteArray(), Base64.NO_WRAP)
            val cmd = buildString {
                append("mkdir -p ${Root.q(target)}; ")
                // 上一轮的脚本改成一跑一个文件名 旧文件删掉 不影响已经在跑的 sh
                append("rm -f ${Root.q(cacheDir())}/*.sh 2>/dev/null; ")
                append("echo '$b64' | base64 -d > $SCRIPT 2>/dev/null; ")
                append("chmod 755 $SCRIPT; ")
                // 上一轮没停干净的进程先收掉 不然两份 logcat 一起写
                append("p=\$(cat $PID_FILE 2>/dev/null); ")
                append("[ -n \"\$p\" ] && kill -9 \"\$p\" 2>/dev/null; ")
                // 主脚本被强杀、trap 没跑成时 logcat 会成孤儿一直写（设备上见过跑半小时不停）
                append("lp=\$(cat $LPID_FILE 2>/dev/null); ")
                append("[ -n \"\$lp\" ] && kill -9 \"\$lp\" 2>/dev/null; ")
                append("if command -v pgrep >/dev/null 2>&1; then ")
                append("for q in \$(pgrep -f 'sui_test_.*\\.sh' 2>/dev/null); do ")
                append("[ \"\$q\" != \"\$\$\" ] && kill -9 \"\$q\" 2>/dev/null; done; fi; ")
                append("rm -f $PID_FILE $LPID_FILE; ")
                append("if command -v setsid >/dev/null 2>&1; then ")
                append("(setsid sh $SCRIPT ${Root.q(file)} ${Root.q(RUN_LOG)} $PID_FILE ")
                append("${Root.q(pkg)} $seconds ")
                append("${Root.q(targetApk)} ${if (autoRollback) 1 else 0} ")
                append("${sizeLimitKb * 1024} ")
                append("${if (pluginMode) 1 else 0} ")
                append("${fatalThreshold.coerceAtLeast(1)} ")
                append("${Root.q(rescueApk)} ")
                append("$LPID_FILE ")
                append(">/dev/null 2>&1 &); ")
                append("else ")
                append("(nohup sh $SCRIPT ${Root.q(file)} ${Root.q(RUN_LOG)} $PID_FILE ")
                append("${Root.q(pkg)} $seconds ")
                append("${Root.q(targetApk)} ${if (autoRollback) 1 else 0} ")
                append("${sizeLimitKb * 1024} ")
                append("${if (pluginMode) 1 else 0} ")
                append("${fatalThreshold.coerceAtLeast(1)} ")
                append("${Root.q(rescueApk)} ")
                append("$LPID_FILE ")
                append(">/dev/null 2>&1 &); ")
                append("fi; ")
                // 等脚本把 pid 写出来再读：解码 + chmod + 起 sh 在系统忙时要好几秒，
                // 固定 0.4 秒会读空，误报成「没有 root 授权」
                append("i=0; while [ ! -s $PID_FILE ] && [ \$i -lt 25 ]; do sleep 0.2; i=\$((i+1)); done; ")
                append("cat $PID_FILE 2>/dev/null")
            }
            val pid = Root.exec(cmd).trim().lines().lastOrNull()?.trim().orEmpty()
            AppLog.i("测试", "启动 $pkg 抓${seconds}s 日志")
            AppLog.d(
                "测试",
                "大小判定${sizeLimitKb}KB -> $file pid=$pid 待测=$targetApk " +
                    "自动回滚=${if (autoRollback) "开" else "关"} " +
                    "救砖=${rescueApk.ifBlank { "(回滚系统版)" }}",
            )
            if (pid.toIntOrNull() == null) {
                // 分开报：授权没了和脚本自己没起来是两回事，别都甩「检查 root」
                val rootNow = Root.exec("id -u").trim() == "0"
                return@withContext StartResult.Fail(
                    if (!rootNow) {
                        t("没有 root 权限 请重新授权", "Root access lost — grant it again")
                    } else {
                        t("脚本没有起来 检查 root 授权", "The script didn't start — check the root grant")
                    },
                )
            }
            resetAppLogSync()
            StartResult.Ok(Session(pkg = pkg, seconds = seconds, file = file))
        }
    }

    /** 结束当前测试：先 TERM 让脚本自己收掉 logcat 子进程 不行再 -9 */
    suspend fun stop(): Boolean = withContext(Dispatchers.IO) {
        // 和 start 串行：否则 stop 慢半拍会把新一轮的 PID 文件删掉 新一轮立刻“结束”
        lifecycle.withLock {
            val PID_FILE = pidFile()
            val LPID_FILE = logcatPidFile()
            val pid = Root.exec("cat $PID_FILE 2>/dev/null").trim()
            if (pid.isBlank()) {
                // 主脚本不在了也要清残留 logcat（它可能成孤儿还在写）
                Root.exec("lp=\$(cat $LPID_FILE 2>/dev/null); [ -n \"\$lp\" ] && kill -9 \"\$lp\" 2>/dev/null; rm -f $LPID_FILE")
                pruneStage()
                return@withContext false
            }
            Root.exec(
                // 先掐 logcat：主脚本若已被 SIGKILL trap 不会跑，这里兜底清孤儿
                "lp=\$(cat $LPID_FILE 2>/dev/null); [ -n \"\$lp\" ] && kill -9 \"\$lp\" 2>/dev/null; rm -f $LPID_FILE; " +
                    "kill $pid 2>/dev/null; sleep 0.4; kill -9 $pid 2>/dev/null; " +
                    // 文件里还是自己那个 pid 才删 新一轮已经写进去的话不能动
                    "[ \"\$(cat $PID_FILE 2>/dev/null)\" = \"$pid\" ] && rm -f $PID_FILE",
            )
            AppLog.i("测试", "已停止（pid=$pid）")
            // 脚本收尾时还会补几行 手动停止也要把它抄全
            runSynced = drainToAppLog(runLog(), runSynced, "脚本", "运行流水")
            // 副本保留给下次复用，只在超限时修剪
            pruneStage()
            true
        }
    }

    /**
     * 把待测 apk 复制到 cache/stage 再交给脚本
     *
     * 原位置不动、原文件不删。`pm install <路径>` 是 system_server 自己 fopen，
     * 读 /storage/emulated/0 下的 fuse 文件会被 SELinux 拒；复制到 cache 后由
     * root shell 用 `pm install -S` 从 stdin 喂给 pm。
     *
     * 副本装完**不删**：同大小且内容一致时直接复用，省一次上百兆的复制；
     * 目录超过 [CacheConfig] 里设的上限才修剪，只留最新那一份。
     *
     * 复制前先看剩余空间：空间不够时明确说还差多少，而不是丢一句「读不出来」。
     */
    suspend fun stageTarget(src: String): StageResult = withContext(Dispatchers.IO) {
        val ctx = app ?: return@withContext StageResult.Fail(t("应用私有目录不可用", "App-private storage is unavailable"))
        if (src.isBlank()) return@withContext StageResult.Fail(t("还没有选待测apk", "No test apk picked yet"))
        val dir = java.io.File(ctx.cacheDir, STAGE_DIR).apply { mkdirs() }
        val name = src.substringAfterLast('/').ifBlank { "target.apk" }
        val dst = java.io.File(dir, name)
        val tmp = java.io.File(dir, "$name.part")

        val srcSize = Root.exec("stat -c%s ${Root.q(src)} 2>/dev/null")
            .trim().toLongOrNull() ?: 0L
        if (srcSize <= 0L) {
            AppLog.e("测试", "待测apk读不到 $src")
            return@withContext StageResult.Fail(t("待测apk读不到 检查文件是否还在", "Test apk can't be read — check the file is still there"))
        }

        // 上一轮留下的同一份直接复用：先比大小 再比内容
        if (dst.isFile && dst.length() == srcSize) {
            val same = Root.exec(
                "cmp -s ${Root.q(src)} ${Root.q(dst.absolutePath)} && echo SAME",
            ).contains("SAME")
            if (same) {
                AppLog.d("测试", "待测apk复用缓存副本 ${dst.name} ${srcSize / 1024 / 1024}MB")
                pruneStage(dst)
                return@withContext StageResult.Ok(dst.absolutePath)
            }
        }

        // 复制前看空间：cache 分区放不下就别白复制一趟
        val free = runCatching { dir.usableSpace }.getOrDefault(0L)
        if (free in 1 until (srcSize + srcSize / 10)) {
            val need = Module.fmtSize(srcSize - free)
            AppLog.e("测试", "缓存空间不足 需要${Module.fmtSize(srcSize)} 可用${Module.fmtSize(free)}")
            return@withContext StageResult.Fail(t("存储空间不足 还差 $need", "Not enough storage — short by $need"))
        }

        dst.delete()
        tmp.delete()
        val uid = android.os.Process.myUid()
        // root 读 /storage 比 system_server 稳 复制完把归属改回 App
        val out = Root.exec(
            "cp -f ${Root.q(src)} ${Root.q(tmp.absolutePath)} 2>&1; " +
                "chown $uid:$uid ${Root.q(tmp.absolutePath)} 2>/dev/null; " +
                "chmod 600 ${Root.q(tmp.absolutePath)} 2>/dev/null; " +
                "stat -c%s ${Root.q(tmp.absolutePath)} 2>/dev/null",
        )
        val got = out.lineSequence().mapNotNull { it.trim().toLongOrNull() }.lastOrNull() ?: 0L
        if (got != srcSize) {
            AppLog.e("测试", "待测apk复制到缓存失败 期望${srcSize}B 实际${got}B\n$out")
            tmp.delete()
            return@withContext StageResult.Fail(t("复制到缓存失败 再试一次", "Copy to cache failed — try again"))
        }
        if (dst.exists()) dst.delete()
        if (!tmp.renameTo(dst)) {
            runCatching {
                tmp.inputStream().use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
            }
            tmp.delete()
        }
        if (!dst.isFile || dst.length() != srcSize) {
            AppLog.e("测试", "待测apk缓存副本落盘失败 ${dst.absolutePath}")
            dst.delete()
            return@withContext StageResult.Fail(t("缓存副本落盘失败", "Writing the cached copy failed"))
        }
        pruneStage(dst)
        AppLog.d("测试", "待测apk已复制到缓存 ${dst.name} ${srcSize / 1024 / 1024}MB 原路径不动")
        StageResult.Ok(dst.absolutePath)
    }

    /**
     * 修剪待测副本目录
     *
     * 平时一份都不删（下次同内容直接复用，省一次上百兆复制）；
     * 只有整个目录超过设定上限时，才把除「最新那份」以外的全清掉。
     * [keep] 传刚复制的副本，保证它一定留下；不传就按修改时间取最新的。
     */
    fun pruneStage(keep: java.io.File? = null) {
        runCatching {
            val dir = stageDir() ?: return
            val files = dir.listFiles()
                ?.filter { it.isFile }
                ?.sortedByDescending { it.lastModified() }
                ?: return
            if (files.isEmpty()) return
            val total = files.sumOf { it.length() }
            // 0 = 无限制 不用修剪
            if (CacheConfig.limit <= 0L || total <= CacheConfig.limit) return
            val newest = keep?.takeIf { it.isFile } ?: files.first()
            AppLog.d(
                "测试",
                "缓存目录 ${total / 1024 / 1024}MB 超过上限 只保留 ${newest.name}",
            )
            files.forEach { f -> if (f.absolutePath != newest.absolutePath) f.delete() }
        }
    }

    /** 缓存目录里的 apk 按修改时间从新到旧 */
    fun stageFiles(): List<java.io.File> =
        stageDir()?.listFiles()?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    /** 缓存当前占用 */
    fun stageTotal(): Long = stageFiles().sumOf { it.length() }

    /** 删掉指定文件 返回释放的字节数 */
    fun deleteStage(targets: Collection<java.io.File>): Long {
        var freed = 0L
        var n = 0
        targets.forEach { f ->
            val len = f.length()
            if (runCatching { f.delete() }.getOrDefault(false)) {
                freed += len
                n++
            }
        }
        if (freed > 0) AppLog.i("缓存", "删除 $n 个缓存副本 释放 ${Module.fmtSize(freed)}")
        return freed
    }

    /** 脚本累计救砖次数（每次成功 +1 写在 files/test/rescue_count） */
    suspend fun rescuedCount(): Int = withContext(Dispatchers.IO) {
        val f = runLog().substringBeforeLast('/') + "/rescue_count"
        Root.exec("cat ${Root.q(f)} 2>/dev/null").trim().toIntOrNull() ?: 0
    }

    /** 覆写 App 侧救砖次数（同步时把两侧拉齐到基准值） */
    suspend fun setRescuedCount(n: Int): Boolean = withContext(Dispatchers.IO) {
        val f = runLog().substringBeforeLast('/') + "/rescue_count"
        Root.exec("mkdir -p ${Root.q(f.substringBeforeLast('/'))} && echo $n > ${Root.q(f)}")
        Root.exec("cat ${Root.q(f)} 2>/dev/null").trim() == n.toString()
    }

    /**
     * 测试结束时把两侧救砖次数拉齐。
     *
     * 脚本在救砖成功时已经给 App 侧 rescue_count +1，这里读到的 appCount 已含本次。
     * 模块侧 PROTECT_COUNT 由模块守护维护、清应用数据不会归零，但这次 App 测试救的砖
     * 模块没记上，所以要给它补 +1；再取两者较大值当基准，写回两侧。
     *   base = max(appCount, moduleCount + 1)
     * 这样两侧原本相等时结果正好 +1，清数据后 App 归零也能靠模块侧兜住。
     * 返回拉齐后的基准值（供界面显示）。
     */
    suspend fun syncRescuedCount(): Int = withContext(Dispatchers.IO) {
        val appCount = rescuedCount()
        val moduleCount = Module.readConf()["PROTECT_COUNT"]?.toIntOrNull() ?: 0
        val base = maxOf(appCount, moduleCount + 1)
        if (appCount != base) setRescuedCount(base)
        if (moduleCount != base) runCatching { Module.setConf("PROTECT_COUNT", base.toString()) }
        base
    }

    /** 文件在不在 —— 走 root 判断，应用自己没存储权限时也能看外部路径 */
    suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        if (path.isBlank()) return@withContext false
        Root.exec("[ -f ${Root.q(path)} ] && echo 1").contains("1")
    }

    /** 还活着就返回 pid */
    suspend fun runningPid(): String? = withContext(Dispatchers.IO) {
        val PID_FILE = pidFile()
        val out = Root.exec(
            "p=\$(cat $PID_FILE 2>/dev/null); " +
                "[ -n \"\$p\" ] && kill -0 \"\$p\" 2>/dev/null && echo \"\$p\"",
        )
        out.trim().ifBlank { null }
    }

    /** 一次拿齐运行状态 / 抓到的日志大小 / 运行日志尾部 少跑两趟 su */
    data class Poll(val running: Boolean, val size: Long, val text: String)

    /** 已经抄进应用日志的字节数：只抄脚本自己的流水，抓到的 logcat 不重复抄 */
    private var runSynced = 0L

    /** 新一轮测试从零开始抄 免得把上一轮的尾巴再写一遍 */
    fun resetAppLogSync() {
        runSynced = 0L
    }

    /**
     * logcat 抓下来的行：`08-12 12:34:56.789  1234  5678 E AndroidRuntime: ...`
     *
     * 这类行只应该待日志文件里，不能进运行流水——崩一次几百行，
     * 界面上的进度会被冲得一点不剩。
     */
    private val CAPTURED_LINE = Regex("""^\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d{3}\s+\d+\s+\d+""")

    /**
     * 读日志文件本身的尾部若干行
     *
     * 和 [poll] 不是一回事：poll 取的是脚本运行流水（步骤输出），
     * 这个才是 logcat 抓下来的原文。走 root 是因为日志目录在
     * /data/adb 或 /sdcard 下，App 进程直接读会被 SELinux 挡掉。
     */
    suspend fun readTail(file: String, lines: Int): String = withContext(Dispatchers.IO) {
        if (file.isBlank()) return@withContext ""
        val n = lines.coerceIn(1, MAX_TAIL_LINES)
        runCatching { Root.exec("tail -n $n ${Root.q(file)} 2>/dev/null") }.getOrDefault("")
    }

    /** 整份日志原文，给 HTTP 下载用 */
    suspend fun readFile(file: String): String = withContext(Dispatchers.IO) {
        if (file.isBlank()) return@withContext ""
        runCatching { Root.exec("cat ${Root.q(file)} 2>/dev/null") }.getOrDefault("")
    }

    /** get_log 单次最多回多少行：再长客户端也读不完，整份走 HTTP 下载 */
    const val MAX_TAIL_LINES = 5000

    suspend fun poll(file: String, lines: Int = 300): Poll = withContext(Dispatchers.IO) {
        if (file.isBlank()) return@withContext Poll(false, 0L, "")
        // 这两个文件都在 App 私有目录：脚本以 root 身份写，App 自己直接读，
        // 不再每条轮询都进 libsu 队列（否则业务命令一多，日志块就停更）
        val pid = java.io.File(pidFile())
        val log = java.io.File(runLog())
        val text = tailLines(log, lines)
        // 停止判定不能只看 pid：pid 文件可能被外力删掉 而脚本其实还在跑
        // 所以按「结果行 / pid / 日志新鲜度」三者一起判：
        //   有「结果:」= 正常收尾
        //   pid 在 = 认为还在跑（但日志 150 秒没动静 说明脚本已经死了）
        //   pid 没了 = 给 15 秒宽限 期间日志还在长就继续当运行中
        val hasResult = text.contains("结果:")
        val now = System.currentTimeMillis()
        val age = if (log.exists()) now - log.lastModified() else 0L
        val alive = age < RUN_IDLE_MS && (pid.exists() || age < RUN_GRACE_MS)
        val p = Poll(
            running = !hasResult && alive,
            size = java.io.File(file).let { if (it.exists()) it.length() else 0L },
            // 万一 logcat 的 stderr 漏进流水 也在这里挡掉 界面上只留步骤输出
            text = text.lineSequence()
                .filterNot { CAPTURED_LINE.containsMatchIn(it.trimStart()) }
                .joinToString("\n"),
        )
        if (log.exists()) runSynced = drainToAppLog(log.path, runSynced, "脚本", "运行流水")
        p
    }

    /**
     * 读文件最后 [n] 行。
     *
     * 从尾部读 32KB，够放下 300 行普通文本；不整份读入，长日志也不会把内存撑起来。
     */
    private fun tailLines(f: java.io.File, n: Int): String {
        if (!f.exists() || f.length() == 0L) return ""
        val len = f.length()
        val start = (len - 32 * 1024).coerceAtLeast(0L)
        val buf = ByteArray((len - start).toInt())
        java.io.RandomAccessFile(f, "r").use { raf ->
            raf.seek(start)
            var off = 0
            while (off < buf.size) {
                val r = raf.read(buf, off, buf.size - off)
                if (r < 0) break
                off += r
            }
        }
        val all = String(buf, Charsets.UTF_8).lines()
        return if (all.size <= n) String(buf, Charsets.UTF_8) else all.takeLast(n).joinToString("\n")
    }

    /**
     * 把文件里还没抄过的部分追加到应用日志
     *
     * 文件在 App 私有目录，直接读；按字节记位置，文件被脚本重写（变小）时从头再来。
     */
    private fun drainToAppLog(path: String, offset: Long, tag: String, label: String): Long {
        if (path.isBlank()) return offset
        val f = java.io.File(path)
        if (!f.exists()) return offset
        val size = f.length()
        val from = offset.coerceAtLeast(0L)
        if (size < from) {
            // 文件被截断重写过 整份重抄
            return drainToAppLog(path, 0L, tag, label)
        }
        if (size == from) return offset
        // 单次最多抄 8KB：抓到的 logcat 可能一次冒出几十 KB，全塞进 app.log 会把它撑爆
        val max = 8 * 1024
        val start = if (size - from > max) size - max else from
        val buf = ByteArray((size - start).toInt())
        java.io.RandomAccessFile(f, "r").use { raf ->
            raf.seek(start)
            raf.readFully(buf)
        }
        val body = String(buf, Charsets.UTF_8)
        val omitted = if (start > from) "…前 ${size - from - buf.size} 字节省略…\n" else ""
        // 抄进来的 SystemUI 日志原文是排查细节 调试档才写 正常档只留操作流水
        AppLog.d(tag, "$label +${size - from} 字节\n$omitted${body.trimEnd()}")
        return size
    }

    suspend fun sizeOf(file: String): Long = withContext(Dispatchers.IO) {
        if (file.isBlank()) return@withContext 0L
        Root.exec("stat -c%s ${Root.q(file)} 2>/dev/null").trim().toLongOrNull() ?: 0L
    }

    /** 包名里可能出现 : 这种子进程后缀 文件名里得换掉 */
    private fun safeName(pkg: String): String =
        pkg.ifBlank { "all" }.replace(':', '_').replace('/', '_').replace(' ', '_')

    private fun stamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
}

/**
 * 主页的测试配置：目标包名 / 等待时长 / 抓取时长 / 自动替换 / 两份 apk
 *
 * 只存在 App 自己这边 不写进模块的 settings.conf
 * 模块脚本跑的是救砖守护 主页跑的是自己这份测试脚本 两边互不干扰
 *
 * 注意目标包名和救砖 / 待测 apk 的包名没有关系：
 * 测的可能是插件 崩溃日志会落在宿主进程的包名里 所以这里允许随便填
 */
object LogConfig {

    /** 主页测试始终自动恢复：开关已移除，不再持久化；MCP 仍可按会话单独关掉 */
    var autoReplace by mutableStateOf(true)

    /**
     * 两份 apk 的路径
     *
     * 待测：用户选的那份原文件，一个字节都不复制，root 直接装
     * 救砖：files/rescueapk/ 下的私有副本，选完即就位，之后只认这份
     */
    var rescuePath by mutableStateOf("")
    var rescueSize by mutableStateOf(0L)
    var targetPath by mutableStateOf("")

    /** 待测 apk 自己的包名 用来判断是不是 miui.systemui.plugin */
    var targetPkg by mutableStateOf("")

    /** 组件救砖包：崩溃后优先装它；空 = 回滚到系统预装版 */
    var componentRescue by mutableStateOf("")
    var seconds by mutableIntStateOf(Logcat.DEFAULT_SECONDS)

    /** 日志大小判定阈值（KB） 0 = 关闭 只按包名判定 */
    var sizeLimitKb by mutableIntStateOf(Logcat.DEFAULT_SIZE_KB)

    private const val PREFS = "log_config"

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        seconds = p.getInt("seconds", Logcat.DEFAULT_SECONDS)
            .coerceIn(Logcat.MIN_SECONDS, Logcat.MAX_SECONDS)
        sizeLimitKb = p.getInt("size_kb", Logcat.DEFAULT_SIZE_KB)
            .coerceIn(Logcat.MIN_SIZE_KB, Logcat.MAX_SIZE_KB)
        // 旧的 auto_replace 键不再读：开关已移除，始终开启
        rescuePath = p.getString("rescue_path", "").orEmpty()
        rescueSize = p.getLong("rescue_size", 0L)
        targetPath = p.getString("target_path", "").orEmpty()
        targetPkg = p.getString("target_pkg", "").orEmpty()
        componentRescue = p.getString("component_rescue", "").orEmpty()
    }

    fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            putInt("seconds", seconds)
            putInt("size_kb", sizeLimitKb)
            putString("rescue_path", rescuePath)
            putLong("rescue_size", rescueSize)
            putString("target_path", targetPath)
            putString("target_pkg", targetPkg)
            putString("component_rescue", componentRescue)
        }.apply()
    }
}

/**
 * 缓存副本的上限
 *
 * 设置页「缓存大小」调的就是这个值：目录超过它才修剪，只留最新那份 APK。
 */
object CacheConfig {
    const val MIN = 50L * 1024 * 1024
    const val MAX = 2L * 1024 * 1024 * 1024
    const val DEFAULT = 100L * 1024 * 1024

    /** 0 = 不限制：修剪时直接放行 目录里的副本一直留着 */
    const val UNLIMITED = 0L

    private const val PREFS = "cache_config"

    var limit by mutableStateOf(DEFAULT)
        private set

    fun load(context: Context) {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong("limit", DEFAULT)
        limit = normalize(raw)
    }

    fun set(context: Context, value: Long) {
        limit = normalize(value)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putLong("limit", limit).apply()
    }

    /** 0 原样保留成「无限制」 其余钳到可用区间 */
    private fun normalize(value: Long): Long =
        if (value <= 0L) UNLIMITED else value.coerceIn(MIN, MAX)
}

/**
 * 上一轮测试的结论
 *
 * SystemUI 反复重启时看不见界面，救砖到底成没成只能事后再看。
 * 这里只存一行结论，进主页时挂在状态卡下面。
 */
object LastRun {
    private const val PREFS = "last_run"

    var at by mutableStateOf(0L)
        private set
    var result by mutableStateOf("")
        private set
    var pkg by mutableStateOf("")
        private set

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        at = p.getLong("at", 0L)
        result = p.getString("result", "").orEmpty()
        pkg = p.getString("pkg", "").orEmpty()
    }

    fun save(context: Context, pkg: String, result: String) {
        at = System.currentTimeMillis()
        this.pkg = pkg
        this.result = result
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("at", at)
            .putString("result", result)
            .putString("pkg", pkg)
            .apply()
    }

    /** 结论的时间 只到分钟 */
    fun timeText(): String = if (at <= 0L) "" else
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(at))

    /** 结论翻成一句人话（现取现译 语言一换立即跟着换） */
    fun text(): String = when (result) {
        "rescued" -> t("已自动救砖", "Rescued automatically")
        "rolled_back" -> t("已回滚到预装版", "Rolled back to preinstalled")
        "rollback_failed" -> t("回滚失败", "Rollback failed")
        "rescue_failed" -> t("救砖失败", "Rescue failed")
        "crash" -> t("检测到崩溃 未执行救砖", "Crash detected — no rescue")
        "no_crash" -> t("未检测到崩溃", "No crash detected")
        "dir_unwritable" -> t("日志目录不可写", "Log directory is not writable")
        else -> ""
    }
}

/**
 * 主页两份 apk 的存放策略
 *
 * 救砖：从选择器的流直接写进 files/rescueapk/，**保留原文件名**；
 *       每次换包把目录里其它文件清掉，随时只有一份「当前的救砖包」。
 *       测试脚本只认这份副本，用户删了下载目录里的原文件也不影响救砖。
 * 待测：一个字节都不复制。只记下选择器给出的真实路径，开跑时脚本直接装它。
 */
object ApkStore {

    /** 救砖 apk 的私有目录 */
    const val RESCUE_DIR = "rescueapk"

    /** 老版本放副本的地方（files/apk/rescue.apk）换了新目录后要顺手清掉 */
    const val LEGACY_DIR = "apk"

    fun rescueDir(context: Context): java.io.File =
        java.io.File(context.filesDir, RESCUE_DIR).apply { mkdirs() }

    /**
     * 从选择器返回的 uri 直接写进 files/rescueapk/
     *
     * 不再经 files/picked 中转：选择器给的是 content:// 流，读一次直接落到目标目录，
     * 保留原文件名。写临时名再改名，中途失败不会把上一份好的救砖包弄没。
     *
     * @param previousPath 上一份救砖包路径，新包就位后一并清掉
     */
    @Synchronized
    fun installRescueFromUri(
        context: Context,
        uri: android.net.Uri,
        previousPath: String,
    ): java.io.File? = runCatching {
        val dir = rescueDir(context)
        val raw = runCatching {
            context.contentResolver
                .query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull().orEmpty()
        val name = sanitizeName(raw.ifBlank { "rescue.apk" })
        val dst = java.io.File(dir, name)
        val tmp = java.io.File(dir, "$name.part")

        tmp.delete()
        val input = context.contentResolver.openInputStream(uri) ?: return@runCatching null
        input.use { src -> tmp.outputStream().use { src.copyTo(it) } }
        if (tmp.length() <= 0L) {
            tmp.delete()
            return@runCatching null
        }

        if (dst.exists()) dst.delete()
        if (!tmp.renameTo(dst)) {
            tmp.inputStream().use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
            tmp.delete()
        }

        // 只写入，不清理：用户可能在确认弹窗里点取消，旧包得原样留着
        dst
    }.getOrNull()

    /**
     * 确认使用新包：把同目录残留和上一份清掉
     *
     * 取消选择时不调用，旧包和配置都保持原样。
     */
    @Synchronized
    fun commitRescue(context: Context, keep: java.io.File, previousPath: String) {
        val dir = rescueDir(context)
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.absolutePath != keep.absolutePath) f.delete()
        }
        val prev = java.io.File(previousPath)
        if (previousPath.isNotBlank() && previousPath != keep.absolutePath &&
            prev.isFile && isPrivate(context, prev)
        ) {
            prev.delete()
        }
    }

    /**
     * 把救砖包收敛到 files/rescueapk/ 下的唯一一份
     *
     * 待测可以靠 su 直接读原文件，救砖不行：用户随时可能把下载目录清掉，
     * 真崩了却找不到包就等于没有救砖。所以救砖只认私有副本，原文件仅作来源。
     *
     * 三种历史情况都在这里收口：
     * - 指向私有目录且文件还在 → 清掉同目录其它旧包，顺手同步大小
     * - 指向私有目录但文件没了 → 清空配置，让用户重选
     * - 指向外部原文件（旧版本留下的配置）→ 复制进私有目录并改指向副本，原文件不动
     *
     * @return 配置里是否有一份可用的救砖包
     */
    @Synchronized
    fun ensureRescue(context: Context): Boolean {
        if (LogConfig.rescuePath.isBlank()) return false
        val dir = rescueDir(context)
        val file = java.io.File(LogConfig.rescuePath)

        // 已经在私有目录里：只留这一份，其余都是换包时没清干净的残留
        if (isInDir(dir, file)) {
            if (!file.isFile || file.length() <= 0L) {
                clear(context)
                return false
            }
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.absolutePath != file.absolutePath) f.delete()
            }
            if (LogConfig.rescueSize != file.length()) {
                LogConfig.rescueSize = file.length()
                LogConfig.save(context)
            }
            return true
        }

        // 旧配置直接指向用户原文件：复制一份进私有目录，之后只认副本
        if (!file.isFile || file.length() <= 0L) {
            clear(context)
            return false
        }
        val dst = java.io.File(dir, sanitizeName(file.name))
        val tmp = java.io.File(dir, "${dst.name}.part")
        tmp.delete()

        // 先按普通文件读，权限不够再交给 root 复制（root 写出来的归属要改回 App）
        val direct = runCatching {
            file.inputStream().use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
            tmp.length() == file.length()
        }.getOrDefault(false)
        if (!direct) {
            tmp.delete()
            val uid = android.os.Process.myUid()
            Root.exec(
                "cp -f ${Root.q(file.absolutePath)} ${Root.q(tmp.absolutePath)} && " +
                    "chown $uid:$uid ${Root.q(tmp.absolutePath)} && " +
                    "chmod 600 ${Root.q(tmp.absolutePath)}"
            )
        }
        if (!tmp.isFile || tmp.length() != file.length() || tmp.length() <= 0L) {
            tmp.delete()
            clear(context)
            return false
        }

        if (dst.exists()) dst.delete()
        if (!tmp.renameTo(dst)) {
            runCatching {
                tmp.inputStream().use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
            }
            tmp.delete()
        }
        if (!dst.isFile || dst.length() <= 0L) {
            dst.delete()
            clear(context)
            return false
        }

        dir.listFiles()?.forEach { f -> if (f.absolutePath != dst.absolutePath) f.delete() }
        LogConfig.rescuePath = dst.absolutePath
        LogConfig.rescueSize = dst.length()
        LogConfig.save(context)
        return true
    }

    /** 配置里的救砖包作废，界面回到「未选择」 */
    private fun clear(context: Context) {
        LogConfig.rescuePath = ""
        LogConfig.rescueSize = 0L
        LogConfig.save(context)
    }

    /** 判断文件是不是就在救砖目录里（防 .. 之类的路径花招） */
    private fun isInDir(dir: java.io.File, f: java.io.File): Boolean = runCatching {
        f.canonicalPath.startsWith(dir.canonicalPath + java.io.File.separator)
    }.getOrDefault(false)

    /** 文件名里的分隔符换掉 别让配置里那行被截断 */
    private fun sanitizeName(raw: String): String {
        val cleaned = raw.replace('/', '_').replace('\\', '_').replace(' ', '_')
        val tail = Regex("""\.apk\.\d+$""", RegexOption.IGNORE_CASE)
        val base = if (tail.containsMatchIn(cleaned)) tail.replace(cleaned, ".apk") else cleaned
        return if (base.endsWith(".apk", ignoreCase = true)) base else "$base.apk"
    }

    /** 只删自己地盘里的文件 用户手选的路径一律不动 */
    private fun isPrivate(context: Context, f: java.io.File): Boolean {
        val path = f.absolutePath
        return listOfNotNull(
            context.filesDir?.absolutePath,
            context.getExternalFilesDir(null)?.absolutePath,
        ).any { path.startsWith("$it/") }
    }

    /** 比对两份副本是不是同一个文件（按内容算 不看文件名） */
    fun sameContent(a: String, b: String): Boolean = runCatching {
        if (a.isBlank() || b.isBlank()) return@runCatching false
        val fa = java.io.File(a)
        val fb = java.io.File(b)
        if (!fa.isFile || !fb.isFile) return@runCatching false
        if (fa.length() != fb.length()) return@runCatching false
        // apk 动辄上百兆 流式比对别整个读进内存
        java.io.BufferedInputStream(fa.inputStream()).use { ia ->
            java.io.BufferedInputStream(fb.inputStream()).use { ib ->
                val ba = ByteArray(64 * 1024)
                val bb = ByteArray(64 * 1024)
                while (true) {
                    val na = ia.readNBytes(ba, 0, ba.size)
                    val nb = ib.readNBytes(bb, 0, bb.size)
                    if (na != nb) return@runCatching false
                    if (na <= 0) return@runCatching true
                    if (!ba.copyOf(na).contentEquals(bb.copyOf(nb))) return@runCatching false
                }
                @Suppress("UNREACHABLE_CODE")
                false
            }
        }
    }.getOrDefault(false)
}
