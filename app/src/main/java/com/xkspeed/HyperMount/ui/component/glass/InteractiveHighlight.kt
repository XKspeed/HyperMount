package com.xkspeed.HyperMount.ui.component.glass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** 长按判定阈值：与系统 ViewConfiguration 的长按时间接近 */
private const val LONG_PRESS_MS = 400L

class InteractiveHighlight(
    private val animationScope: CoroutineScope,
    private val position: (Size, Offset) -> Offset = { _, offset -> offset },
    /** 光晕半径倍率：下拉面板展开过程中要收小 否则收起态的光会漫出小圆 */
    private val radiusScale: () -> Float = { 1f },
    /** 固定的半径基数（dp） 0 = 按节点短边算；面板用固定值 避免选项越多光晕越大 */
    private val radiusBaseDp: androidx.compose.ui.unit.Dp = 0.dp,
    // 手势层叠在被选中 Tab 上方 普通点击不会穿透到底下的 Tab 按钮；
    // "按下后未拖动即抬起"视为点按当前选中 Tab（iOS 再点回根部语义）
    private val onTap: () -> Unit = {},
    /**
     * 与 [onTap] 二选一：一整块里分成几格、要按落点决定动作时用它。
     * 参数是手指按下点（本节点局部坐标），判定逻辑交给调用方。
     */
    private val onTapAt: ((Offset) -> Unit)? = null,
    /** 高光强度：面板标题行在无玻璃底的低档位传 0，避免空按钮上还泛一团光 */
    private val glowAlpha: () -> Float = { 1f },
    /**
     * 拖动时消费指针事件：面板标题行的左右控件用它挡住父级 header 的 draggable，
     * 按住控件下滑就不会调高度 / 关闭面板。Main pass 子先于父，这里 consume 后
     * 父级 draggable 的 slop 检测看到 isConsumed 就取消。
     */
    private val consumeDrag: Boolean = false,
    /** 按住 / 松开的回调：面板标题行借此临时关掉 header 的 draggable */
    private val onHeldChange: (Boolean) -> Unit = {},
    /**
     * 长按（按住超过 [LONG_PRESS_MS] 且没拖动）回调。触发后这次手势不再算点按。
     * 标题行左上角那颗「＋」用它进多选。
     */
    private val onLongPress: (() -> Unit)? = null,
) {
    private val press = Animatable(0f, 0.001f)
    private val location = Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)
    private var start = Offset.Zero
    private var dragDistance = 0f
    private var longPressFired = false
    private var longPressJob: Job? = null

    // LiquidTopBarButton 需要在绘制期读取按压进度（layerBlock 缩放）与按压位移（向手指偏移）
    val pressProgress: Float get() = press.value
    val offset: Offset get() = location.value - start

    /**
     * 外部驱动接口（与 [gestureModifier] 同一套动画，供已消费指针事件的手势层
     * 直接调用）：下拉面板的滑选手势会消费事件，自挂的 inspectDragGestures 看到
     * isConsumed 即取消——高光/形变需要由手势层经这三个方法全程驱动。
     * 坐标是**本节点局部坐标系**。
     */
    fun externalDragStart(position: Offset) {
        start = position
        animationScope.launch {
            launch { press.animateTo(1f, spring(0.5f, 300f, 0.001f)) }
            launch { location.snapTo(start) }
        }
    }

    fun externalDragMove(position: Offset) {
        animationScope.launch { location.snapTo(position) }
    }

    fun externalDragEnd() {
        animationScope.launch {
            launch { press.animateTo(0f, spring(0.5f, 300f, 0.001f)) }
            launch { location.animateTo(start, spring(0.5f, 300f, Offset.VisibilityThreshold)) }
        }
    }

    // 弥散高光：官方 demo 同款 AGSL 径向 smoothstep 渐隐 + Plus 混合；
    // 之前简化成 drawCircle 纯色圆 边缘生硬 视觉上退化为半透明遮罩
    private val shader =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(
                """
uniform float2 size;
layout(color) uniform half4 color;
uniform float radius;
uniform float2 position;

half4 main(float2 coord) {
    float dist = distance(coord, position);
    float intensity = smoothstep(radius, radius * 0.5, dist);
    return color * intensity;
}"""
            )
        } else {
            null
        }

    val modifier = Modifier.drawWithContent {
        // 高光整体强度再乘一层外部开关：面板低档位没有玻璃底时压到 0，
        // 表现和左侧那颗一样（只剩图标缩放 + 微倾，不泛白光）
        val progress = press.value * glowAlpha().coerceIn(0f, 1f)
        if (progress > 0f) {
            val center = position(size, location.value)
            // 半径：给了固定基数就用它 否则按节点短边 1.5 倍
            val baseRadius = if (radiusBaseDp > 0.dp) {
                radiusBaseDp.toPx()
            } else {
                size.minDimension * 1.5f
            }
            val glowRadius = baseRadius * radiusScale()
            if (shader != null) {
                drawRect(
                    Color.White.copy(0.08f * progress),
                    blendMode = BlendMode.Plus
                )
                shader.apply {
                    setFloatUniform("size", size.width, size.height)
                    setColorUniform("color", Color.White.copy(0.15f * progress).toArgb())
                    setFloatUniform("radius", glowRadius)
                    setFloatUniform(
                        "position",
                        center.x.fastCoerceIn(0f, size.width),
                        center.y.fastCoerceIn(0f, size.height)
                    )
                }
                drawRect(
                    ShaderBrush(shader),
                    blendMode = BlendMode.Plus
                )
            } else {
                // API < 33 无 AGSL：径向渐变模拟弥散 避免纯色圆的遮罩感
                val radius = glowRadius
                drawCircle(
                    Brush.radialGradient(
                        listOf(Color.White.copy(0.15f * progress), Color.Transparent),
                        center = center,
                        radius = radius
                    ),
                    radius = radius,
                    center = center,
                    blendMode = BlendMode.Plus
                )
            }
        }
        drawContent()
    }
    val gestureModifier = Modifier.pointerInput(animationScope) {
        inspectDragGestures(
            onDragStart = { down ->
                start = down.position
                dragDistance = 0f
                longPressFired = false
                onHeldChange(true)
                animationScope.launch {
                    launch { press.animateTo(1f, spring(0.5f, 300f, 0.001f)) }
                    launch { location.snapTo(start) }
                }
                // 按住不动超时就认成长按；带 onLongPress 才起这条计时（其它按钮零开销）
                if (onLongPress != null) {
                    longPressJob?.cancel()
                    longPressJob = animationScope.launch {
                        delay(LONG_PRESS_MS)
                        if (dragDistance < viewConfiguration.touchSlop) {
                            longPressFired = true
                            onLongPress()
                        }
                    }
                }
            },
            onDragEnd = {
                longPressJob?.cancel()
                onHeldChange(false)
                animationScope.launch {
                    launch { press.animateTo(0f, spring(0.5f, 300f, 0.001f)) }
                    launch { location.animateTo(start, spring(0.5f, 300f, Offset.VisibilityThreshold)) }
                }
                // 长按触发过就别再当点按（否则长按进多选后立刻又退出）
                if (!longPressFired && dragDistance < viewConfiguration.touchSlop) {
                    if (onTapAt != null) onTapAt.invoke(start) else onTap()
                }
                longPressFired = false
            },
            onDragCancel = {
                longPressJob?.cancel()
                onHeldChange(false)
                animationScope.launch {
                    press.animateTo(0f, spring(0.5f, 300f, 0.001f))
                    location.animateTo(start, spring(0.5f, 300f, Offset.VisibilityThreshold))
                }
                longPressFired = false
            }
        ) { change, _ ->
            dragDistance += change.positionChange().getDistance()
            animationScope.launch { location.snapTo(change.position) }
            // 一旦拖动超过 slop，长按就不成立了，撤销计时
            if (dragDistance >= viewConfiguration.touchSlop) longPressJob?.cancel()
            // Main pass 子先于父：这里吃掉位移，父级 header draggable 的
            // awaitTouchSlopOrCancellation 看到 isConsumed 就放弃这次手势
            if (consumeDrag) change.consume()
        }
    }

    // 仅按压版：不消费指针事件、不跟手拖动 用 clickable 的按钮仍能正常收到点击
    // 按下时把 location 吸附到按压点 弥散高光从手指位置绽开（Nexio 原版 pressOnly
    // 不更新 position 高光会固定在 (0,0) 角落 这里修正）
    val pressOnlyModifier: Modifier =
        Modifier.pointerInput(animationScope) {
            awaitEachGesture {
                val down = awaitFirstDown()
                start = down.position
                animationScope.launch {
                    location.snapTo(down.position)
                    press.animateTo(1f, spring(0.5f, 300f, 0.001f))
                }
                // 等待所有手指释放再回落 避免多指场景提前熄灭
                do {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                } while (event.changes.any { it.pressed })
                animationScope.launch {
                    press.animateTo(0f, spring(0.5f, 300f, 0.001f))
                }
            }
        }
}
