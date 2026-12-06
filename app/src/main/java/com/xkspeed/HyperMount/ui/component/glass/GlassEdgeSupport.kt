package com.xkspeed.HyperMount.ui.component.glass

import android.graphics.BlurMaskFilter
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toIntSize

/**
 * iOS 27 描边（[ios27GlassEdge]）用到的底层能力。
 *
 * 这几样在 backdrop 1.0.5 里没有公开：`isRuntimeShaderSupported` / `Paint.setRuntimeShader`
 * 是上游后来才加的，`clipOutline` / `recordLayer` 在 1.0.5 里还是公开顶层函数但签名与新版
 * 的 internal 版一致。这里照 Sonify 的实现补一份本地副本，升级依赖时再对照删掉。
 */

@ChecksSdkIntAtLeast(Build.VERSION_CODES.TIRAMISU)
internal fun isRuntimeShaderSupported(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** AGSL 着色器按 key 缓存，避免每帧重新编译 */
internal class GlassRuntimeShaderCache {

    private val shaders = mutableMapOf<String, RuntimeShader>()

    fun obtain(key: String, shader: String): RuntimeShader =
        shaders.getOrPut(key) { RuntimeShader(shader) }

    fun clear() = shaders.clear()
}

/**
 * 把着色器挂到 Paint 上。
 *
 * 同一个 shader 连续赋值两次会触发 Android 侧的重新绑定（每帧一次），先清空再设可避免。
 */
@Suppress("DEPRECATION", "DEPRECATION_ERROR")
internal fun Paint.setGlassRuntimeShader(shader: RuntimeShader?) {
    val frameworkPaint = asFrameworkPaint()
    if (shader != null && frameworkPaint.shader === shader) {
        frameworkPaint.shader = null
    }
    frameworkPaint.shader = shader
}

/** 按轮廓裁切：矩形 / 圆角矩形走 path，其它形状直接裁 path */
internal fun Canvas.clipGlassOutline(outline: Outline, path: Path?) {
    when (outline) {
        is Outline.Rectangle -> clipRect(outline.rect)
        is Outline.Rounded -> {
            path!!.rewind()
            path.addRoundRect(outline.roundRect)
            clipPath(path)
        }

        is Outline.Generic -> clipPath(outline.path)
    }
}

/**
 * 把内容录进离屏图层，返回是否成功。
 *
 * Activity / Dialog / BottomSheet 拆除时节点可能已 detach 却仍被绘制一帧，
 * `requireDensity()` 与 `drawContext.canvas` 会抛 `IllegalStateException`。
 * 采样层只是装饰效果，录不成不该让整个界面崩掉。
 */
internal fun DrawScope.recordGlassLayer(
    node: DelegatableNode,
    layer: GraphicsLayer,
    size: IntSize = this.size.toIntSize(),
    block: DrawScope.() -> Unit,
): Boolean = runCatching {
    val density = node.requireDensity()
    layer.record(size) {
        val previous = drawContext.density
        drawContext.density = density
        try {
            block()
        } finally {
            drawContext.density = previous
        }
    }
}.isSuccess

/** 圆形 / 胶囊内缘光的模糊画笔（与 Sonify 的 circleEdgeLight 同参数） */
internal fun edgeLightPaint(color: Int, strokeWidth: Float, blurRadius: Float): android.graphics.Paint =
    android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = android.graphics.Paint.Style.STROKE
        this.strokeWidth = strokeWidth
        if (blurRadius > 0f) {
            maskFilter = BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.NORMAL)
        }
    }
