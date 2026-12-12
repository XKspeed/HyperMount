package com.xkspeed.HyperMount.ui.ios

import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import com.kyant.backdrop.Backdrop as KyantBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop as GlasmioBackdrop

/**
 * 把项目页面用的 kyant 采样层包成 Glasmio 的 [GlasmioBackdrop]。
 *
 * 两个库的 `Backdrop` 是各自的接口，不能直接互相赋值；但底层都是同一份
 * 「先录内容、再按坐标重绘」的实现，转发 `drawBackdrop` 即可。
 *
 * 用它的前提是：采样层**不含**要画的控件自己（否则会自采样）。
 * 一级页的 `ScrollPage` 正是这样组织的——列表录进 backdrop，底部操作条画在录制层之外。
 */
class KyantBackdropAdapter(
    private val source: KyantBackdrop,
) : GlasmioBackdrop {

    override val isCoordinatesDependent: Boolean get() = source.isCoordinatesDependent

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
    ) {
        // 显式走 kyant 的成员函数：直接写 drawBackdrop 会被 Glasmio 的
        // DrawScope 扩展抢走，参数表对不上
        source.drawInto(this, density, coordinates, layerBlock)
    }
}

private fun KyantBackdrop.drawInto(
    scope: DrawScope,
    density: Density,
    coordinates: LayoutCoordinates?,
    layerBlock: (GraphicsLayerScope.() -> Unit)?,
) = with(this) {
    // dispatch = 本 backdrop，extension = scope：走 kyant 的成员扩展
    scope.drawBackdrop(density, coordinates, layerBlock)
}
