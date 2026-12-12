package com.xkspeed.HyperMount.ui.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceBrightness
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import top.yukonga.miuix.kmp.basic.Text

/**
 * iOS 风格一级页外壳的两块常数与顶栏。
 *
 * 底栏本身用官方 `GlasmioNavigationBar`（折叠驱动走
 * `rememberGlasmioNavigationScrollState`，直接绑页面自己的 LazyListState）；
 * 图标格式适配见 [rememberHyperMountIconResolver]（HyperMountIcons.kt）。
 */

/** 收起后的小胶囊边长：官方示例同样传 48dp */
val IosBarCompactSize = 48.dp

/** 底栏宽度：与 Miuix 液态底栏一致，左右各留 3.5% */
const val IosBarWidthFraction = 0.93f

/** 顶栏高度：与 Miuix 折叠顶栏同一条基线 */
private val TopBarHeight = 54.dp

/**
 * 顶部标题栏：标题 + 右侧动作。
 *
 * [titleProgress] 是「收起进度」：0 = 大标题还在页面里，顶栏只留按钮；
 * 1 = 大标题已滚没，顶栏按 iOS 的 compact large title 显示大字号左对齐标题。
 *
 * 没有直接用 `GlasmioTopBar(CompactLargeTitle)`：那一档的标题是常显的，
 * 页面自己还留着一份大标题，两份会叠在一起；这里按进度淡入，展开态只留按钮。
 * 右侧动作交给调用方，系统界面页传的是合并组 `GlasmioToolbarActionGroup`。
 */
@Composable
fun IosTopBar(
    title: String,
    titleProgress: Float,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = LocalGlassColors.current
    val titleStyle = IosTypography.largeTitle
    // 必须把按钮切到官方顶栏那套「导航材质」：
    // GlasmioIconButton 的 style 默认取 LocalGlassSurfaceStyle.current，不喂就是 Standard，
    // 按压只是普通玻璃缩放，看着和 Miuix 的液态钮一样；Navigation 才有合并/分离与导航高光。
    CompositionLocalProvider(
        LocalGlassSurfaceBrightness provides 1f,
        LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
        LocalContentColor provides colors.content,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(TopBarHeight)
                .padding(start = 16.dp, end = IosTopBarTuning.trailingPadding.dp)
                .offset(y = IosTopBarTuning.verticalOffset.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = titleStyle.fontSize ?: 28.sp,
                    lineHeight = titleStyle.lineHeight.takeIf { it != androidx.compose.ui.unit.TextUnit.Unspecified }
                        ?: 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .graphicsLayer {
                            alpha = titleProgress.coerceIn(0f, 1f)
                            // 展开时轻微缩小一点，收起时落到正常大小
                            val scale = 0.92f + 0.08f * titleProgress.coerceIn(0f, 1f)
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        },
                )
            }
            actions()
        }
    }
}
