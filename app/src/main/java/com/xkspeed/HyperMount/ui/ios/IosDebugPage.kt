package com.xkspeed.HyperMount.ui.ios

import android.content.ClipData
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.xkspeed.HyperMount.core.AppLog
import com.xkspeed.HyperMount.core.LogLevel
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.LOG_LEVEL_CHOICES
import com.xkspeed.HyperMount.ui.LOG_LEVEL_LABELS
import com.xkspeed.HyperMount.ui.logLevelIndex
import kotlin.math.roundToInt

/** 开发者选项（iOS 风格）：应用日志 / OOBE / 组件预览。 */
@Composable
fun IosDebugPage(
    onBack: () -> Unit,
    onOpenOobe: () -> Unit,
    onOpenAppLog: () -> Unit,
    onOpenComponents: () -> Unit,
) {
    val context = LocalContext.current
    IosPage(title = t("开发者选项", "Developer options"), onBack = onBack) {
        item {
            IosGroup(title = t("应用日志", "App log")) {
                IosMenuRow(
                    title = t("应用日志等级", "App log level"),
                    options = LOG_LEVEL_LABELS(),
                    selectedIndex = logLevelIndex(AppLog.level),
                    onSelectedIndexChange = { AppLog.setLevel(context, LOG_LEVEL_CHOICES[it]) },
                    showTopSeparator = false,
                )
                // 等级为「关闭」时不写日志，内容行跟着收起
                AnimatedVisibility(
                    visible = AppLog.level != LogLevel.OFF,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    IosRow(
                        title = t("应用日志内容", "App log content"),
                        onClick = onOpenAppLog,
                    )
                }
            }
        }
        item {
            IosGroup(title = t("OOBE", "OOBE")) {
                IosRow(
                    title = t("进入 OOBE", "Open OOBE"),
                    onClick = onOpenOobe,
                    showTopSeparator = false,
                )
            }
        }
        item {
            IosGroup(title = t("组件", "Components")) {
                IosRow(
                    title = t("基础组件预览", "Component preview"),
                    onClick = onOpenComponents,
                    showTopSeparator = false,
                )
            }
        }
        // 顶栏按钮调参：右上角那组玻璃按钮的尺寸 / 边距 / 偏移，改完导出 JSON 贴回代码
        item {
            IosGroup(title = t("顶栏按钮", "Top bar buttons")) {
                IosSliderRow(
                    title = t("按钮尺寸", "Button size"),
                    value = IosTopBarTuning.buttonSize,
                    onValueChange = { IosTopBarTuning.buttonSize = it },
                    valueRange = 28f..60f,
                    valueText = "${IosTopBarTuning.buttonSize.roundToInt()}dp",
                )
                IosSliderRow(
                    title = t("图标尺寸", "Icon size"),
                    value = IosTopBarTuning.iconSize,
                    onValueChange = { IosTopBarTuning.iconSize = it },
                    valueRange = 12f..30f,
                    valueText = "${IosTopBarTuning.iconSize.roundToInt()}dp",
                )
                IosSliderRow(
                    title = t("距右边距", "Trailing padding"),
                    value = IosTopBarTuning.trailingPadding,
                    onValueChange = { IosTopBarTuning.trailingPadding = it },
                    valueRange = 0f..32f,
                    valueText = "${IosTopBarTuning.trailingPadding.roundToInt()}dp",
                )
                IosSliderRow(
                    title = t("上下偏移", "Vertical offset"),
                    value = IosTopBarTuning.verticalOffset,
                    onValueChange = { IosTopBarTuning.verticalOffset = it },
                    valueRange = -12f..12f,
                    valueText = "${IosTopBarTuning.verticalOffset.roundToInt()}dp",
                )
                IosActionRow(
                    title = t("导出 JSON", "Export JSON"),
                    onClick = {
                        val json = IosTopBarTuning.toJson()
                        context.getSystemService(android.content.ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("IosTopBarTuning", json))
                        Toast.makeText(context, json, Toast.LENGTH_LONG).show()
                    },
                )
                IosActionRow(
                    title = t("恢复默认值", "Reset to defaults"),
                    onClick = { IosTopBarTuning.reset() },
                )
            }
        }
    }
}
