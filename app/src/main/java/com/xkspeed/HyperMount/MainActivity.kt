package com.xkspeed.HyperMount

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.xkspeed.HyperMount.core.McpService
import com.xkspeed.HyperMount.core.SnapshotConfig
import com.xkspeed.HyperMount.core.mcp.McpConfig
import com.xkspeed.HyperMount.i18n.AppLang
import com.xkspeed.HyperMount.ui.App
import com.xkspeed.HyperMount.ui.UiConfigState
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

class MainActivity : ComponentActivity() {

    /** 通知点进来要看日志：Activity 已经在跑时不重建 走这里把请求递进去 */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_LOGS, false)) {
            intent.removeExtra(EXTRA_OPEN_LOGS)
            _openLogs.tryEmit(Unit)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // 通知权限不在这里要了：搬到引导页的「权限设置」里，
        // 那边有状态可看、被拒了还能再点一次进系统设置

        // 先恢复设置 再进 setContent 否则重启永远回到"跟随系统"
        ThemeState.load(this)
        UiConfigState.load(this)
        // 语言也一样：跟随系统/中文/English 切换立即生效 靠组合期重读
        AppLang.load(this)
        // 快照导出压缩等级：拖动后落盘，启动时恢复
        SnapshotConfig.load(this)
        // MCP 开关是常驻的：上次开着 这次启动直接恢复监听
        McpConfig.load(this)
        if (McpConfig.enabled) McpService.start(this)

        setContent {
            val controller = remember(
                ThemeState.mode,
                ThemeState.seedIndex,
                ThemeState.paletteStyle,
                ThemeState.colorSpec,
            ) {
                val keyColor = keyColorFor(ThemeState.seedIndex)
                val spec = ThemeColorSpec.entries.getOrNull(ThemeState.colorSpec)
                    ?: ThemeColorSpec.Spec2021
                val style = ThemePaletteStyle.entries.getOrNull(ThemeState.paletteStyle)
                    ?: ThemePaletteStyle.Content
                when (ThemeState.mode) {
                    ThemeState.MODE_LIGHT -> ThemeController(ColorSchemeMode.Light)
                    ThemeState.MODE_DARK -> ThemeController(ColorSchemeMode.Dark)
                    ThemeState.MODE_MONET_SYSTEM -> ThemeController(
                        ColorSchemeMode.MonetSystem,
                        keyColor = keyColor,
                        colorSpec = spec,
                        paletteStyle = style,
                    )

                    ThemeState.MODE_MONET_LIGHT -> ThemeController(
                        ColorSchemeMode.MonetLight,
                        keyColor = keyColor,
                        colorSpec = spec,
                        paletteStyle = style,
                    )

                    ThemeState.MODE_MONET_DARK -> ThemeController(
                        ColorSchemeMode.MonetDark,
                        keyColor = keyColor,
                        colorSpec = spec,
                        paletteStyle = style,
                    )

                    else -> ThemeController(ColorSchemeMode.System)
                }
            }
            MiuixTheme(controller = controller) {
                // 透明 Scaffold 只提供 miuix 的弹层宿主（LocalDialogStates / MiuixPopupHost）：
                // 官方 GlassBottomSheet 靠它渲染，缺了宿主面板加进列表后没人画，点了就没反应。
                // containerColor 透明、不给内容加 insets padding，视觉和布局与原来的 Box 完全一致。
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                ) { _ ->
                    App()
                }
            }
        }
    }

    companion object {
        /** 守护通知带过来的标记：进 App 直接翻到应用日志 */
        const val EXTRA_OPEN_LOGS = "open_logs"

        private val _openLogs = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val openLogs: SharedFlow<Unit> = _openLogs
    }
}
