package com.xkspeed.HyperMount.ui.component.glass

import android.graphics.BlurMaskFilter
import android.graphics.Path
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.graphics.toColorInt
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.xkspeed.HyperMount.ui.util.isInDarkTheme
import top.yukonga.miuix.kmp.basic.Icon
import com.xkspeed.HyperMount.ui.util.g2Capsule

/**
 * 稳定单例 onDrawBackdrop：内联 lambda 会被 DrawBackdropElement.equals 判为参数变化
 */
private val DefaultButtonOnDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit = {
    it()
}

/**
 * 顶栏液态玻璃圆钮（效果与 Sonify `widgets/basic/LiquidTopBarButton` 逐项对齐）：
 *
 * - 42dp 正圆，Capsule 形状 + `vibrancy + blur(4dp) + lens(8dp, 24dp)` 采样背后内容；
 * - 表面色固定（浅色白 50% / 深色 #1C1C1E 50%），不再做自适应亮度采样；
 * - iOS 27 双层描边（[classyabaWhiteEdge]：内缩 plusLighter 倒角 + 外圈 plusDarker 暗环）；
 * - 背后一圈环形投影（10dp 模糊，浅色下移 3.5dp、深色不偏移）；
 * - 按压放大 **6dp 当量**（42dp 圆约 14%），弥散高光跟随按压点，点击带 Confirm 触感。
 *
 * draggable = true 时按住可拖动：高光跟手、按钮朝手指方向微倾（≤5%）、松手回弹；
 * 此模式下拖动手势层会消费指针事件，点击改由 InteractiveHighlight 的 onTap 承接
 * （tap 判定 = 按下后未超过 touchSlop 即抬起），clickable 仅保留语义用途。
 */
@Composable
fun LiquidTopBarButton(
    onClick: () -> Unit,
    backdrop: Backdrop,
    icon: Painter,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    iconSize: Dp = 24.dp,
    iconOffset: DpOffset = DpOffset.Zero,
    buttonHeight: Dp = 42.dp,
    backdropAlpha: () -> Float = { 1f },
    iconTint: Color = Color.Unspecified,
    containerColor: Color = Color.Unspecified,
    draggable: Boolean = false,
    glowAlpha: () -> Float = { 1f },
    onHeldChange: (Boolean) -> Unit = {},
    consumeDrag: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    /** 图标自转角（度）：快照面板多选时把「＋」转 45° 变「×」用 */
    iconRotation: Float = 0f,
    /**
     * 图标缩放：多选态把「＋」转成「×」后，十字的外接正方形边长会从 L 缩到 L/√2，
     * 传 √2 才能把视觉尺寸拉回一致。与外层的按压缩放是两个独立图层，不会打架。
     */
    iconScale: Float = 1f,
    /**
     * 采样刷新节拍：在 effects 里读一次，state 变化时驱动 kyant 重采样 backdrop。
     * 面板标题行传滚动偏移，列表滚动时玻璃跟着更新；不传则只有按压/重组才刷新。
     */
    samplingTick: () -> Float = { 0f },
) {
    val rotation by animateFloatAsState(targetValue = iconRotation, label = "buttonIconRotation")
    val iconScaleAnim by animateFloatAsState(targetValue = iconScale, label = "buttonIconScale")
    val hapticFeedback = LocalHapticFeedback.current
    val isLightTheme = !isInDarkTheme()
    // 玻璃模糊强度倍率：在组合体内读，拖动设置页滑块时这颗按钮当场跟着变
    val glassScale = glassBlurScale
    val currentOnClick by rememberUpdatedState(onClick)
    // 长按回调会随多选态切换（进多选后长按要失效），用 rememberUpdatedState 取最新值，
    // 否则 InteractiveHighlight 在 remember 里只创建一次会一直拿着进多选前那个闭包
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val hasLongPress = onLongPress != null
    val resolvedContainerColor = if (containerColor != Color.Unspecified) containerColor
    else if (isLightTheme) Color.White.copy(alpha = 0.5f)
    else Color(0xFF1C1C1E).copy(alpha = 0.5f)
    val resolvedContentColor =
        if (isLightTheme) Color.Black.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.85f)
    // 浅色与深色统一采用 iOS 27 的双层描边；highlight 传 null 避免重复开离屏层
    val shadowColor = if (isLightTheme) "#06000000".toColorInt() else "#20000000".toColorInt()
    val interactionSource = remember { MutableInteractionSource() }
    val animationScope = rememberCoroutineScope()
    val interactiveHighlight = remember(animationScope) {
        InteractiveHighlight(
            animationScope = animationScope,
            // draggable 时手势层会吃掉指针事件、clickable 收不到点击，
            // 未拖动即抬起由 onTap 承接点击（含触感）
            onTap = {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                currentOnClick()
            },
            glowAlpha = glowAlpha,
            onHeldChange = onHeldChange,
            consumeDrag = consumeDrag,
            onLongPress = if (hasLongPress) {
                { hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress); currentOnLongPress?.invoke() }
            } else null,
        )
    }

    Box(
        modifier = modifier
            // 按压缩放 + 拖动倾斜作用在整个按钮（投影/玻璃/描边/图标同一图层），
            // 而不是 drawBackdrop 的采样层：采样层内动会让磨砂内容在固定的圆形
            // 窗口里滑动（看着像被圆罩圈住），图标也不会跟玻璃一起动。
            .graphicsLayer {
                // 滚动偏移在这一层读一次：与 pressProgress 同理，snapshot state
                // 变化时这一层重绘，内部的 drawBackdrop 跟着重新采样。此前只放在
                // effects lambda 里，实测滚动不刷新、只有按压（pressProgress 变化
                // 触发本层重绘）才刷新，故在这里补一条读取。
                @Suppress("UNUSED_EXPRESSION")
                samplingTick()
                val progress = interactiveHighlight.pressProgress
                // 按压放大 +6dp 当量（42dp 圆 ≈ 14%）
                val scale = 1f + 6f.dp.toPx() / buttonHeight.toPx() * progress
                scaleX = scale
                scaleY = scale
                val pressOffset = interactiveHighlight.offset
                translationX = size.minDimension * 0.05f * pressOffset.x / size.maxDimension
                translationY = size.minDimension * 0.05f * pressOffset.y / size.maxDimension
            }
            .size(buttonHeight)
            .drawWithCache {
                // 环形投影：在圆外扩一圈再模糊，只保留环本身（内外圆方向相反抵消中间部分）
                val path = Path()
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                var lastBlur = -1f
                onDrawBehind {
                    val spread = backdropAlpha()
                    if (spread > 0.01f) {
                        val blurRadius = (10f * density * spread).coerceAtLeast(0.1f)
                        val shadowSpread = (if (isLightTheme) 1f else 2f) * density * spread
                        val shadowOffsetY = if (isLightTheme) 3.5f * density * spread else 0f
                        val outerRadius = size.minDimension / 2f + shadowSpread
                        val innerRadius = size.minDimension / 2f
                        path.rewind()
                        path.addCircle(center.x, center.y + shadowOffsetY, outerRadius, Path.Direction.CW)
                        path.addCircle(center.x, center.y, innerRadius, Path.Direction.CCW)
                        paint.color = android.graphics.Color.argb(
                            (android.graphics.Color.alpha(shadowColor) * 3.2f)
                                .coerceAtMost(255f).toInt(),
                            android.graphics.Color.red(shadowColor),
                            android.graphics.Color.green(shadowColor),
                            android.graphics.Color.blue(shadowColor)
                        )
                        if (blurRadius != lastBlur) {
                            lastBlur = blurRadius
                            paint.maskFilter = BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.NORMAL)
                        }
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawPath(path, paint)
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(buttonHeight)
                .clip(g2Capsule())
                .clickable(
                    interactionSource = interactionSource,
                    role = Role.Button,
                    // draggable 模式下点击唯一走 onTap，这里留空避免双触发
                    onClick = {
                        if (!draggable) {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                            currentOnClick()
                        }
                    },
                )
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { g2Capsule() },
                    // 与 Sonify 底栏胶囊 / 迷你播放器收起态逐项对齐：vibrancy + blur(4dp) + lens(8,24)。
                    // lens 不用底栏的 16/32——42dp 小圆上 16dp 折射带宽占比过大，会糊成一圈。
                    effects = {
                        // 读一次即可建立 snapshot 订阅：列表滚动时 kyant 会 invalidate
                        // 重采样，否则玻璃只在按压/展开（外层图层重绘）时才更新
                        samplingTick()
                        vibrancy()
                        blur(4f.dp.toPx() * glassScale)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            lens(8f.dp.toPx(), 24f.dp.toPx())
                        }
                    },
                    highlight = classyabaBlackRim,
                    shadow = { null },
                    layerBlock = {
                        // 只保留滚动联动的玻璃淡入；按压/拖动变换已上移到外层整体图层
                        alpha = backdropAlpha()
                    },
                    onDrawBackdrop = DefaultButtonOnDrawBackdrop,
                    onDrawSurface = {
                        drawRect(resolvedContainerColor)
                        drawRect(Color.Black.copy(alpha = 0.03f * interactiveHighlight.pressProgress))
                    }
                )
                // 浅色与深色统一使用 iOS 27 双层立体描边（内缩 plusLighter 倒角 + 外圈 plusDarker 暗环）
                .classyabaWhiteEdge(g2Capsule(), darkTheme = !isLightTheme)
                .then(interactiveHighlight.modifier)
                .then(
                    if (draggable) interactiveHighlight.gestureModifier
                    else interactiveHighlight.pressOnlyModifier
                )
                .zIndex(0f)
        )
        Icon(
            painter = icon,
            contentDescription = contentDescription,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    rotationZ = rotation
                    scaleX = iconScaleAnim
                    scaleY = iconScaleAnim
                }
                .offset(iconOffset.x, iconOffset.y)
                .zIndex(1f),
            tint = if (iconTint != Color.Unspecified) iconTint else resolvedContentColor
        )
    }
}
