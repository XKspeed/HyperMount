package com.xkspeed.HyperMount.ui.ios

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

/** 开发者选项（iOS 风格）：应用日志 / OOBE。 */
@Composable
fun IosDebugPage(
    onBack: () -> Unit,
    onOpenOobe: () -> Unit,
    onOpenAppLog: () -> Unit,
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
    }
}
