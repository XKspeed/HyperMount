/*
 * G2 连续曲率圆角来自 Kyant0/Shapes（Apache-2.0）
 * https://github.com/Kyant0/Shapes
 * 许可证清单见「关于 → 第三方许可证」与仓库根 LICENSE
 */
package com.xkspeed.HyperMount.ui.util

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle

/**
 * 全局圆角统一走 Kyant Shapes 的 G2 连续曲率。
 *
 * 圆角矩形一律 [g2Shape]，胶囊 / 圆形一律 [g2Capsule]；
 * 不要再直接用 Compose 的普通圆角形状（弧度不连续）。
 */
fun g2Shape(radius: Dp) = RoundedRectangle(radius, RoundedCornerStyle.Continuous)

/** 胶囊：半径取短边一半，正方形时就是圆形 */
fun g2Capsule() = Capsule(RoundedCornerStyle.Continuous)

/**
 * 手绘 / 自定义 Shape 用：拿到一块带 G2 圆角的路径（左上角在原点）。
 * 需要在画布别处铺时自行 [Path.translate]。
 */
fun g2RectPath(
    size: Size,
    radius: Dp,
    layoutDirection: LayoutDirection,
    density: Density,
): Path {
    val outline = g2Shape(radius).createOutline(size, layoutDirection, density)
    return when (outline) {
        is Outline.Generic -> outline.path
        is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
        is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
    }
}
