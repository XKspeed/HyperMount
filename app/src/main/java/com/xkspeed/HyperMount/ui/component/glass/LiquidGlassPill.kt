package com.xkspeed.HyperMount.ui.component.glass

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule
import com.xkspeed.HyperMount.ui.util.isInDarkTheme

/** 稳定单例 onDrawBackdrop（与 LiquidTopBarButton 同款） */
private val DefaultPillOnDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit = { it() }

/**
 * 可拉伸的玻璃圆钮（[LiquidTopBarButton] 的胶囊版）
 *
 * 材质与顶栏圆钮逐项一致：Capsule 形状、`vibrancy + blur(4dp) + lens(8dp, 24dp)`、
 * 表面色浅色白 50% / 深色 #1C1C1E 50%、iOS 27 双层描边（[classyabaWhiteEdge]）。
 * 宽度等于高度时是正圆，拉长以后两个端头仍是完整圆、中间连成一条。
 *
 * @param glassAlpha 整块玻璃（含底色）的透明度，做淡入淡出用
 */
@Composable
fun LiquidGlassPill(
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    height: Dp = 42.dp,
    glassAlpha: () -> Float = { 1f },
    /** 采样刷新节拍：在 effects 里读一次，state 变化时驱动 kyant 重采样 backdrop */
    samplingTick: () -> Float = { 0f },
    content: @Composable BoxScope.() -> Unit,
) {
    val isLightTheme = !isInDarkTheme()
    val containerColor = if (isLightTheme) {
        Color.White.copy(alpha = 0.5f)
    } else {
        Color(0xFF1C1C1E).copy(alpha = 0.5f)
    }
    val glassScale = glassBlurScale
    val shape = remember { Capsule() }

    Box(
        modifier
            .graphicsLayer {
                // 与 LiquidTopBarButton 同理：滚动偏移在这一层读一次，
                // snapshot state 变化时整块重绘，内部 drawBackdrop 跟着重采样。
                @Suppress("UNUSED_EXPRESSION")
                samplingTick()
            }
            .height(height)
            // 裁到胶囊里：调用方拉长/收窄时超出部分不能画到形状外面
            .clip(shape),
    ) {
        // 玻璃与内容分两层：layerBlock 的 alpha 作用在整块图层上，
        // 和内容放同一个节点的话淡出时图标会跟着一起消失
        Box(
            Modifier
                .matchParentSize()
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        // 列表滚动时驱动 kyant 重采样（见 LiquidTopBarButton 同名参数）
                        samplingTick()
                        vibrancy()
                        blur(4f.dp.toPx() * glassScale)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            lens(8f.dp.toPx(), 24f.dp.toPx())
                        }
                    },
                    highlight = classyabaBlackRim,
                    shadow = { null },
                    layerBlock = { alpha = glassAlpha() },
                    onDrawBackdrop = DefaultPillOnDrawBackdrop,
                    onDrawSurface = { drawRect(containerColor) },
                )
                // 描边跟着玻璃一起淡出：批注层与内容同层，玻璃透明时只剩图标
                .classyabaWhiteEdge(shape, darkTheme = !isLightTheme),
        )
        content()
    }
}
