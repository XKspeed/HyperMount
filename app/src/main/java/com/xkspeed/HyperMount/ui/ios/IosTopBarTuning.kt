package com.xkspeed.HyperMount.ui.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/**
 * iOS 外壳顶栏上那组玻璃按钮的调参值（调试页「顶栏按钮」一组）。
 *
 * 只影响 iOS 风格一级页右上角的动作按钮：按钮边长、图标边长、距右边距、
 * 整组上下偏移。调好之后点「导出 JSON」把值贴回来，再把这里的默认值改成导出的数。
 */
object IosTopBarTuning {
    /** 单个按钮的方形边长 */
    var buttonSize by mutableStateOf(44f)

    /** 按钮里图标的边长 */
    var iconSize by mutableStateOf(22f)

    /** 按钮组距离屏幕右边 */
    var trailingPadding by mutableStateOf(16f)

    /** 整组上下微调：正数向下 */
    var verticalOffset by mutableStateOf(0f)

    fun reset() {
        buttonSize = 44f
        iconSize = 22f
        trailingPadding = 16f
        verticalOffset = 0f
    }

    /** 导出成一行 JSON，方便直接贴回代码或发给别人 */
    fun toJson(): String = buildString {
        append('{')
        append("\"buttonSize\":").append(oneDecimal(buttonSize)).append(',')
        append("\"iconSize\":").append(oneDecimal(iconSize)).append(',')
        append("\"trailingPadding\":").append(oneDecimal(trailingPadding)).append(',')
        append("\"verticalOffset\":").append(oneDecimal(verticalOffset))
        append('}')
    }

    private fun oneDecimal(v: Float): String {
        val rounded = (v * 10f).roundToInt()
        val int = rounded / 10
        val frac = kotlin.math.abs(rounded % 10)
        return if (frac == 0) "$int" else "$int.$frac"
    }
}
