package com.xkspeed.HyperMount.ui

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import com.xkspeed.HyperMount.ui.components.sliderTapFraction
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.xkspeed.HyperMount.core.CRASH_LIMIT_MANUAL
import com.xkspeed.HyperMount.core.DaemonService
import com.xkspeed.HyperMount.core.DaemonStatus
import com.xkspeed.HyperMount.core.Module
import com.xkspeed.HyperMount.core.ModuleState
import com.xkspeed.HyperMount.core.WatchStatus
import com.xkspeed.HyperMount.ThemeState
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.component.glass.ScrollPage
import com.xkspeed.HyperMount.ui.components.LiquidSelectHost
import com.xkspeed.HyperMount.ui.components.LiquidSelectPreference
import com.xkspeed.HyperMount.ui.components.SectionCard
import com.xkspeed.HyperMount.ui.ios.AppDialog
import com.xkspeed.HyperMount.ui.ios.AppDialogButton
import com.xkspeed.HyperMount.ui.ios.AppDialogRole
import com.xkspeed.HyperMount.ui.ios.IosGroup
import com.xkspeed.HyperMount.ui.ios.IosMenuRow
import com.xkspeed.HyperMount.ui.ios.IosPage
import com.xkspeed.HyperMount.ui.ios.IosRow
import com.xkspeed.HyperMount.ui.ios.IosSliderRow
import com.xkspeed.HyperMount.ui.ios.IosSwitchRow
import com.xkspeed.HyperMount.ui.components.rememberLiquidSelectState
import com.xkspeed.HyperMount.ui.components.CardSliderPreference
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import kotlin.math.roundToInt
import com.xkspeed.HyperMount.ui.util.stableNavigationBarHeight
import com.xkspeed.HyperMount.ui.util.g2Capsule

/**
 * 守护时长：1 小时到 6 小时连续可拖，最右留一小截是「无限制」
 *
 * 老的「1h / 2h / 自定义 / 无限制」四档取消：中间的分钟数直接拖出来，
 * 锚点只留 2 / 4 / 6 小时和无限制，靠近会被吸过去。
 */
private const val WATCH_MIN_MIN = 60f
private const val WATCH_MAX_MIN = 360f
private const val WATCH_UNLIMITED_MIN = 430f
private val WATCH_NODES = listOf(120f, 240f, 360f, WATCH_UNLIMITED_MIN)

/** 吸附范围（分钟） */
private const val WATCH_SNAP_MIN = 15f

/** 运行模式三档：增强救砖是 LOG_MODE=3，下拉里按「日志 + 救砖」显示
 *  现取现译 语言一换立即跟着换 */
private fun modeLabels(): List<String> = listOf(
    t("完全禁用", "Fully disabled"),
    t("仅日志", "Logs only"),
    t("日志 + 救砖", "Logs + rescue"),
)
private fun modeSummaries(): List<String> = listOf(
    t("不记录日志 也不启动守护", "No logs, no rescue daemon"),
    t("只记录日志 不执行救砖", "Logs only, no automatic rescue"),
    t("音量+ 触发救砖 音量- 取消", "Volume+ triggers rescue, Volume− cancels"),
)

/** 上一次选的时长：存秒数 0 = 无限制 */
private object WatchPrefs {
    private const val NAME = "watch_config"

    fun limit(context: Context): Long =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getLong("limit", 0L)

    fun setLimit(context: Context, value: Long) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit().putLong("limit", value).apply()
    }
}

private fun watchUnlimited(min: Float): Boolean = min > WATCH_MAX_MIN + 1f

/** 滑条 / 胶囊里显示的时长 */
private fun watchLabel(min: Float): String {
    if (watchUnlimited(min)) return t("无限制", "Unlimited")
    val total = min.roundToInt()
    val h = total / 60
    val m = total % 60
    return if (m == 0) t("$h 小时", "${h} h") else t("$h 小时 $m 分", "$h h $m min")
}

/** 靠近锚点就吸附；拖过 6 小时直接落到无限制 */
private fun snapWatch(min: Float): Float {
    if (min > WATCH_MAX_MIN + WATCH_SNAP_MIN) return WATCH_UNLIMITED_MIN
    val near = WATCH_NODES.minByOrNull { abs(it - min) } ?: return min
    return if (abs(near - min) <= WATCH_SNAP_MIN) near else min
}

/**
 * 配置（界面页右上角进入）
 *
 * 这里收着原来散在界面页上的东西：全局常驻救砖的开关与时长，
 * 以及救砖逻辑那四行（音量键校验 / 增强救砖 / 崩溃阈值 / 屏蔽系统救援）。
 * 界面页只留文件选择、开始测试和设备信息，页面本身清爽一点。
 */
@Composable
fun InterfaceSettingsPage(
    state: ModuleState,
    onBack: () -> Unit,
    onOpenVolumeCheck: () -> Unit,
    onSetConf: (String, String) -> Unit,
    onRescueToggle: (Boolean) -> Unit,
    onSetCrashLimit: (Int) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 运行模式只有 0/1/2 三档 增强救砖把 2 提到 3
    val logMode = state.logMode.toIntOrNull() ?: 0

    // ---- 乐观更新 ----
    // 配置写下去要等 App 回读（1 秒）才反映到 state 上，直接用 state 派生
    // 会出现「点了没反应 过一会儿才变」。这里和原设置页一样先改本地值，
    // 回读回来再以 state 为准（写失败就自动还原成实际配置）
    var modeIndex by remember(state.logMode) {
        mutableIntStateOf((state.logMode.toIntOrNull() ?: 0).coerceIn(0, 3).let {
            if (it >= 2) 2 else it
        })
    }
    var enhanced by remember(state.logMode) {
        mutableStateOf((state.logMode.toIntOrNull() ?: 0) >= 3)
    }
    var rescueOff by remember(state.rescueOff) { mutableStateOf(state.rescueOff) }
    // 开机行为：和运行模式一起放在「运行」卡里，写下去要等回读 先改本地值
    var bootLog by remember(state.bootLog) { mutableStateOf(state.bootLog) }
    var bootWatch by remember(state.bootWatch) { mutableStateOf(state.bootWatch) }
    // 守护运行期间每次界面重启抓一份崩溃日志（只在守护跑的时候有监听方）
    var restartLog by remember(state.restartLog) { mutableStateOf(state.restartLog) }
    // 开机自启守护的前提：模式到「日志 + 救砖」且选了日志目录
    // 用乐观值算，切模式的那一下这一行就跟着出现/收起，不用等回读
    val bootWatchReady = modeIndex >= 2 && state.logDir.isNotBlank()

    // ---- 全局常驻救砖 ----
    var status by remember { mutableStateOf(WatchStatus()) }
    // 还没读到真实状态前别急着说「模块版本不支持」 那一百来毫秒会闪一下红点
    var loaded by remember { mutableStateOf(false) }
    var nowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    var busy by remember { mutableStateOf(false) }
    var durationMin by remember {
        val saved = WatchPrefs.limit(context)
        mutableFloatStateOf(
            if (saved <= 0L) WATCH_UNLIMITED_MIN
            else (saved / 60f).coerceIn(WATCH_MIN_MIN, WATCH_MAX_MIN)
        )
    }
    // 胶囊定位要滑条实际宽度；dragging 决定胶囊出不出现
    var sliderWidthPx by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }

    // 守护判定条件：窗口秒数与窗口内重启次数
    // 拖动时按浮点走（无极档），松手才吸附到最近的整数并落盘
    var watchWindow by remember(state.watchWindow) {
        mutableFloatStateOf((state.watchWindow.toIntOrNull() ?: 30).coerceIn(5, 60).toFloat())
    }
    var watchCount by remember(state.watchCount) {
        mutableFloatStateOf((state.watchCount.toIntOrNull() ?: 3).coerceIn(2, 5).toFloat())
    }

    val seconds = if (watchUnlimited(durationMin)) 0L else durationMin.roundToInt() * 60L

    // 进页面先对一次 之后运行期间每秒刷一次剩余时间（停止就不轮询）
    LaunchedEffect(Unit) {
        status = Module.watchStatus()
        nowSec = System.currentTimeMillis() / 1000
        loaded = true
    }
    // 剩余时间用本地时钟自己数 每 5 秒才对一次真实状态
    // 免得每秒都 fork 一次 sh（看个倒计时没必要这么费）
    LaunchedEffect(status.running) {
        var tick = 0
        while (status.running) {
            delay(1000)
            nowSec = System.currentTimeMillis() / 1000
            tick++
            if (tick % 5 == 0) status = Module.watchStatus()
        }
    }

    /** 松手 / 点轨道时落盘：无限制存 0，其余存秒 */
    fun persistDuration() {
        val value = if (watchUnlimited(durationMin)) 0L else durationMin.roundToInt() * 60L
        WatchPrefs.setLimit(context, value)
    }

    fun toggleWatch(on: Boolean) {
        if (busy) return
        // --now 那一轮沿用原逻辑：模式不对根本没日志可判 起了也是白跑
        if (on && modeIndex < 2) {
            toast(context, t("先在设置把运行模式改成「日志 + 救砖」", "Set the run mode to \"Logs + rescue\" in Settings first"))
            return
        }
        // 原来的状态卡会说明「读取中 / 模块版本不支持」，卡去掉后改在这里拦：
        // 点下去没反应比弹一句更让人困惑
        if (on && !loaded) {
            toast(context, t("正在读取模块状态 稍后再试", "Still reading module state — try again in a moment"))
            return
        }
        if (on && !status.supported) {
            toast(context, t("当前模块没有常驻守护 更新模块后再用", "This module has no always-on daemon — update the module first"))
            return
        }
        scope.launch {
            busy = true
            val out = if (on) Module.watchStart(seconds.toInt()) else Module.watchStop()
            status = Module.watchStatus()
            nowSec = System.currentTimeMillis() / 1000
            busy = false
            if (!out.contains("OK")) {
                toast(context, firstLine(out))
            } else if (on != status.running) {
                toast(context, if (on) t("没能启动 检查一下 root 授权", "Couldn't start — check the root grant") else t("没能停止", "Couldn't stop"))
            } else if (on) {
                // 守护跑起来就把前台服务拉起来 切后台/锁屏才不会被系统清掉
                DaemonService.start(context)
            } else {
                // 停守护时如果测试还在跑 服务留着 让它自己收尾
                val st = runCatching { Module.daemonStatus() }.getOrDefault(DaemonStatus())
                if (!st.testing) DaemonService.stop(context)
            }
        }
    }

    // ---- 救砖逻辑（从界面页搬过来）----
    var askEnhance by remember { mutableStateOf(false) }
    // 增强救砖开关的强制复位计数：GlasmioSwitch 的 thumb 靠点击动画滑到开位，
    // 但确认前 enhanced 不变（checked 一直是 false），库的复位 LaunchedEffect 不会重跑，
    // thumb 就卡在开位。dialog 每次关闭都 +1，用 key 重建开关让它按 checked 重新初始化。
    var enhanceResetKey by remember { mutableIntStateOf(0) }
    var fatalThreshold by remember(state.fatalThreshold) {
        mutableFloatStateOf((state.fatalThreshold.toIntOrNull() ?: 3).coerceIn(1, 10).toFloat())
    }

    // 老配置兜底：模式已经是「增强救砖」或「日志 + 救砖」 上限却还是旧的 12
    // 进这个页面纠正一次 之后用户手动改不再干预
    var synced by remember { mutableStateOf(false) }
    LaunchedEffect(state.logMode, state.crashLimit, state.rescueOff) {
        if (synced) return@LaunchedEffect
        when {
            logMode >= 3 && !state.rescueOff -> {
                synced = true
                onRescueToggle(true)
            }
            logMode == 2 && !state.rescueOff &&
                state.crashLimit !in listOf("", "unknown", CRASH_LIMIT_MANUAL.toString()) -> {
                synced = true
                onSetCrashLimit(CRASH_LIMIT_MANUAL)
            }
            state.crashLimit.isNotBlank() -> synced = true
        }
    }

    val select = rememberLiquidSelectState()

    fun applyMode(value: Int) {
        // 先改界面 再落盘
        modeIndex = if (value >= 2) 2 else value
        enhanced = value >= 3
        onSetConf("LOG_MODE", value.toString())
        when {
            // 增强救砖自己就是靠崩溃次数自动救的 系统救援不屏蔽会先被系统收走
            value >= 3 -> {
                rescueOff = true
                onRescueToggle(true)
            }
            // 日志 + 救砖靠音量键 上限抬到 30 才等得到人按下去
            // 已经屏蔽系统救援时别覆盖 999999，否则等于把屏蔽悄悄关掉
            value >= 2 && !rescueOff -> onSetCrashLimit(CRASH_LIMIT_MANUAL)
        }
    }

    // 增强救砖警告：必须放在主题分支之前组合。iOS 分支末尾有 early return，
    // 放在 return 之后会导致 iOS 下点增强救砖不弹窗（askEnhance 置了却没人组合 dialog）。
    // AppDialog 内部按 uiStyle 分发，两条主题路径都能走到这里。
    AppDialog(
        visible = askEnhance,
        title = t("警告", "Warning"),
        message = t("该功能安全性未知 谨慎开启", "Safety of this feature is unknown — enable with care"),
        // 只有这个警告 dialog 点外侧不响应，必须明确点「取消 / 继续开启」；其余 dialog 保持默认点外取消
        dismissOnClickOutside = false,
        onDismissRequest = {
            askEnhance = false
            enhanceResetKey++
        },
        buttons = listOf(
            AppDialogButton(t("取消", "Cancel"), AppDialogRole.Cancel) {
                askEnhance = false
                enhanceResetKey++
            },
            AppDialogButton(t("继续开启", "Turn on")) {
                askEnhance = false
                enhanceResetKey++
                enhanced = true
                modeIndex = 2
                rescueOff = true
                onSetConf("LOG_MODE", "3")
                onRescueToggle(true)
            },
        ),
    ) {
        Text(
            t(
                "开启后崩溃次数达到阈值会自动替换 SystemUI 不需要按音量键\n" +
                    "替换失败可能导致无法开机 建议先确认救援 APK 可用",
                "Once on, SystemUI is swapped automatically when crashes hit the threshold — no volume keys needed\n" +
                    "A failed swap can leave the phone unbootable; verify the rescue apk works first",
            ),
            color = MiuixTheme.colorScheme.onSurface,
            style = MiuixTheme.textStyles.subtitle,
        )
    }

    if (ThemeState.uiStyle == ThemeState.UI_STYLE_IOS) {
        // iOS：三大块改用分组列表；原来带节点刻度的自绘时长滑条
        // 换成标准 iOS 滑杆，当前值走右上角文案
        IosPage(title = t("配置", "Config"), onBack = onBack) {
            item {
                IosGroup(title = t("运行", "Run")) {
                    IosMenuRow(
                        title = t("运行模式", "Run mode"),
                        subtitle = modeSummaries()[modeIndex],
                        options = modeLabels(),
                        selectedIndex = modeIndex,
                        onSelectedIndexChange = { applyMode(it) },
                        showTopSeparator = false,
                    )
                    // 条件行统一走 AnimatedVisibility：切换运行模式时淡入 + 展开，
                    // 不再硬蹦出来
                    AnimatedVisibility(
                        visible = modeIndex >= 1,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        IosSwitchRow(
                            title = t("开机记录日志", "Log at boot"),
                            checked = bootLog,
                            onCheckedChange = {
                                bootLog = it
                                onSetConf("BOOT_LOG", if (it) "1" else "0")
                            },
                        )
                    }
                    AnimatedVisibility(
                        visible = bootWatchReady,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        IosSwitchRow(
                            title = t("开机启动全局救砖", "Start rescue at boot"),
                            subtitle = t("开机稳定后自动开始守护 不限制时长", "Starts the daemon once boot settles, no time limit"),
                            checked = bootWatch,
                            onCheckedChange = {
                                bootWatch = it
                                onSetConf("BOOT_WATCH", if (it) "1" else "0")
                            },
                        )
                    }
                }
            }
            item {
                AnimatedVisibility(
                    visible = modeIndex >= 2,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    // 四个卡合成一张：开关跟上，三个滑杆都在同一张卡里，
                    // 滑杆行传 grouped = false（不再各自套卡），分隔线自己补
                    IosGroup(title = t("全局常驻救砖", "Always-on rescue")) {
                        IosSwitchRow(
                            title = t("全局守护", "Global daemon"),
                            checked = status.running,
                            onCheckedChange = { toggleWatch(it) },
                            showTopSeparator = false,
                        )
                        AnimatedVisibility(
                            visible = status.running,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically(),
                        ) {
                            IosSwitchRow(
                                title = t("每次SystemUI重启都记录日志", "Log on every SystemUI restart"),
                                checked = restartLog,
                                onCheckedChange = {
                                    restartLog = it
                                    onSetConf("RESTART_LOG", if (it) "1" else "0")
                                },
                            )
                        }
                        AnimatedVisibility(
                            visible = loaded && status.supported && !status.running,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically(),
                        ) {
                            IosSliderRow(
                                title = t("守护时长", "Watch duration"),
                                value = durationMin,
                                onValueChange = {
                                    dragging = true
                                    durationMin = snapWatch(it)
                                },
                                onValueChangeFinished = {
                                    dragging = false
                                    persistDuration()
                                },
                                valueRange = WATCH_MIN_MIN..WATCH_UNLIMITED_MIN,
                                valueText = watchLabel(durationMin),
                                grouped = false,
                            )
                        }
                        IosSliderRow(
                            title = t("监控时长", "Watch window"),
                            value = watchWindow,
                            onValueChange = { watchWindow = it },
                            onValueChangeFinished = {
                                val v = watchWindow.roundToInt().coerceIn(5, 60)
                                watchWindow = v.toFloat()
                                onSetConf("WATCH_WINDOW", v.toString())
                            },
                            valueRange = 5f..60f,
                            valueText = t("最近 ${watchWindow.roundToInt()} 秒", "Last ${watchWindow.roundToInt()} s"),
                            grouped = false,
                        )
                        IosSliderRow(
                            title = t("崩溃次数", "Restart count"),
                            value = watchCount,
                            onValueChange = { watchCount = it },
                            onValueChangeFinished = {
                                val v = watchCount.roundToInt().coerceIn(2, 5)
                                watchCount = v.toFloat()
                                onSetConf("WATCH_COUNT", v.toString())
                            },
                            valueRange = 2f..5f,
                            valueText = t("${watchCount.roundToInt()} 次", "${watchCount.roundToInt()} times"),
                            grouped = false,
                        )
                    }
                }
                }
                item {
                    AnimatedVisibility(
                        visible = modeIndex >= 2,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                    IosGroup(title = t("救砖逻辑", "Rescue logic")) {
                        IosRow(
                            title = t("音量键校验", "Volume key check"),
                            subtitle = when {
                                UiConfigState.needsVolumeRecheck() ->
                                    t("校验已过时 · 系统版本变了，建议重新校验", "Outdated · system version changed, verify again")
                                state.volumeAssessed -> t("已校验完成", "Verified")
                                else -> t("未校验 · 救砖时音量键可能没反应", "Not verified · volume keys may not respond during rescue")
                            },
                            onClick = onOpenVolumeCheck,
                            showTopSeparator = false,
                        )
                        key(enhanceResetKey) {
                            IosSwitchRow(
                                title = t("增强救砖", "Enhanced rescue"),
                                subtitle = t("崩溃达到阈值自动替换 SystemUI", "Swaps SystemUI automatically once crashes hit the threshold"),
                                checked = enhanced,
                                onCheckedChange = { on ->
                                    if (on) {
                                        askEnhance = true
                                    } else {
                                        enhanced = false
                                        modeIndex = 2
                                        onSetConf("LOG_MODE", "2")
                                        if (!rescueOff) onSetCrashLimit(CRASH_LIMIT_MANUAL)
                                    }
                                },
                            )
                        }
                        AnimatedVisibility(
                            visible = !enhanced,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically(),
                        ) {
                            IosSwitchRow(
                                title = t("屏蔽系统救援", "System rescue override"),
                                checked = enhanced || rescueOff,
                                onCheckedChange = { on ->
                                    if (!enhanced) {
                                        rescueOff = on
                                        onRescueToggle(on)
                                    }
                                },
                            )
                        }
                    }
                }
                }
                item {
                    AnimatedVisibility(
                        visible = enhanced,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        IosSliderRow(
                            title = t("崩溃阈值", "Crash threshold"),
                            summary = t("累计多少条 fatal 日志后自动救砖", "How many fatal log entries trigger rescue"),
                            value = fatalThreshold,
                            onValueChange = { fatalThreshold = it },
                            onValueChangeFinished = {
                                onSetConf("FATAL_THRESHOLD", fatalThreshold.roundToInt().toString())
                            },
                            valueRange = 1f..10f,
                            valueText = t("${fatalThreshold.roundToInt()} 次", "${fatalThreshold.roundToInt()} entries"),
                        )
                    }
                }
            }
        return
    }

    ScrollPage(
        title = t("配置", "Config"),
        onBack = onBack,
        bottomPadding = stableNavigationBarHeight() + 24.dp,
        overlay = { bd ->
            LiquidSelectHost(
                select,
                bd,
                bottomInset = stableNavigationBarHeight(),
            )
        },
    ) {
        // ---- 运行模式 ----
        item { SmallTitle(t("运行", "Run")) }
        item {
            SectionCard {
                LiquidSelectPreference(
                    title = t("运行模式", "Run mode"),
                    summary = modeSummaries()[modeIndex],
                    items = modeLabels(),
                    selectedIndex = modeIndex,
                    onSelectedIndexChange = { applyMode(it) },
                    state = select,
                )
                // 开机行为跟着运行模式走 所以放在同一张卡里
                // 不满足条件整行收起（不置灰）：留一个点不动的开关反而让人以为坏了
                AnimatedVisibility(
                    visible = modeIndex >= 1,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    SwitchPreference(
                        checked = bootLog,
                        onCheckedChange = {
                            bootLog = it
                            onSetConf("BOOT_LOG", if (it) "1" else "0")
                        },
                        title = t("开机记录日志", "Log at boot"),
                    )
                }
                AnimatedVisibility(
                    visible = bootWatchReady,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    SwitchPreference(
                        checked = bootWatch,
                        onCheckedChange = {
                            bootWatch = it
                            onSetConf("BOOT_WATCH", if (it) "1" else "0")
                        },
                        title = t("开机启动全局救砖", "Start rescue at boot"),
                        summary = t("开机稳定后自动开始守护 不限制时长", "Starts the daemon once boot settles, no time limit"),
                    )
                }
            }
        }

        // ---- 常驻状态 ----
        // 与下面的「救砖逻辑」一致：只有选了「日志 + 救砖」才展开这块
        item {
            AnimatedVisibility(
                visible = modeIndex >= 2,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column {
                    SmallTitle(t("全局常驻救砖", "Always-on rescue"))
                    // 状态卡已去掉：模块不支持 / 还没读完时点开关会弹提示，不再常驻一块灰字
                    SectionCard {
                        SwitchPreference(
                            checked = status.running,
                            // 永远能点：不支持 / 没读完都在 toggleWatch 里拦下并说明原因，
                            // 留一个点不动的开关只会让人以为坏了
                            enabled = !busy,
                            onCheckedChange = { toggleWatch(it) },
                            title = t("全局守护", "Global daemon"),
                            // 下面紧跟「每次重启记录日志」：底部内缩收一半 两行靠在一起
                            insideMargin = PaddingValues(
                                start = 16.dp,
                                top = 14.dp,
                                end = 16.dp,
                                bottom = 8.dp,
                            ),
                        )

                        // 守护跑着才展开：它管的是每次重启抓不抓日志，守护不在就没人执行
                        // 展开/收起跟上面的开关同步做高度动画，和下面时长滑条一个节奏
                        AnimatedVisibility(
                            visible = status.running,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            SwitchPreference(
                                checked = restartLog,
                                onCheckedChange = {
                                    restartLog = it
                                    onSetConf("RESTART_LOG", if (it) "1" else "0")
                                },
                                title = t("每次SystemUI重启都记录日志", "Log on every SystemUI restart"),
                                insideMargin = PaddingValues(
                                    start = 16.dp,
                                    top = 8.dp,
                                    end = 16.dp,
                                    bottom = 8.dp,
                                ),
                            )
                        }

                        // 时长：1h 到 6h 连续可拖，最右留一截是无限制；2/4/6h 会被吸过去
                        // 当前值只在拖动胶囊上出现，上面不再重复一行
                        // 守护跑着的时候收起来：改了也得关掉再开才生效，摆着反而误导
                        AnimatedVisibility(
                            visible = loaded && status.supported && !status.running,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 10.dp),
                            ) {
                                val bubbleAlpha by animateFloatAsState(
                                    targetValue = if (dragging) 1f else 0f,
                                    animationSpec = tween(120),
                                    label = "watchBubble",
                                )
                                // 跟手必须和 Miuix Slider 内部同一条弹簧，否则胶囊会慢半拍
                                val followMin by animateFloatAsState(
                                    targetValue = durationMin,
                                    animationSpec = if (dragging) {
                                        spring(dampingRatio = 0.9f, stiffness = 1755f)
                                    } else {
                                        spring(dampingRatio = 0.96f, stiffness = 322f)
                                    },
                                    label = "watchFollow",
                                )
                                val fraction = ((followMin - WATCH_MIN_MIN) /
                                    (WATCH_UNLIMITED_MIN - WATCH_MIN_MIN)).coerceIn(0f, 1f)

                                // 节点文字 + 拖动胶囊：和缓存页同一套
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(30.dp)
                                        .onSizeChanged { sliderWidthPx = it.width },
                                ) {
                                    val density = LocalDensity.current
                                    val radius = with(density) { 10.dp.toPx() }
                                    val usable = (sliderWidthPx - 2f * radius).coerceAtLeast(1f)
                                    // 吸住了谁：胶囊停过去 那个节点的文字退场
                                    val taken = if (dragging) {
                                        WATCH_NODES.minByOrNull { abs(it - durationMin) }
                                            ?.takeIf { abs(it - durationMin) <= WATCH_SNAP_MIN }
                                    } else {
                                        null
                                    }

                                    if (sliderWidthPx > 0) {
                                        WATCH_NODES.forEach { node ->
                                            val f = ((node - WATCH_MIN_MIN) /
                                                (WATCH_UNLIMITED_MIN - WATCH_MIN_MIN)).coerceIn(0f, 1f)
                                            val cx = radius + f * usable
                                            val vanish by animateFloatAsState(
                                                targetValue = if (taken != null && abs(taken - node) < 0.5f) 1f else 0f,
                                                animationSpec = tween(120),
                                                label = "watchNode$node",
                                            )
                                            if (vanish < 0.99f) {
                                                Box(
                                                    Modifier
                                                        .align(Alignment.CenterStart)
                                                        .graphicsLayer {
                                                            translationX = cx - size.width / 2f
                                                            alpha = 1f - vanish
                                                            val s = 1f - 0.22f * vanish
                                                            scaleX = s
                                                            scaleY = s
                                                        },
                                                ) {
                                                    Text(
                                                        watchLabel(node),
                                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                        style = MiuixTheme.textStyles.subtitle.copy(fontSize = 10.sp),
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (bubbleAlpha > 0.01f) {
                                        // 实色：背后压着的节点文字不能透出来
                                        val bubbleBg = lerp(
                                            MiuixTheme.colorScheme.surface,
                                            MiuixTheme.colorScheme.primary,
                                            0.16f,
                                        )
                                        val x = radius + fraction * usable
                                        Box(
                                            Modifier
                                                .align(Alignment.CenterStart)
                                                .graphicsLayer { translationX = x - size.width / 2f }
                                                .alpha(bubbleAlpha)
                                                .clip(g2Capsule())
                                                .background(bubbleBg)
                                                .padding(horizontal = 9.dp, vertical = 4.dp),
                                        ) {
                                            Text(
                                                watchLabel(durationMin),
                                                color = MiuixTheme.colorScheme.primary,
                                                style = MiuixTheme.textStyles.subtitle.copy(fontSize = 10.sp),
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }

                                Slider(
                                    value = durationMin,
                                    onValueChange = {
                                        dragging = true
                                        durationMin = snapWatch(it)
                                    },
                                    onValueChangeFinished = {
                                        dragging = false
                                        persistDuration()
                                    },
                                    valueRange = WATCH_MIN_MIN..WATCH_UNLIMITED_MIN,
                                    // 不设档位：1 小时到 6 小时之间随便拖
                                    steps = 0,
                                    showKeyPoints = true,
                                    keyPoints = WATCH_NODES,
                                    hapticEffect = SliderDefaults.SliderHapticEffect.Step,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp)
                                        .sliderTapFraction { f ->
                                            durationMin = snapWatch(
                                                WATCH_MIN_MIN + f * (WATCH_UNLIMITED_MIN - WATCH_MIN_MIN),
                                            )
                                            dragging = false
                                            persistDuration()
                                        },
                                )

                                // 判定条件：一句主文案 + 一句说明，和上面滑条同在一张卡
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                ) {
                                    Text(
                                        t(
                                            "${watchWindow.roundToInt()} 秒内 SystemUI 重启 " +
                                                "${watchCount.roundToInt()} 次则进入守护",
                                            "SystemUI restarting ${watchCount.roundToInt()} times within " +
                                                "${watchWindow.roundToInt()} s enters the daemon",
                                        ),
                                        style = MiuixTheme.textStyles.subtitle,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        t("此时便可以等待自动救援 / 音量键救砖", "Automatic rescue and volume-key rescue become available"),
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        style = MiuixTheme.textStyles.subtitle,
                                    )
                                }

                            }
                        }
                        // 两条滑杆移出卡片：标题在卡外、滑杆不再包卡片底
                        CardSliderPreference(
                            title = t("监控时长", "Watch window"),
                            value = watchWindow,
                            defaultValue = 30f,
                            onValueChange = { watchWindow = it },
                            onValueChangeFinished = {
                                val v = watchWindow.roundToInt().coerceIn(5, 60)
                                watchWindow = v.toFloat()
                                onSetConf("WATCH_WINDOW", v.toString())
                            },
                            valueRange = 5f..60f,
                            // 不设档位：5~60 秒之间连续拖，松手吸附到整秒
                            steps = 0,
                            valueText = t("最近 ${watchWindow.roundToInt()} 秒", "Last ${watchWindow.roundToInt()} s"),
                            inputRange = 5f..60f,
                            inputUnit = t("秒", "s"),
                        )
                        CardSliderPreference(
                            title = t("崩溃次数", "Restart count"),
                            value = watchCount,
                            defaultValue = 3f,
                            onValueChange = { watchCount = it },
                            onValueChangeFinished = {
                                val v = watchCount.roundToInt().coerceIn(2, 5)
                                watchCount = v.toFloat()
                                onSetConf("WATCH_COUNT", v.toString())
                            },
                            valueRange = 2f..5f,
                            steps = 0,
                            valueText = t("${watchCount.roundToInt()} 次", "${watchCount.roundToInt()} times"),
                            inputRange = 2f..5f,
                            inputUnit = t("次", "times"),
                        )
                    }
                }
            }
        }

        // ---- 救砖逻辑 ----
        // 和原来一样：选了「日志 + 救砖」才出现
        // 单条 item 里套 AnimatedVisibility LazyListScope 里不能再拆 item
        item {
            // 用 AnimatedVisibility 而不是拆成多个 item：LazyListScope 里
            // 拆 item 就没法做高度动画 展开收起会硬跳
            AnimatedVisibility(
                visible = modeIndex >= 2,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column {
                    SmallTitle(t("救砖逻辑", "Rescue logic"))
                    SectionCard {
                        ArrowPreference(
                            title = t("音量键校验", "Volume key check"),
                            summary = when {
                                UiConfigState.needsVolumeRecheck() ->
                                    t("校验已过时 · 系统版本变了，建议重新校验", "Outdated · system version changed, verify again")
                                state.volumeAssessed -> t("已校验完成", "Verified")
                                else -> t("未校验 · 救砖时音量键可能没反应", "Not verified · volume keys may not respond during rescue")
                            },
                            onClick = onOpenVolumeCheck,
                        )
                        SwitchPreference(
                            checked = enhanced,
                            onCheckedChange = { on ->
                                if (on) {
                                    askEnhance = true
                                } else {
                                    // 退回「日志 + 救砖」 先改界面 再落盘
                                    enhanced = false
                                    modeIndex = 2
                                    onSetConf("LOG_MODE", "2")
                                    // 屏蔽还开着就留着 999999：写 30 等于把它悄悄关掉
                                    if (!rescueOff) onSetCrashLimit(CRASH_LIMIT_MANUAL)
                                }
                            },
                            title = t("增强救砖", "Enhanced rescue"),
                            summary = t("崩溃达到阈值自动替换 SystemUI", "Swaps SystemUI automatically once crashes hit the threshold"),
                        )
                        // 增强救砖和屏蔽系统救援绑死：开了增强就必须屏蔽
                        // 否则系统先崩到上限 自动救砖还没轮到就已经把界面收了
                        // 开着增强时这一行整条收起（不置灰）：它本来就恒为开，摆着只会让人想点
                        AnimatedVisibility(
                            visible = !enhanced,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically(),
                        ) {
                            SwitchPreference(
                                checked = enhanced || rescueOff,
                                onCheckedChange = { on ->
                                    if (!enhanced) {
                                        rescueOff = on
                                        // 两个方向都交给模块做：它写的是 999999 / 30，
                                        // 同时更正自己的上限缓存。只在 App 里改上限的话
                                        // 模块回读的还是旧值 开关会自己弹回去
                                        onRescueToggle(on)
                                    }
                                },
                                title = t("屏蔽系统救援", "System rescue override"),
                            )
                        }
                    }
                    // 阈值只对增强救砖有意义：没开时整行收起
                    AnimatedVisibility(
                        visible = enhanced,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        CardSliderPreference(
                            title = t("崩溃阈值", "Crash threshold"),
                            summary = t("累计多少条 fatal 日志后自动救砖", "How many fatal log entries trigger rescue"),
                            value = fatalThreshold,
                            defaultValue = 3f,
                            onValueChange = { fatalThreshold = it },
                            onValueChangeFinished = {
                                onSetConf(
                                    "FATAL_THRESHOLD",
                                    fatalThreshold.roundToInt().toString(),
                                )
                            },
                            valueRange = 1f..10f,
                            steps = 8,
                            valueText = t("${fatalThreshold.roundToInt()} 次", "${fatalThreshold.roundToInt()} entries"),
                            inputUnit = t("次", "entries"),
                        )
                    }
                }
            }
        }
    }

}

private fun toast(context: Context, msg: String) {
    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
}

private fun firstLine(out: String): String =
    out.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: t("操作失败", "Operation failed")
