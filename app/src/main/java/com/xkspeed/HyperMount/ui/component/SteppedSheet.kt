@file:OptIn(ExperimentalLayoutApi::class)

package com.xkspeed.HyperMount.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.UnevenRoundedRectangle
import com.xkspeed.HyperMount.ui.SheetFeedback
import com.xkspeed.HyperMount.ui.UiFeedback
import com.xkspeed.HyperMount.ui.component.glass.glassBlurScale
import com.xkspeed.HyperMount.ui.util.g2Capsule
import com.xkspeed.HyperMount.ui.util.isInDarkTheme
import top.yukonga.miuix.kmp.material.EdgeStrokes
import top.yukonga.miuix.kmp.material.edgeStroke
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 能拉到的最高处：屏幕高度的 80% */
private const val SHEET_MAX_FRACTION = 0.80f

/**
 * 初始张开的比例。
 *
 * 面板本身没有「最小高度」—— 内容自己撑多高就是多高，短列表就矮矮一条。
 * 这个 0.5 是给内容加的天花板：内容比半屏还高时，先露半屏，剩下的往上滑看。
 */
private const val SHEET_START_FRACTION = 0.50f

/**
 * 已经缩到底、还继续往下拖这么多就关面板。
 *
 * 滚动容器在顶部不会消费下拉位移，但它的过滚动特效会把这截吃掉，
 * 传不到面板自己的关闭手势 —— 所以由 [SheetWindow] 自己攒位移判关闭。
 */
private val PULL_DOWN_TO_DISMISS = 72.dp

/** 面板顶部圆角：与库默认一致 */
private val SHEET_CORNER = 28.dp

/** 库原来的拖拽手柄区高度：标题行走 offset 时按它算，别改 */
private val SHEET_HANDLE_AREA = 24.dp

/**
 * 面板内容距屏幕左右边的基准留白。
 *
 * 旧版走库的 `WindowBottomSheet`，默认 `insideMargin = 24dp`（水平），整块内容
 * （含标题与列表）都在这层内边距里；改成根层自绘后要自己补回来。
 * 调用方的 `contentPadding` 叠在这层之上，与旧版口径一致。
 */
private val SHEET_INSIDE_MARGIN = 24.dp

/**
 * 标题行里的控件（左主操作 / 右侧胶囊）按住时，让面板自己的拖动暂时让位。
 *
 * 控件区在 header 浮层上，命中到不了列表，但 header 容器那条 draggable 仍在：
 * 按住按钮下滑会被它当成拖面板、甚至攒够距离关掉面板。控件把自己的手势吃掉后，
 * 再通过这个开关把 header 的拖动临时关掉，抬起即恢复。调用方只要在控件的
 * pointerInput 里 set(true)/set(false) 即可，不用自己接状态。
 */
val LocalHeaderControlHeld = compositionLocalOf<(Boolean) -> Unit> { {} }

/**
 * 高度可连续调节的底部弹出（全项目统一）
 *
 * **渲染在页面根层**（[OverlayHost]），不是独立 Dialog 窗口：
 * 只有这样才采得到页面 backdrop，面板才能做成和 miuix Glass Component 同一套的
 * 玻璃（60dp 背景模糊 + 表面色层 + bloom 描边）。拖动 / 档位 / 键盘这些行为全是
 * 我们自己这一套，没有换成库的玻璃弹层。
 *
 * 高度 = min(内容自然高度, 当前比例 × 屏高)，比例在 50% 与 80% 之间无极滑动：
 * - 打开时停在「内容高度，最多半屏」
 * - 内容比半屏矮时，面板就是内容那么高，不再有硬性留白
 * - 上滑连续撑高，到 80% 封顶，之后上滑才交给内容自己滚
 * - 内容已经贴顶时下拉，连续收回；缩到起点再往下就关面板
 *
 * @param title 简单标题，自绘 [header] 时不生效
 * @param header 自绘标题行，回调参数是「是否已经拉到最高」
 * @param headerHeight [header] 的高度，内容首项会空出这段
 * @param headerLift 把 [header] 往上抬多少，用来吃掉面板顶端的留白
 * @param hideHandle 隐藏顶部拖拽条（拖拽手势仍然可用）
 * @param contentPadding 内容四周留白
 * @param scrollResetKey 换内容时把滚动位置归零
 * @param headerDragEnabled 标题行能不能拖着调高度
 */
@Composable
fun SteppedBottomSheet(
    show: Boolean,
    title: String? = null,
    onDismissRequest: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    header: (@Composable (expanded: Boolean) -> Unit)? = null,
    headerHeight: Dp = 0.dp,
    headerLift: Dp = 0.dp,
    hideHandle: Boolean = false,
    headerDragEnabled: Boolean = true,
    scrollResetKey: Any? = null,
    /** 贴面板底边、浮在内容之上的操作栏（如快照多选栏）。不传则不占空间 */
    bottomBar: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val entry = remember { OverlayEntry() }
    // 在页面这一层取：面板本体在根层组合，拿不到页面的 CompositionLocal。
    // 取不到（面板写在 ScrollPage 之外）就退回实色面，不拿别的页面的采样层凑数
    val pageBackdrop = LocalPageBackdrop.current

    // 面板开着的期间，页面层那条提示会被面板盖住：让页面那处宿主退场，
    // 改由面板自己这份接力
    DisposableEffect(show) {
        if (show) UiFeedback.onSheetShown()
        onDispose { if (show) UiFeedback.onSheetHidden() }
    }

    // 页面离开组合时把登记撤掉，别留一个孤儿宿主
    DisposableEffect(Unit) {
        onDispose { if (OverlayHost.sheet === entry) OverlayHost.sheet = null }
    }

    // 每次重组刷新一次内容（闭包捕获最新的参数与状态）；关闭后还要靠它把
    // show=false 送进去，退场动画跑完再撤登记
    SideEffect {
        if (show) OverlayHost.sheet = entry
        if (OverlayHost.sheet === entry) {
            entry.update {
                SheetWindow(
                    show = show,
                    backdrop = pageBackdrop,
                    title = title,
                    contentPadding = contentPadding,
                    header = header,
                    headerHeight = headerHeight,
                    headerLift = headerLift,
                    hideHandle = hideHandle,
                    headerDragEnabled = headerDragEnabled,
                    scrollResetKey = scrollResetKey,
                    bottomBar = bottomBar,
                    onDismissRequest = onDismissRequest,
                    onClosed = {
                        if (OverlayHost.sheet === entry) OverlayHost.sheet = null
                    },
                    content = content,
                )
            }
        }
    }
}

/**
 * 根层上的面板本体：遮罩 + 滑入滑出 + 玻璃面 + 原有的高度/拖动逻辑。
 *
 * 与旧版（WindowBottomSheet）的差别只有两点：进出场动画自己画，
 * 关面板不再走库的 dismiss，而是回调 [onDismissRequest]。
 */
@Composable
private fun SheetWindow(
    show: Boolean,
    backdrop: Backdrop?,
    title: String?,
    contentPadding: PaddingValues,
    header: (@Composable (expanded: Boolean) -> Unit)?,
    headerHeight: Dp,
    headerLift: Dp,
    hideHandle: Boolean,
    headerDragEnabled: Boolean,
    scrollResetKey: Any?,
    bottomBar: (@Composable () -> Unit)?,
    onDismissRequest: () -> Unit,
    onClosed: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val density = LocalDensity.current
    val screenPx = with(density) { screenHeight.toPx() }
    val scrollState = rememberScrollState()

    // 当前允许的最大高度占比，跟着手指连续变
    var fraction by remember { mutableFloatStateOf(SHEET_START_FRACTION) }
    // 面板实际被撑到多高（px）：用来分辨「是内容顶住的」还是「比例顶住的」
    var actualPx by remember { mutableStateOf(0) }
    // 缩到底以后继续下拉累积的距离，够长了就关面板
    var pullDown by remember { mutableFloatStateOf(0f) }

    val progress = remember { Animatable(0f) }
    var mounted by remember { mutableStateOf(false) }

    LaunchedEffect(show) {
        if (show) {
            mounted = true
            fraction = SHEET_START_FRACTION
            pullDown = 0f
            scrollState.scrollTo(0)
            progress.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 380f))
        } else if (mounted) {
            progress.animateTo(0f, tween(200))
            mounted = false
            onClosed()
        }
    }

    // 换内容时回到顶部：不移这一下，详情会停在列表那一屏的偏移上
    LaunchedEffect(scrollResetKey) {
        if (show) scrollState.scrollTo(0)
    }

    if (!mounted) return

    BackHandler(enabled = show) { onDismissRequest() }

    val p = progress.value
    val isLight = !isInDarkTheme()
    val shape = remember {
        UnevenRoundedRectangle(
            topStart = SHEET_CORNER,
            topEnd = SHEET_CORNER,
            bottomEnd = 0.dp,
            bottomStart = 0.dp,
        )
    }
    // 与 miuix GlassBottomSheet 同口径：浅色 0.72 白、深色 0.72 的 #1C1C1E
    val surfaceColor =
        if (isLight) Color.White.copy(alpha = 0.72f) else Color(0xFF1C1C1E).copy(alpha = 0.72f)

    val pullThreshold = with(density) { PULL_DOWN_TO_DISMISS.toPx() }

    /**
     * 一套比例调整逻辑，两个入口共用：
     * - 列表贴顶时的下拉、上滑 → nestedScroll（在列表上拖）
     * - 标题行上的拖动 → 自己那条 draggable（标题行是浮层，列表收不到那里的手势）
     *
     * 返回 true 表示这段位移真的改了 [fraction]（nestedScroll 据此决定消不消费）；
     * 累积够了下拉关闭时返回 false —— 那截位移本来就要让给列表的过滚动特效。
     */
    val dragBy: (Float) -> Boolean = { dy ->
        // 面板已经等于内容高度，意味着再缩也只能缩掉内容
        val contentBound = actualPx > 0 && actualPx < fraction * screenPx - 2f
        when {
            dy < 0f -> {
                pullDown = 0f
                if (contentBound || fraction >= SHEET_MAX_FRACTION) {
                    false
                } else {
                    fraction = (fraction - dy / screenPx).coerceAtMost(SHEET_MAX_FRACTION)
                    true
                }
            }
            dy > 0f && scrollState.value == 0 -> {
                if (!contentBound && fraction > SHEET_START_FRACTION) {
                    // 先把已经撑开的部分收回去
                    pullDown = 0f
                    fraction = (fraction - dy / screenPx).coerceAtLeast(SHEET_START_FRACTION)
                    true
                } else {
                    // 没得缩了，继续下拉就是要关面板
                    pullDown += dy
                    if (pullDown >= pullThreshold) {
                        pullDown = 0f
                        onDismissRequest()
                    }
                    false
                }
            }
            else -> false
        }
    }
    val currentDragBy by rememberUpdatedState(dragBy)

    val nested = remember(density, pullThreshold) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                if (currentDragBy(available.y)) available else Offset.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                Velocity.Zero
        }
    }
    val headerDrag = rememberDraggableState { delta -> dragBy(delta) }

    Box(Modifier.fillMaxSize()) {
        // 遮罩：和 GlassBottomSheet 的 ScrimColor 一致（20% 黑），跟着进出场渐变
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = p }
                .background(Color.Black.copy(alpha = 0.2f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest,
                ),
        )

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                // 列表贴顶时的上滑 / 下拉交给这套比例逻辑
                .nestedScroll(nested)
                // 出场时整块往下推走（高度在绘制期才知道，用图层自己的 size）
                .graphicsLayer { translationY = (1f - p) * size.height }
                .then(
                    if (backdrop != null) {
                        Modifier
                            .drawBackdrop(
                                backdrop = backdrop,
                                shape = { shape },
                                effects = { blur(60.dp.toPx() * glassBlurScale) },
                                highlight = { null },
                                shadow = { Shadow.Default },
                                innerShadow = { null },
                                onDrawSurface = { drawRect(surfaceColor) },
                            )
                            .edgeStroke(
                                shape = shape,
                                stroke = if (isLight) EdgeStrokes.MiddleLight else EdgeStrokes.MiddleDark,
                            )
                    } else {
                        Modifier.background(MiuixTheme.colorScheme.surface, shape)
                    }
                )
                // 内容裁进面板形状；放在 drawBackdrop 之后，投影不会被裁掉
                .clip(shape)
                .heightIn(max = screenHeight * fraction)
                .onSizeChanged { actualPx = it.height }
                .windowInsetsPadding(
                    WindowInsets.ime.union(WindowInsets.navigationBars)
                        .only(WindowInsetsSides.Bottom)
                ),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = SHEET_INSIDE_MARGIN)
                    .padding(contentPadding),
            ) {
                // 库原来有一块 24dp 的拖拽手柄区，内容从它下面开始；
                // 标题行按 -headerLift 上移正好贴到面板顶。这里把这块补回来，
                // 几何与旧版完全一致，改动只发生在材质与宿主上
                Spacer(Modifier.height(SHEET_HANDLE_AREA))
                // 标题行是浮层，这里空出它的高度
                val gap = (headerHeight - headerLift).coerceAtLeast(0.dp)
                if (header != null && gap > 0.dp) {
                    Spacer(Modifier.height(gap))
                } else if (header == null && title != null) {
                    top.yukonga.miuix.kmp.basic.Text(
                        text = title,
                        style = MiuixTheme.textStyles.title2,
                        // 水平留白由外层 Column 的 SHEET_INSIDE_MARGIN 给（旧版库里
                        // 标题行的左右边距也来自 insideMargin，标题自己不再叠 24dp）
                        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                    )
                }
                content()
                if (bottomBar != null) {
                    Spacer(Modifier.height(76.dp))
                }
            }
            if (header != null) {
                var controlHeld by remember { mutableStateOf(false) }
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        // 旧版里标题行也在库的 insideMargin 内，这里同步补上，
                        // 标题行的按钮才不会比列表更贴屏幕边
                        .padding(horizontal = SHEET_INSIDE_MARGIN)
                        // 面板顶就是内容顶（库那 24dp 手柄区用 Column 里的 Spacer 补的），
                        // 所以这里不再上移，贴在面板顶即可
                        .height(headerHeight)
                        .draggable(
                            state = headerDrag,
                            orientation = Orientation.Vertical,
                            enabled = headerDragEnabled && !controlHeld,
                            onDragStopped = { pullDown = 0f },
                        ),
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalHeaderControlHeld provides { controlHeld = it },
                    ) {
                        header(fraction >= SHEET_MAX_FRACTION)
                    }
                }
            }
            if (header == null && !hideHandle) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                        .size(width = 45.dp, height = 4.dp)
                        .clip(g2Capsule())
                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.18f)),
                )
            }
            if (bottomBar != null) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = SHEET_INSIDE_MARGIN + 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    bottomBar()
                }
            }
            SheetFeedback(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = SHEET_INSIDE_MARGIN + 16.dp)
                    .padding(bottom = if (bottomBar != null) 76.dp else 12.dp),
            )
        }
    }
}
