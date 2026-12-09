package com.xkspeed.HyperMount.ui.component.glass

import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BackdropEffectScope

/**
 * 采样前给 backdrop 叠一层 scrim（窗口遮罩色），与官方 GlassDialog /
 * GlassBottomSheet 的 `ScrimBackdrop` 同一套。
 *
 * 官方那份是 `internal`，外部用不了，这里按同一逻辑复刻：
 * - 先照原样录 backdrop；
 * - 再用 `SrcAtop` 把 scrim 色盖在采样结果上（`SrcAtop` 保留透明场景像素，不出白边）；
 * - scrim 越界的部分按 `padding / downscaleFactor` 补回去，避免边缘留一道缝。
 *
 * 有了这层，面板 / 对话框玻璃透出来的底色才和窗口外层那层 20% 黑遮罩一致；
 * 少了它，采样到的是没压暗的页面，玻璃看着偏亮、不像 miuix-glass。
 */
@Stable
internal class ScrimBackdrop(
    private val backdrop: Backdrop,
    private val scrimColor: Color,
) : Backdrop by backdrop {

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float,
    ) {
        with(backdrop) {
            drawBackdrop(
                density = density,
                coordinates = coordinates,
                layerBlock = layerBlock,
                downscaleFactor = downscaleFactor,
            )
        }
        val color = scrimColor
        if (color.alpha > 0f) {
            val padding = (density as? BackdropEffectScope)?.padding ?: 0f
            val scaledPadding = padding / downscaleFactor
            drawRect(
                color = color,
                topLeft = Offset(-scaledPadding, -scaledPadding),
                size = Size(size.width + scaledPadding * 2f, size.height + scaledPadding * 2f),
                blendMode = BlendMode.SrcAtop,
            )
        }
    }
}
