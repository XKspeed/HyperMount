package com.xkspeed.HyperMount.ui.ios

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.xkspeed.HyperMount.ThemeState
import io.github.neoruaa.glasmio.ui.GlasmioAlertFieldGroup
import io.github.neoruaa.glasmio.ui.GlasmioAlertTextField
import top.yukonga.miuix.kmp.basic.TextField

/**
 * 弹窗里的输入框组。
 *
 * iOS 走 Glasmio 的警报输入组（26dp 连续圆角 + 半透明底，和 Alert 卡同材质），
 * miuix 原样返回内容，不改变原布局。
 */
@Composable
fun AppFieldGroup(content: @Composable ColumnScope.() -> Unit) {
    if (ThemeState.uiStyle == ThemeState.UI_STYLE_IOS) {
        GlasmioAlertFieldGroup { content() }
    } else {
        Column { content() }
    }
}

/**
 * 弹窗里的单行输入框：iOS 用 Glasmio 的 Alert 输入框，miuix 用原来的 TextField。
 */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
) {
    if (ThemeState.uiStyle == ThemeState.UI_STYLE_IOS) {
        // Glasmio 的输入框吃 TextFieldValue（要带光标位置）：
        // 外部值被「重置」改掉时同步进来，光标落到末尾
        var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
        LaunchedEffect(value) {
            if (field.text != value) {
                field = field.copy(text = value, selection = TextRange(value.length))
            }
        }
        GlasmioAlertTextField(
            value = field,
            onValueChange = {
                field = it
                if (it.text != value) onValueChange(it.text)
            },
            placeholder = label,
            singleLine = singleLine,
        )
    } else {
        TextField(
            value = value,
            onValueChange = onValueChange,
            label = label,
            singleLine = singleLine,
            modifier = modifier,
        )
    }
}
