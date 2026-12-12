package com.xkspeed.HyperMount.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.xkspeed.HyperMount.ui.ios.AppDialog
import com.xkspeed.HyperMount.ui.ios.AppDialogButton
import com.xkspeed.HyperMount.ui.ios.AppDialogRole
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.ios.AppFieldGroup
import com.xkspeed.HyperMount.ui.ios.AppTextField
import kotlin.math.roundToInt

/**
 * 带数值输入的滑动条
 *
 * 和 SliderPreference 外观完全一致 区别是点标题那一片会弹一个对话框 能直接敲数字
 * 拖滑轨仍然是原来的行为（滑轨自己吃掉点按事件 不会误触发对话框）
 */
@Composable
fun SliderInputPreference(
    title: String,
    summary: String? = null,
    // 标题是否画在滑杆上方。需要把标题挪到卡外时传 false
    showTitle: Boolean = true,
    value: Float,
    // 出厂默认值（内部值）：弹窗里的「默认值」文案和「重置」按钮都用它
    defaultValue: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    enabled: Boolean = true,
    // 档位滑条只有几个固定点 手敲数值没意义 关掉后点标题不会弹输入框
    inputEnabled: Boolean = true,
    // 关键点：滑条上画出这几个刻度 拖到附近会被吸过去（阈值按轨道长度的比例算）
    showKeyPoints: Boolean = false,
    keyPoints: List<Float>? = null,
    magnetThreshold: Float = 0.02f,
    hapticEffect: SliderDefaults.SliderHapticEffect = SliderDefaults.DefaultHapticEffect,
    valueText: String? = null,
    // 对话框里显示的数值区间 与内部值不同的（比如 0..2 显示成 0..200%）自己映射
    inputRange: ClosedFloatingPointRange<Float> = valueRange,
    toInput: (Float) -> Float = { it },
    fromInput: (Float) -> Float = { it },
    inputUnit: String = "",
    // 卡片里保持 16dp 的默认内缩；放进对话框时传 0 让滑轨和输入框一样宽
    insideMargin: PaddingValues = BasicComponentDefaults.InsideMargin,
) {
    var showInput by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    // 拖动过程中 value 一直在变 用 rememberUpdatedState 免得每帧重启手势检测
    val currentValue by rememberUpdatedState(value)

    // 输入域里的数怎么显示：整数不带小数点 带小数的留两位
    fun fmtInput(v: Float): String =
        if (v == v.roundToInt().toFloat()) v.roundToInt().toString() else "%.2f".format(v)

    val defaultInput = toInput(defaultValue)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(enabled, inputEnabled) {
                if (!enabled || !inputEnabled) return@pointerInput
                detectTapGestures(
                    onTap = {
                        text = fmtInput(toInput(currentValue))
                        showInput = true
                    },
                )
            },
    ) {
        SliderPreference(
            title = if (showTitle) title else null,
            summary = summary,
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            valueText = valueText,
            insideMargin = insideMargin,
            showKeyPoints = showKeyPoints,
            keyPoints = keyPoints,
            magnetThreshold = magnetThreshold,
            hapticEffect = hapticEffect,
        )
    }

    AppDialog(
        visible = showInput,
        title = title,
        message = buildString {
            // 中文单位前留一个空格 百分号这种符号直接贴数字
            val gap = if (inputUnit == "%") "" else " "
            append(t("默认值：", "Default: ")).append(fmtInput(defaultInput))
            if (inputUnit.isNotBlank()) append(gap).append(inputUnit)
            append(t(" ｜ 范围：", " ｜ Range: "))
                .append(fmtInput(inputRange.start))
                .append("/")
                .append(fmtInput(inputRange.endInclusive))
            if (inputUnit.isNotBlank()) append(gap).append(inputUnit)
        },
        onDismissRequest = { showInput = false },
        buttons = listOf(
            // 重置只把输入框填成默认值 还得点保存才落盘 免得误触改了配置
            AppDialogButton(t("重置", "Reset"), AppDialogRole.Cancel) {
                text = fmtInput(defaultInput)
            },
            AppDialogButton(t("取消", "Cancel"), AppDialogRole.Cancel) { showInput = false },
            AppDialogButton(t("保存", "Save")) {
                val typed = text.trim().toFloatOrNull()
                if (typed != null) {
                    val clamped = typed.coerceIn(inputRange.start, inputRange.endInclusive)
                    onValueChange(fromInput(clamped))
                    onValueChangeFinished()
                }
                // 输入框里不是数字 就别改值 让用户重新点一次
                showInput = false
            },
        ),
    ) {
        AppFieldGroup {
            AppTextField(
                value = text,
                onValueChange = { text = it },
                // 标签跟着这一项的标题走 不再固定写「数值」
                label = title,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 卡片滑杆：标题、当前值、滑杆都在同一张卡里。
 *
 * 试过「标题在卡外、滑杆裸放」那版，一条滑杆独占一块空卡、和上下分组也不齐，
 * 现在恢复成卡内一行：标题行右侧是当前值，下面跟滑杆。
 */
@Composable
fun CardSliderPreference(
    title: String,
    value: Float,
    defaultValue: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String? = null,
    modifier: Modifier = Modifier,
    summary: String? = null,
    onValueChangeFinished: () -> Unit = {},
    steps: Int = 0,
    enabled: Boolean = true,
    inputEnabled: Boolean = true,
    showKeyPoints: Boolean = false,
    keyPoints: List<Float>? = null,
    magnetThreshold: Float = 0.02f,
    hapticEffect: SliderDefaults.SliderHapticEffect = SliderDefaults.DefaultHapticEffect,
    inputRange: ClosedFloatingPointRange<Float> = valueRange,
    toInput: (Float) -> Float = { it },
    fromInput: (Float) -> Float = { it },
    inputUnit: String = "",
) {
    SectionCard(modifier) {
        SliderInputPreference(
            title = title,
            summary = summary,
            value = value,
            defaultValue = defaultValue,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            inputEnabled = inputEnabled,
            valueText = valueText,
            showKeyPoints = showKeyPoints,
            keyPoints = keyPoints,
            magnetThreshold = magnetThreshold,
            hapticEffect = hapticEffect,
            inputRange = inputRange,
            toInput = toInput,
            fromInput = fromInput,
            inputUnit = inputUnit,
        )
    }
}

/** 弹窗里的说明文字 统一小一号 */
@Composable
fun DialogHint(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        style = MiuixTheme.textStyles.subtitle,
    )
}
