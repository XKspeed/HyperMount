package com.xkspeed.HyperMount

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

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

    /** MainActivity.onCreate 里、setContent 之前调用 恢复上次的选择 */
    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        mode = p.getInt(KEY_MODE, MODE_SYSTEM)
        seedIndex = p.getInt(KEY_SEED, 0)
        paletteStyle = p.getInt(KEY_PALETTE, 0)
        colorSpec = p.getInt(KEY_SPEC, 0)
        uiStyle = p.getInt(KEY_UI_STYLE, UI_STYLE_MIUIX)
    }

    fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_MODE, mode)
            .putInt(KEY_SEED, seedIndex)
            .putInt(KEY_PALETTE, paletteStyle)
            .putInt(KEY_SPEC, colorSpec)
            .putInt(KEY_UI_STYLE, uiStyle)
            .apply()
    }
}
