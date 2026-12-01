package com.xkspeed.HyperMount.ui.component.glass

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import com.kyant.backdrop.highlight.Highlight

/**
 * 玻璃按钮的描边入口（同步 Sonify 的 ClassyabaButtonBorder）。
 *
 * 早期版本是「外圈黑环 + 内倒角白高光」两层分别画，现在收口到 [ios27GlassEdge]：
 * 一个修饰节点内按 `纵向下表面明暗 → 内容 → 内缩 plusLighter 羽化白倒角 → 最外圈 plusDarker 暗环`
 * 的层序绘制，浅色与深色模式共用同一配方。
 *
 * 因此 [classyabaBlackRim] 返回 null —— 避免 `drawBackdrop.highlight` 额外开一层离屏缓冲重复描边。
 */
val classyabaBlackRim: () -> Highlight? = { null }

/** 玻璃边缘高光与暗环组合层（委托给 [ios27GlassEdge]）。[shape] 必须与材质层形状完全一致。 */
fun Modifier.classyabaWhiteEdge(shape: Shape, darkTheme: Boolean? = null): Modifier =
    ios27GlassEdge(shape = { shape }, drawSurfaceShading = true, darkTheme = darkTheme)

/** [classyabaWhiteEdge] 的 lambda 形状重载（轮廓需在绘制期求值时用）。 */
fun Modifier.classyabaWhiteEdge(shape: () -> Shape, darkTheme: Boolean? = null): Modifier =
    ios27GlassEdge(shape = shape, drawSurfaceShading = true, darkTheme = darkTheme)
