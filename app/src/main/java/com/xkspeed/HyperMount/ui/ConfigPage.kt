package com.xkspeed.HyperMount.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.xkspeed.HyperMount.ThemeState
import com.xkspeed.HyperMount.core.ComponentWatch
import com.xkspeed.HyperMount.core.ComponentWatchService
import com.xkspeed.HyperMount.core.ConfigBus
import com.xkspeed.HyperMount.core.LogConfig
import com.xkspeed.HyperMount.core.Logcat
import com.xkspeed.HyperMount.core.Module
import com.xkspeed.HyperMount.core.VolumeRescue
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.component.glass.ScrollPage
import com.xkspeed.HyperMount.ui.components.SectionCard
import com.xkspeed.HyperMount.ui.components.SliderInputPreference
import com.xkspeed.HyperMount.ui.ios.IosGroup
import com.xkspeed.HyperMount.ui.ios.IosPage
import com.xkspeed.HyperMount.ui.ios.IosSliderRow
import com.xkspeed.HyperMount.ui.ios.IosSwitchRow
import com.xkspeed.HyperMount.ui.util.stableNavigationBarHeight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.SwitchPreference
import kotlin.math.roundToInt

/**
 * 配置页
 *
 * 主页右上角三点进来。抓取包名固定抓界面进程，不让人改：
 * 组件跑在 SystemUI 进程里，换个包名只会抓不到东西。
 *
 * 可调项：抓取时长（5~60 秒）、日志阈值（1~10 KB），均下一轮生效。
 * 组件全局常驻：监听 miui.systemui.plugin 更新，命中后按最大时长（默认 10 分钟）抓宿主
 * 日志救砖，覆盖延迟崩溃；与界面页的全局常驻守护（watchd）互斥。
 * 音量键救砖只在守护开头 1 分钟有效，超时后交给脚本自动判定。
 */
@Composable
fun ConfigPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    if (ThemeState.uiStyle == ThemeState.UI_STYLE_IOS) {
        IosPage(title = t("配置", "Config"), onBack = onBack) {
            // 音量键救砖：独立于常驻，给组件页手动测试 + 组件守护两条路径都加上
            item {
                IosGroup {
                    IosSwitchRow(
                        title = t("音量键救砖", "Volume-key rescue"),
                        checked = VolumeRescue.enabled,
                        onCheckedChange = { toggleVolumeRescue(context, it) },
                        showTopSeparator = false,
                    )
                }
            }
            item {
                IosGroup(title = t("抓取", "Capture")) {
                    IosSliderRow(
                        title = t("抓取时长", "Capture time"),
                        value = LogConfig.seconds.toFloat(),
                        onValueChange = { LogConfig.seconds = it.roundToInt() },
                        onValueChangeFinished = { LogConfig.save(context) },
                        valueRange = Logcat.MIN_SECONDS.toFloat()..Logcat.MAX_SECONDS.toFloat(),
                        valueText = t("${LogConfig.seconds} 秒", "${LogConfig.seconds} s"),
                        grouped = false,
                        showTopSeparator = false,
                    )
                    IosSliderRow(
                        title = t("日志阈值", "Log threshold"),
                        value = LogConfig.sizeLimitKb.toFloat(),
                        onValueChange = { LogConfig.sizeLimitKb = it.roundToInt() },
                        onValueChangeFinished = { LogConfig.save(context) },
                        valueRange = Logcat.MIN_SIZE_KB.toFloat()..Logcat.MAX_SIZE_KB.toFloat(),
                        valueText = "${LogConfig.sizeLimitKb} KB",
                        grouped = false,
                    )
                }
            }
            item {
                IosGroup(title = t("组件守护", "Component watch")) {
                    IosSwitchRow(
                        title = t("全局常驻救砖", "Always-on component rescue"),
                        subtitle = t("界面组件更新后自动抓日志救砖", "Auto-capture & rescue when the component updates"),
                        checked = ComponentWatch.enabled,
                        onCheckedChange = { toggleComponentWatch(context, scope, it) },
                        showTopSeparator = false,
                    )
                    // 最大时长并进同一张卡；开关关闭时才露出来给人调，开着时收起
                    AnimatedVisibility(
                        visible = !ComponentWatch.enabled,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        IosSliderRow(
                            title = t("最大时长", "Max duration"),
                            value = ComponentWatch.observeSeconds.toFloat(),
                            onValueChange = { ComponentWatch.observeSeconds = it.roundToInt() },
                            onValueChangeFinished = { ComponentWatch.save(context) },
                            valueRange = ComponentWatch.MIN_OBSERVE_SECONDS.toFloat()..ComponentWatch.MAX_OBSERVE_SECONDS.toFloat(),
                            valueText = t("${ComponentWatch.observeSeconds} 秒", "${ComponentWatch.observeSeconds} s"),
                            grouped = false,
                            showTopSeparator = true,
                        )
                    }
                }
            }
        }
        return
    }

    ScrollPage(
        title = t("配置", "Config"),
        onBack = onBack,
        bottomPadding = stableNavigationBarHeight() + 24.dp,
    ) {
        // 音量键救砖：独立于常驻，给组件页手动测试 + 组件守护两条路径都加上
        // 和设置页一致：SectionCard 直接放 preference，用控件自带内边距，不额外套 Column
        item {
            SectionCard {
                SwitchPreference(
                    title = t("音量键救砖", "Volume-key rescue"),
                    checked = VolumeRescue.enabled,
                    onCheckedChange = { toggleVolumeRescue(context, it) },
                )
            }
        }
        item { SmallTitle(t("抓取", "Capture")) }
        item {
            SectionCard {
                SliderInputPreference(
                    title = t("抓取时长", "Capture time"),
                    value = LogConfig.seconds.toFloat(),
                    defaultValue = Logcat.DEFAULT_SECONDS.toFloat(),
                    onValueChange = { LogConfig.seconds = it.roundToInt() },
                    onValueChangeFinished = { LogConfig.save(context) },
                    valueRange = Logcat.MIN_SECONDS.toFloat()..Logcat.MAX_SECONDS.toFloat(),
                    steps = Logcat.MAX_SECONDS - Logcat.MIN_SECONDS - 1,
                    valueText = t("${LogConfig.seconds} 秒", "${LogConfig.seconds} s"),
                    inputUnit = t("秒", "s"),
                )
                SliderInputPreference(
                    title = t("日志阈值", "Log threshold"),
                    value = LogConfig.sizeLimitKb.toFloat(),
                    defaultValue = Logcat.DEFAULT_SIZE_KB.toFloat(),
                    onValueChange = { LogConfig.sizeLimitKb = it.roundToInt() },
                    onValueChangeFinished = { LogConfig.save(context) },
                    valueRange = Logcat.MIN_SIZE_KB.toFloat()..Logcat.MAX_SIZE_KB.toFloat(),
                    steps = Logcat.MAX_SIZE_KB - Logcat.MIN_SIZE_KB - 1,
                    valueText = "${LogConfig.sizeLimitKb} KB",
                    inputUnit = "KB",
                )
            }
        }
        item { SmallTitle(t("组件守护", "Component watch")) }
        item {
            SectionCard {
                SwitchPreference(
                    title = t("全局常驻救砖", "Always-on component rescue"),
                    summary = t("界面组件更新后自动抓日志救砖", "Auto-capture & rescue on component update"),
                    checked = ComponentWatch.enabled,
                    onCheckedChange = { toggleComponentWatch(context, scope, it) },
                )
                // 最大时长并进同一张卡；开关关闭时才露出来给人调，开着时收起
                AnimatedVisibility(
                    visible = !ComponentWatch.enabled,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    SliderInputPreference(
                        title = t("最大时长", "Max duration"),
                        value = ComponentWatch.observeSeconds.toFloat(),
                        defaultValue = ComponentWatch.DEFAULT_OBSERVE_SECONDS.toFloat(),
                        onValueChange = { ComponentWatch.observeSeconds = it.roundToInt() },
                        onValueChangeFinished = { ComponentWatch.save(context) },
                        valueRange = ComponentWatch.MIN_OBSERVE_SECONDS.toFloat()..ComponentWatch.MAX_OBSERVE_SECONDS.toFloat(),
                        steps = ComponentWatch.MAX_OBSERVE_SECONDS - ComponentWatch.MIN_OBSERVE_SECONDS - 1,
                        valueText = t("${ComponentWatch.observeSeconds} 秒", "${ComponentWatch.observeSeconds} s"),
                        inputUnit = t("秒", "s"),
                    )
                }
            }
        }
    }
}

/** 音量键救砖开关：独立于常驻，纯本地偏好，状态立即生效 */
private fun toggleVolumeRescue(context: Context, on: Boolean) {
    VolumeRescue.enabled = on
    VolumeRescue.save(context)
}

/** 两套主题共用的开关逻辑：状态立即生效，副作用进协程 */
private fun toggleComponentWatch(context: Context, scope: CoroutineScope, on: Boolean) {
    // 先同步改 Compose 状态，开关点击立刻反馈（受控开关不能等协程调度）
    ComponentWatch.enabled = on
    scope.launch {
        ComponentWatch.save(context)
        if (on) {
            // 互斥：界面页那套全局常驻是模块 watchd，开着就停掉
            val st = runCatching { Module.watchStatus() }.getOrDefault(
                com.xkspeed.HyperMount.core.WatchStatus(),
            )
            if (st.running) Module.watchStop()
            ComponentWatchService.start(context)
        } else {
            ComponentWatchService.stop(context)
        }
        // App 存活看门狗跟随「任一常驻开着」对账（组件常驻是其中之一）
        Module.syncKeepAlive()
        ConfigBus.bump()
    }
}
