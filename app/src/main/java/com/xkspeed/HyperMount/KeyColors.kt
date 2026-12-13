package com.xkspeed.HyperMount

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/** 莫奈取色的种子色表（和示例 App 一致）中文名是信源 英文名只进界面
 *  第一项是"不指定种子 交给系统壁纸" 所以取色用 index-1
 */
val KeyColors: List<SeedColor> = listOf(
    SeedColor("蓝", "Blue", Color(0xFF3482FF)),
    SeedColor("绿", "Green", Color(0xFF36D167)),
    SeedColor("紫", "Purple", Color(0xFF7C4DFF)),
    SeedColor("黄", "Yellow", Color(0xFFFFB21D)),
    SeedColor("橙", "Orange", Color(0xFFFF5722)),
    SeedColor("粉", "Pink", Color(0xFFE91E63)),
    SeedColor("青", "Cyan", Color(0xFF00BCD4)),
)

/** 种子色：中文名（信源）+ 英文名 + 色值 */
data class SeedColor(val zh: String, val en: String, val color: Color) {
    /** 兼容旧的 Pair 用法：.first 中文名 .second 色值 */
    val first: String get() = zh
    val second: Color get() = color
}

/** index 0 = 跟随壁纸（返回 null ThemeController 用系统取色） */
fun keyColorFor(index: Int): Color? =
    if (index <= 0) null else KeyColors.getOrNull(index - 1)?.second

/**
 * 非莫奈模式下按自定义强调色生成 miuix 色板：只换 primary / primaryVariant / onPrimary，
 * 背景、卡片、surface、危险色等全部保持 miuix 默认——即「只改强调色」。
 * onPrimary 按强调色亮度选黑/白，保证按钮文字可读。
 */
private fun onAccent(accent: Color): Color = if (accent.luminance() > 0.5f) Color.Black else Color.White

fun accentLightColorScheme(accent: Color): Colors = lightColorScheme(
    primary = accent,
    primaryVariant = accent,
    onPrimary = onAccent(accent),
    onPrimaryVariant = accent,
)

fun accentDarkColorScheme(accent: Color): Colors = darkColorScheme(
    primary = accent,
    primaryVariant = accent,
    onPrimary = onAccent(accent),
    onPrimaryVariant = accent,
)
