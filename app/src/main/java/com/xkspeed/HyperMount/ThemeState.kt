package com.xkspeed.HyperMount

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * 全局主题状态（对齐示例 App 的参数体系）
 * 0 = 跟随系统 1 = 浅色 2 = 深色 3 = 莫奈跟随系统 4 = 莫奈浅色 5 = 莫奈深色
 */
object ThemeState {
    var mode by mutableIntStateOf(MODE_SYSTEM)
    var seedIndex by mutableIntStateOf(0)
    var paletteStyle by mutableIntStateOf(0)
    var colorSpec by mutableIntStateOf(0)
    /** UI 框架风格：0 = miuix（HyperOS），1 = iOS（Glasmio） */
    var uiStyle by mutableIntStateOf(UI_STYLE_MIUIX)

    /** 自定义强调色（ARGB Int，来自 Color.toArgb()）：仅非莫奈模式生效，两套 UI 各存一份。 */
    var miuixAccent by mutableIntStateOf(DEFAULT_MIUIX_ACCENT)
    var iosAccent by mutableIntStateOf(DEFAULT_IOS_ACCENT)

    /** 当前 UI 风格对应的强调色 */
    val accentColor: Color
        get() = Color(if (uiStyle == UI_STYLE_IOS) iosAccent else miuixAccent)

    fun setAccent(color: Color) {
        val argb = color.toArgb()
        if (uiStyle == UI_STYLE_IOS) iosAccent = argb else miuixAccent = argb
    }

    const val DEFAULT_MIUIX_ACCENT = 0xFF3482FF.toInt()   // 与 lightColorScheme 默认 primary 一致
    const val DEFAULT_IOS_ACCENT = DEFAULT_MIUIX_ACCENT    // 两套 UI 默认强调色统一为 miuix 蓝

    const val MODE_SYSTEM = 0
    const val MODE_LIGHT = 1
    const val MODE_DARK = 2
    const val MODE_MONET_SYSTEM = 3
    const val MODE_MONET_LIGHT = 4
    const val MODE_MONET_DARK = 5

    const val UI_STYLE_MIUIX = 0
    const val UI_STYLE_IOS = 1

    private const val PREFS = "theme_config"
    private const val KEY_MODE = "mode"
    private const val KEY_SEED = "seed_index"
    private const val KEY_PALETTE = "palette_style"
    private const val KEY_SPEC = "color_spec"
    private const val KEY_UI_STYLE = "ui_style"
    private const val KEY_MIUIX_ACCENT = "miuix_accent"
    private const val KEY_IOS_ACCENT = "ios_accent"

    /** MainActivity.onCreate 里、setContent 之前调用 恢复上次的选择 */
    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        mode = p.getInt(KEY_MODE, MODE_SYSTEM)
        seedIndex = p.getInt(KEY_SEED, 0)
        paletteStyle = p.getInt(KEY_PALETTE, 0)
        colorSpec = p.getInt(KEY_SPEC, 0)
        uiStyle = p.getInt(KEY_UI_STYLE, UI_STYLE_MIUIX)
        miuixAccent = p.getInt(KEY_MIUIX_ACCENT, DEFAULT_MIUIX_ACCENT)
        iosAccent = p.getInt(KEY_IOS_ACCENT, DEFAULT_IOS_ACCENT)
    }

    fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_MODE, mode)
            .putInt(KEY_SEED, seedIndex)
            .putInt(KEY_PALETTE, paletteStyle)
            .putInt(KEY_SPEC, colorSpec)
            .putInt(KEY_UI_STYLE, uiStyle)
            .putInt(KEY_MIUIX_ACCENT, miuixAccent)
            .putInt(KEY_IOS_ACCENT, iosAccent)
            .apply()
    }
}
