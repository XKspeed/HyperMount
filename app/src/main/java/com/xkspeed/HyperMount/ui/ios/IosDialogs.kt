package com.xkspeed.HyperMount.ui.ios

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import com.xkspeed.HyperMount.ThemeState
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonLayout
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog

/** 弹窗按钮的角色，决定 iOS 下的配色 */
enum class AppDialogRole { Default, Cancel, Destructive }

/** 一个弹窗按钮：文案 + 角色 + 点击 */
data class AppDialogButton(
    val label: String,
    val role: AppDialogRole = AppDialogRole.Default,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * 全项目统一的窗口对话框。
 *
 * - iOS 风格：走 Glasmio 官方 [GlasmioAlertDialog]——屏幕居中、300dp 窄卡、
 *   34dp 连续圆角、缩放淡入，和系统弹窗一致；
 * - miuix 风格：走 [com.xkspeed.HyperMount.ui.components.MiuixDialog] 根层玻璃对话框
 *   （采样页面背景，不再是纯色 WindowDialog），文字按钮行保持不变。
 *
 * 调用方只写「标题 + 说明 + 一段内容 + 按钮表」，两套风格各自渲染。
 *
 * @param message 副标题说明（miuix 的 `summary` / iOS alert 的第二段正文）
 * @param buttons 底部按钮；iOS 下 1～2 个并排、3 个及以上竖排
 * @param content 正文内容，iOS 下自动限高并可滚动，避免窄卡撑出屏幕
 */
@Composable
fun AppDialog(
    visible: Boolean,
    title: String,
    onDismissRequest: () -> Unit,
    message: String? = null,
    buttons: List<AppDialogButton> = emptyList(),
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    if (ThemeState.uiStyle == ThemeState.UI_STYLE_IOS) {
        IosCenteredDialog(
            visible = visible,
            title = title,
            message = message,
            onDismissRequest = onDismissRequest,
            buttons = buttons,
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = dismissOnClickOutside,
            content = content,
        )
    } else {
        com.xkspeed.HyperMount.ui.components.MiuixDialog(
            title = title,
            visible = visible,
            message = message,
            buttons = buttons,
            onDismiss = onDismissRequest,
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = dismissOnClickOutside,
            content = content,
        )
    }
}

@Composable
private fun IosCenteredDialog(
    visible: Boolean,
    title: String,
    message: String?,
    onDismissRequest: () -> Unit,
    buttons: List<AppDialogButton>,
    dismissOnBackPress: Boolean,
    dismissOnClickOutside: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 采样源由 App 根布局统一注入（持续录制 + track 位置的共享 backdrop，可跨窗口采样）；
    // 这里不再各自造纯色画布
    val backdrop = LocalBlurBackdrop.current
    GlasmioAlertDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        message = message,
        backdrop = backdrop,
        visible = visible,
        // 两个并排、三个及以上竖排：iOS 的窄卡放不下三颗并排
        buttonLayout = if (buttons.size <= 2) {
            GlasmioAlertButtonLayout.SideBySide
        } else {
            GlasmioAlertButtonLayout.Stacked
        },
        buttons = buttons.map {
            GlasmioAlertButtonSpec(
                label = it.label,
                onClick = it.onClick,
                role = when (it.role) {
                    AppDialogRole.Default -> GlasmioAlertButtonRole.Default
                    AppDialogRole.Cancel -> GlasmioAlertButtonRole.Cancel
                    AppDialogRole.Destructive -> GlasmioAlertButtonRole.Destructive
                },
                enabled = it.enabled,
            )
        },
        properties = DialogProperties(
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = dismissOnClickOutside,
            usePlatformDefaultWidth = false,
        ),
    ) {
        // 不设固定上限：表单类弹窗（保存为挂载模块有 5 个输入框 + 开关）
        // 用 320dp 会把最底下那行截掉。高度交给弹窗自己的可用空间，
        // 超长时仍可滚动（键盘弹起也不会把按钮挤出去）。
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            content()
        }
    }
}

