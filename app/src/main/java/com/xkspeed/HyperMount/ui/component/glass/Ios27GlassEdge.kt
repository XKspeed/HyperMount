package com.xkspeed.HyperMount.ui.component.glass

import android.content.res.Configuration
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtMost
import com.kyant.shapes.RoundedRectangularShape
import org.intellij.lang.annotations.Language
import kotlin.math.ceil
import kotlin.math.min

private val Ios27EdgeAlwaysEnabled: () -> Boolean = { true }

/**
 * iOS 27 液态玻璃双层立体描边（照 Sonify `Ios27GlassEdge` 同步）：
 *
 * 1. 内层 [BlendMode.Plus]（`plusLighter`）羽化内倒角高光：严格内缩在最外圈暗环以内，
 *    上缘 +0.23、下缘 +0.15，左右渐弱至 0，在白/灰/深色背景上都表现为通透加亮而非死白；
 * 2. 外层 `plusDarker` 近似暗环（`SrcOver` 黑 0.18 + `ColorBurn` 灰 0.70 @ 0.95）：
 *    沿轮廓整圈连续，左右最深、上下保留 `baseline = 0.40`。
 *
 * 打开 [drawSurfaceShading] 时还会先铺一层极淡的纵向下表面明暗，深色模式额外加上下内阴影，
 * 让整块玻璃有厚度。三层都画在轮廓裁切内，不会越出形状。
 */
fun Modifier.ios27GlassEdge(
    shape: Shape,
    enabled: () -> Boolean = Ios27EdgeAlwaysEnabled,
    drawSurfaceShading: Boolean = true,
    darkTheme: Boolean? = null,
): Modifier = ios27GlassEdge(
    shape = { shape },
    enabled = enabled,
    drawSurfaceShading = drawSurfaceShading,
    darkTheme = darkTheme,
)

/** [ios27GlassEdge] 的 lambda 形状重载（轮廓需在绘制期求值时用，如随展开进度变形）。 */
fun Modifier.ios27GlassEdge(
    shape: () -> Shape,
    enabled: () -> Boolean = Ios27EdgeAlwaysEnabled,
    drawSurfaceShading: Boolean = true,
    darkTheme: Boolean? = null,
): Modifier = this.then(Ios27GlassEdgeElement(shape, enabled, drawSurfaceShading, darkTheme))

private class Ios27GlassEdgeElement(
    val shapeProvider: () -> Shape,
    val enabled: () -> Boolean,
    val drawSurfaceShading: Boolean,
    /** null = 按系统 night mode 判断；调用方已有主题判定时传进来，避免 Monet 取色下两处不一致 */
    val darkTheme: Boolean?,
) : ModifierNodeElement<Ios27GlassEdgeNode>() {

    override fun create(): Ios27GlassEdgeNode =
        Ios27GlassEdgeNode(shapeProvider, enabled, drawSurfaceShading, darkTheme)

    override fun update(node: Ios27GlassEdgeNode) {
        node.shapeProvider = shapeProvider
        node.enabled = enabled
        node.drawSurfaceShading = drawSurfaceShading
        node.darkTheme = darkTheme
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "ios27GlassEdge"
        properties["shapeProvider"] = shapeProvider
        properties["enabled"] = enabled
        properties["drawSurfaceShading"] = drawSurfaceShading
        properties["darkTheme"] = darkTheme
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Ios27GlassEdgeElement) return false
        if (shapeProvider != other.shapeProvider) return false
        if (enabled != other.enabled) return false
        if (drawSurfaceShading != other.drawSurfaceShading) return false
        if (darkTheme != other.darkTheme) return false
        return true
    }

    override fun hashCode(): Int {
        var result = shapeProvider.hashCode()
        result = 31 * result + enabled.hashCode()
        result = 31 * result + drawSurfaceShading.hashCode()
        result = 31 * result + (darkTheme?.hashCode() ?: 0)
        return result
    }
}

private class Ios27GlassEdgeNode(
    var shapeProvider: () -> Shape,
    var enabled: () -> Boolean,
    var drawSurfaceShading: Boolean,
    var darkTheme: Boolean?,
) : DrawModifierNode, CompositionLocalConsumerModifierNode, Modifier.Node() {

    override val shouldAutoInvalidate: Boolean = false

    private val runtimeShaderCache = GlassRuntimeShaderCache()
    private var bevelLayer: GraphicsLayer? = null
    private var clipPath: Path? = null

    private val bevelPaint = Paint().apply {
        style = PaintingStyle.Stroke
        blendMode = BlendMode.Plus
    }
    private val clearPaint = Paint().apply {
        style = PaintingStyle.Stroke
        color = Color.Transparent
        blendMode = BlendMode.Clear
    }
    private val rimSrcOverPaint = Paint().apply {
        style = PaintingStyle.Stroke
        blendMode = BlendMode.SrcOver
    }
    private val rimColorBurnPaint = Paint().apply {
        style = PaintingStyle.Stroke
        blendMode = BlendMode.ColorBurn
    }
    private val darkInnerShadowPaint = Paint().apply {
        style = PaintingStyle.Fill
        color = Color.White
        blendMode = BlendMode.SrcOver
    }

    private var prevOutline: Outline? = null
    private var prevDensity = Float.NaN
    private var prevLayoutDirection: LayoutDirection? = null
    private var hasRecorded = false

    private fun isDarkTheme(): Boolean = darkTheme ?: run {
        (currentValueOf(LocalConfiguration).uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    override fun ContentDrawScope.draw() {
        if (!enabled() || size.width <= 0f || size.height <= 0f) {
            drawContent()
            return
        }

        val currentShape = shapeProvider()
        val outline = currentShape.createOutline(size, layoutDirection, this)
        val localClipPath = if (outline is Outline.Rounded) {
            clipPath ?: Path().also { clipPath = it }
        } else {
            null
        }
        val isDark = isDarkTheme()
        val useShader = isRuntimeShaderSupported()
        val cornerRadii = if (useShader) getEdgeCornerRadii(currentShape) else null

        // 先铺轻薄的纵向立体明暗面，以及深色模式下的上下两侧白色内阴影，再画子内容，避免压暗前景
        if (drawSurfaceShading || isDark) {
            val canvas = drawContext.canvas
            canvas.save()
            canvas.clipGlassOutline(outline, localClipPath)
            if (drawSurfaceShading) {
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.040f),
                        1f to Color.Black.copy(alpha = 0.015f),
                        startY = 0f,
                        endY = size.height,
                    )
                )
            }
            if (isDark) {
                val shadowDepth = min(10.dp.toPx(), size.height * 0.30f)
                if (useShader && cornerRadii != null) {
                    val innerShadowShader = runtimeShaderCache.obtain(
                        "Ios27DarkInnerShadow",
                        Ios27DarkInnerShadowShaderString,
                    ).apply {
                        setFloatUniform("size", size.width, size.height)
                        setFloatUniform("cornerRadii", cornerRadii)
                        setFloatUniform("shadowDepth", shadowDepth)
                        setFloatUniform("maxAlpha", 0.055f)
                    }
                    darkInnerShadowPaint.color = Color.White
                    darkInnerShadowPaint.setGlassRuntimeShader(innerShadowShader)
                    canvas.drawRect(0f, 0f, size.width, size.height, darkInnerShadowPaint)
                } else {
                    val depthFraction = (shadowDepth / size.height).coerceIn(0.01f, 0.48f)
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.035f),
                            depthFraction to Color.Transparent,
                            1f - depthFraction to Color.Transparent,
                            1f to Color.White.copy(alpha = 0.035f),
                            startY = 0f,
                            endY = size.height,
                        )
                    )
                }
            }
            canvas.restore()
        }

        drawContent()

        val minHalfDim = size.minDimension / 2f
        val rimHalfPx = 0.36f.dp.toPx().coerceAtLeast(1f).fastCoerceAtMost(minHalfDim)

        // 第 1 层：内缩在暗环以内的 plusLighter 羽化高光倒角
        val layer = bevelLayer
        if (layer != null) {
            layer.compositingStrategy = CompositingStrategy.Offscreen
            layer.blendMode = BlendMode.Plus

            val canReuse = hasRecorded &&
                outline !is Outline.Generic &&
                prevOutline == outline &&
                prevDensity == density &&
                prevLayoutDirection == layoutDirection

            if (!canReuse) {
                val safeSize = IntSize(
                    ceil(size.width).toInt() + 2,
                    ceil(size.height).toInt() + 2,
                )
                val s1 = (rimHalfPx + 0.58f.dp.toPx()).fastCoerceAtMost(minHalfDim)
                val s2 = (rimHalfPx + 0.34f.dp.toPx()).fastCoerceAtMost(minHalfDim)
                val s3 = (rimHalfPx + 0.16f.dp.toPx()).fastCoerceAtMost(minHalfDim)

                if (useShader && cornerRadii != null) {
                    val bevelShader = runtimeShaderCache.obtain(
                        "Ios27Bevel",
                        Ios27BevelShaderString,
                    ).apply {
                        setFloatUniform("size", size.width, size.height)
                        setFloatUniform("cornerRadii", cornerRadii)
                        setFloatUniform("topIntensity", 0.23f)
                        setFloatUniform("bottomIntensity", 0.15f)
                    }
                    bevelPaint.setGlassRuntimeShader(bevelShader)
                } else {
                    bevelPaint.setGlassRuntimeShader(null)
                }

                val recorded = recordGlassLayer(this@Ios27GlassEdgeNode, layer, safeSize) {
                    translate(1f, 1f) {
                        val canvas = drawContext.canvas
                        canvas.save()
                        canvas.clipGlassOutline(outline, localClipPath)

                        bevelPaint.strokeWidth = s1 * 2f
                        bevelPaint.color = Color.White.copy(alpha = if (useShader) 0.30f else 0.045f)
                        canvas.drawOutline(outline, bevelPaint)

                        bevelPaint.strokeWidth = s2 * 2f
                        bevelPaint.color = Color.White.copy(alpha = if (useShader) 0.35f else 0.055f)
                        canvas.drawOutline(outline, bevelPaint)

                        bevelPaint.strokeWidth = s3 * 2f
                        bevelPaint.color = Color.White.copy(alpha = if (useShader) 0.35f else 0.060f)
                        canvas.drawOutline(outline, bevelPaint)

                        // 清空最外圈，确保内倒角白光绝不覆盖外圈暗环
                        clearPaint.strokeWidth = rimHalfPx * 2f
                        canvas.drawOutline(outline, clearPaint)

                        canvas.restore()
                    }
                }

                if (recorded) {
                    prevOutline = outline
                    prevDensity = density
                    prevLayoutDirection = layoutDirection
                    hasRecorded = true
                } else {
                    hasRecorded = false
                }
            }

            if (hasRecorded) {
                translate(-1f, -1f) {
                    drawLayer(layer)
                }
            }
        }

        // 第 2 层：最外圈 plusDarker 暗环（SrcOver 黑 0.18 + ColorBurn 灰 0.70 @ 0.95）
        rimSrcOverPaint.strokeWidth = rimHalfPx * 2f
        rimSrcOverPaint.color = Color.Black.copy(alpha = 0.18f)
        if (useShader && cornerRadii != null) {
            val srcOverShader = runtimeShaderCache.obtain(
                "Ios27RimSrcOver",
                Ios27RimShaderString,
            ).apply {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("cornerRadii", cornerRadii)
                setColorUniform("color", Color.Black.toArgb())
                setFloatUniform("baseline", 0.40f)
            }
            rimSrcOverPaint.setGlassRuntimeShader(srcOverShader)
        } else {
            rimSrcOverPaint.setGlassRuntimeShader(null)
        }

        rimColorBurnPaint.strokeWidth = rimHalfPx * 2f
        if (useShader && cornerRadii != null) {
            rimColorBurnPaint.color = Color(0.70f, 0.70f, 0.70f, 0.95f)
            val colorBurnShader = runtimeShaderCache.obtain(
                "Ios27RimColorBurn",
                Ios27RimShaderString,
            ).apply {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("cornerRadii", cornerRadii)
                setColorUniform("color", Color(0.70f, 0.70f, 0.70f, 1.0f).toArgb())
                setFloatUniform("baseline", 0.40f)
            }
            rimColorBurnPaint.setGlassRuntimeShader(colorBurnShader)
        } else {
            rimColorBurnPaint.color = Color(0.70f, 0.70f, 0.70f, 0.65f)
            rimColorBurnPaint.setGlassRuntimeShader(null)
        }

        val canvas = drawContext.canvas
        canvas.save()
        canvas.clipGlassOutline(outline, localClipPath)
        canvas.drawOutline(outline, rimSrcOverPaint)
        canvas.drawOutline(outline, rimColorBurnPaint)
        canvas.restore()
    }

    override fun onAttach() {
        bevelLayer = requireGraphicsContext().createGraphicsLayer().apply {
            compositingStrategy = CompositingStrategy.Offscreen
        }
    }

    override fun onDetach() {
        bevelLayer?.let { layer ->
            requireGraphicsContext().releaseGraphicsLayer(layer)
            bevelLayer = null
        }
        clipPath = null
        runtimeShaderCache.clear()
        prevOutline = null
        hasRecorded = false
    }
}

private fun DrawScope.getEdgeCornerRadii(shape: Shape): FloatArray {
    val maxRadius = size.minDimension / 2f
    return when (shape) {
        is RoundedRectangularShape -> {
            val corners = shape.corners(size, layoutDirection, this)
            floatArrayOf(
                corners.topLeft.fastCoerceAtMost(maxRadius),
                corners.topRight.fastCoerceAtMost(maxRadius),
                corners.bottomRight.fastCoerceAtMost(maxRadius),
                corners.bottomLeft.fastCoerceAtMost(maxRadius),
            )
        }
        is AbsoluteRoundedCornerShape -> {
            floatArrayOf(
                shape.topStart.toPx(size, this).fastCoerceAtMost(maxRadius),
                shape.topEnd.toPx(size, this).fastCoerceAtMost(maxRadius),
                shape.bottomEnd.toPx(size, this).fastCoerceAtMost(maxRadius),
                shape.bottomStart.toPx(size, this).fastCoerceAtMost(maxRadius),
            )
        }
        is CornerBasedShape -> {
            val isLtr = layoutDirection == LayoutDirection.Ltr
            val topLeft = if (isLtr) shape.topStart.toPx(size, this) else shape.topEnd.toPx(size, this)
            val topRight = if (isLtr) shape.topEnd.toPx(size, this) else shape.topStart.toPx(size, this)
            val bottomRight = if (isLtr) shape.bottomEnd.toPx(size, this) else shape.bottomStart.toPx(size, this)
            val bottomLeft = if (isLtr) shape.bottomStart.toPx(size, this) else shape.bottomEnd.toPx(size, this)
            floatArrayOf(
                topLeft.fastCoerceAtMost(maxRadius),
                topRight.fastCoerceAtMost(maxRadius),
                bottomRight.fastCoerceAtMost(maxRadius),
                bottomLeft.fastCoerceAtMost(maxRadius),
            )
        }
        else -> FloatArray(4) { maxRadius }
    }
}

@Language("AGSL")
private const val Ios27BevelShaderString = """
uniform float2 size;
uniform float4 cornerRadii;
uniform float topIntensity;
uniform float bottomIntensity;

float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = coord - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);

    float vertMask = smoothstep(0.42, 0.92, abs(grad.y));
    float tbGain = mix(topIntensity, bottomIntensity, smoothstep(-0.3, 0.3, grad.y));
    float intensity = vertMask * tbGain;
    return half4(intensity, intensity, intensity, intensity);
}"""

@Language("AGSL")
private const val Ios27RimShaderString = """
uniform float2 size;
uniform float4 cornerRadii;
layout(color) uniform half4 color;
uniform float baseline;

float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = coord - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, gradRadius);

    float horizMask = smoothstep(0.55, 0.88, abs(grad.x));
    float intensity = baseline + (1.0 - baseline) * horizMask;
    return color * intensity;
}"""

@Language("AGSL")
private const val Ios27DarkInnerShadowShaderString = """
uniform float2 size;
uniform float4 cornerRadii;
uniform float shadowDepth;
uniform float maxAlpha;

float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 q = abs(coord) - (halfSize - float2(radius));
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = coord - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float distFromEdge = max(-sdRoundedRect(centeredCoord, halfSize, radius), 0.0);
    float vertT = clamp(1.0 - distFromEdge / max(shadowDepth, 1.0), 0.0, 1.0);
    float edgeFalloff = vertT * vertT * (3.0 - 2.0 * vertT);

    float2 grad = gradSdRoundedRect(centeredCoord, halfSize, radius);
    float topBottomMask = smoothstep(0.25, 0.85, abs(grad.y));

    float nx = clamp(abs(centeredCoord.x) / max(halfSize.x, 1.0), 0.0, 1.0);
    float horizWeight = mix(0.45, 1.0, smoothstep(0.0, 0.90, nx));

    float intensity = maxAlpha * edgeFalloff * topBottomMask * horizWeight;
    return half4(intensity, intensity, intensity, intensity);
}"""
