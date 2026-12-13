package com.xkspeed.HyperMount.ui.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.xkspeed.HyperMount.ThemeState
import io.github.neoruaa.glasmio.core.GlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * iOS 风格用的色板。
 *
 * 没开莫奈取色时就是 Glasmio 原生的 iOS 灰白（#F2F2F6 页面 / 白卡片）；
 * 开了莫奈取色（含种子色、调色风格、色彩规范）以后整块换成主题里的取色结果：
 * 页面底色、卡片、分隔线、强调色、危险色全部跟着莫奈走。
 * 不接的话 iOS 页面会一直是固定的灰白，和 miuix 页面两套颜色各说各话。
 */
@Composable
fun rememberIosGlassColors(isDark: Boolean): GlassColors {
    if (ThemeState.mode < ThemeState.MODE_MONET_SYSTEM) {
        // 非莫奈：iOS 原生灰白底不变，强调色用用户在主题页自定义的那颗（默认 iOS 红）
        val accent = ThemeState.accentColor
        return remember(isDark, accent) { defaultGlassColors(isDark, accent) }
    }

    val scheme = MiuixTheme.colorScheme
    val accent = scheme.primary
    val content = scheme.onSurface
    val secondary = scheme.onSurfaceVariantSummary
    // miuix 的页面底是 surface、卡片是 surfaceContainer，莫奈下都带取色染色，直接对齐
    val page = scheme.surface
    val card = scheme.surfaceContainer
    val separator = scheme.dividerLine
    val destructive = scheme.error

    return remember(
        isDark,
        accent,
        content,
        secondary,
        page,
        card,
        separator,
        destructive,
    ) {
        defaultGlassColors(isDark, accent).copy(
            content = content,
            secondaryContent = secondary,
            groupedBackground = page,
            elevatedBackground = card,
            separator = separator,
            tertiaryContent = secondary.copy(alpha = 0.3f),
            destructive = destructive,
        )
    }
}
