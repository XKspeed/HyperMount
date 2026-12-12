package com.xkspeed.HyperMount.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xkspeed.HyperMount.ThemeState
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.component.glass.ScrollPage
import com.xkspeed.HyperMount.ui.ios.IosPage
import com.xkspeed.HyperMount.ui.components.SectionCard
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.xkspeed.HyperMount.ui.util.stableNavigationBarHeight

/**
 * 配置页
 *
 * 主页右上角三点进来。抓取包名固定抓界面进程，不让人改：
 * 组件跑在 SystemUI 进程里，换个包名只会抓不到东西。
 *
 * 抓取时长改成自适应：初始 30 秒，每崩一次延长 10 秒，最多 120 秒。
 * 日志大小判定固定 10KB，都没必要做成可调项，这一页只留说明。
 */
@Composable
fun ConfigPage(onBack: () -> Unit) {
    if (ThemeState.uiStyle == ThemeState.UI_STYLE_IOS) {
        IosPage(title = t("配置", "Config"), onBack = onBack) {}
        return
    }
    ScrollPage(
        title = t("配置", "Config"),
        onBack = onBack,
        bottomPadding = stableNavigationBarHeight() + 24.dp,
    ) {
        // 配置页内容已清空：抓取参数改为固定值，不再有可调项。
        // 以后要加配置，在这里补 item 即可。
        // item { SmallTitle(t("抓取", "Capture")) }
        // item {
        //     SectionCard {
        //         Text(
        //             text = t("初始抓取 30 秒...", "..."),
        //             color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        //             style = MiuixTheme.textStyles.subtitle,
        //             modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        //         )
        //     }
        // }
    }
}
