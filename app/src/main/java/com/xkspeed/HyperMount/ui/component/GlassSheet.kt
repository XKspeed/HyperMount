@file:OptIn(ExperimentalLayoutApi::class)

package com.xkspeed.HyperMount.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.xkspeed.HyperMount.ThemeState
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.ui.LocalGlasmioSheetContentPadding
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import com.xkspeed.HyperMount.ui.SheetFeedback
import com.xkspeed.HyperMount.ui.UiFeedback
import top.yukonga.miuix.kmp.blur.Backdrop as MiuixBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet

/**
 * 标题行里的控件（左主操作 / 右侧胶囊）按住时，让面板拖动暂时让位。
 *
 * 换官方 GlassBottomSheet 后，拖动只认它自己的 24dp 手柄区，标题行不在这块里，
 * 所以这个开关现在只作为按钮侧语义保留（onHeldChange 传进来即可，不会误拖面板）。
 */
val LocalHeaderControlHeld = compositionLocalOf<(Boolean) -> Unit> { {} }

/** 列表滚动偏移（px），驱动标题行按钮玻璃的重采样（samplingTick） */
val LocalSheetScrollOffset = compositionLocalOf<() -> Float> { { 0f } }

/** 面板内容距屏幕左右边的留白，与官方 insideMargin 对齐 */
private val SHEET_INSIDE_MARGIN = 24.dp

/**
 * 全项目统一的底部弹出面板。
 *
 * 面板底座、材质、渐进模糊、打开/关闭动效全部走 miuix 官方 [GlassBottomSheet]：
 * - 材质与顶部模糊共用同一份 containerColor 和「录了面板材质的采样源」，不会再发黑；
 * - 高度按内容自适应，上滑到顶、下拉关闭（放弃自研的无极档位）。
 *
 * 标题行仍是我们自己的 [GlassSheetHeader]（液态玻璃圆钮 + 搜索胶囊），作为官方的
 * headerBottomContent 塞进去 —— 官方只负责手柄 + 模糊带，按钮和胶囊保持我们的样子。
 *
 * @param title 无自定义 header 时用官方标题行显示；有 header 时忽略
 * @param header 自定义标题行（我们的 GlassSheetHeader），放在官方手柄下方
 * @param contentPadding 内容四周留白
 * @param scrollResetKey 变化时把列表滚回顶部
 * @param bottomBar 贴面板底边、浮在内容之上的操作栏（如快照多选栏）
 */
@Composable
fun GlassSheet(
    show: Boolean,
    onDismissRequest: () -> Unit,
    title: String? = null,
    header: (@Composable () -> Unit)? = null,
    /** iOS 风格的标题行；不传时 iOS 下用官方标题（只有一行文字） */
    iosHeader: (@Composable () -> Unit)? = null,
    /**
     * miuix 顶部左右两颗按钮，塞进官方 GlassBottomSheet 的 startAction/endAction 插槽。
     * 用我们自己的液态玻璃圆钮渲染（对标 iOS 的 IosSheetHeader），只在 miuix 下生效。
     */
    leadingAction: (@Composable () -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    scrollResetKey: Any? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (ThemeState.uiStyle == ThemeState.UI_STYLE_IOS) {
        IosGlassSheet(
            show = show,
            onDismissRequest = onDismissRequest,
            title = title,
            header = iosHeader,
            contentPadding = contentPadding,
            scrollResetKey = scrollResetKey,
            bottomBar = bottomBar,
            content = content,
        )
        return
    }
    // 页面级 miuix 采样源：面板玻璃材质采页面背景。调用点能读到，显式传进去，
    // 不依赖官方 renderInRootScaffold 时的 CompositionLocal 位置。
    val pageBackdrop = LocalGlassBackdrop.current
    val scrollState = rememberScrollState()

    // 换内容（列表/详情）时回到顶部
    LaunchedEffect(show, scrollResetKey) {
        if (show) scrollState.scrollTo(0)
    }

    // 面板开着的期间，页面层那条提示会被面板盖住：让页面宿主退场，改由面板内接力。
    DisposableEffect(show) {
        if (show) UiFeedback.onSheetShown()
        onDispose { if (show) UiFeedback.onSheetHidden() }
    }

    CompositionLocalProvider(
        LocalSheetScrollOffset provides { scrollState.value.toFloat() },
    ) {
        GlassBottomSheet(
            show = show,
            onDismissRequest = onDismissRequest,
            backdrop = pageBackdrop,
            progressiveBlur = true,
            scrollOffset = { scrollState.value.toFloat() },
            // 标题走官方；左右按钮走官方 startAction/endAction 插槽，放我们的玻璃圆钮。
            // header（自绘整行）仅在没有插槽按钮时兜底，避免和官方标题叠两行。
            title = if (header == null || leadingAction != null || trailingAction != null) title else null,
            startAction = leadingAction,
            endAction = trailingAction,
            insideMargin = DpSize(SHEET_INSIDE_MARGIN, 0.dp),
            headerBottomContent = {
                if (header != null && leadingAction == null && trailingAction == null) header()
            },
        ) { innerPadding ->
            Box(Modifier.fillMaxWidth()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        // innerPadding.top = header 高度：内容从它下面开始，滚动时又能
                        // 进入模糊层下面（官方 progressiveBlur 的既定口径）。
                        .padding(innerPadding)
                        .padding(contentPadding),
                ) {
                    content()
                    if (bottomBar != null) {
                        Spacer(Modifier.height(76.dp))
                    }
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
}


/**
 * iOS 风格的底部面板：Glasmio 官方 sheet（grabber + 34dp 圆角 + 背景采样）。
 *
 * miuix 那套仍是 [GlassBottomSheet]（渐进模糊 + 我们的液态玻璃标题行），
 * 两套各用各的，互不影响。
 */
@Composable
private fun IosGlassSheet(
    show: Boolean,
    onDismissRequest: () -> Unit,
    title: String?,
    header: (@Composable () -> Unit)?,
    contentPadding: PaddingValues,
    scrollResetKey: Any?,
    bottomBar: (@Composable () -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 采样源由 App 根布局统一注入（持续录制 + track 位置的共享 backdrop，可跨窗口采样），
    // 不再各自造纯色画布
    val backdrop = LocalBlurBackdrop.current
    val scrollState = rememberScrollState()
    // 顶栏模糊随滚动渐显：和示例（Sheets › Sheet）一样把 topBarBlurProgress
    // 喂给官方 sheet，滚 32dp 内从 0 到 1
    val density = LocalDensity.current
    val edgeProgress by remember {
        derivedStateOf {
            val span = with(density) { 32.dp.toPx() }
            (scrollState.value / span).coerceIn(0f, 1f)
        }
    }

    LaunchedEffect(show, scrollResetKey) {
        if (show) scrollState.scrollTo(0)
    }
    DisposableEffect(show) {
        if (show) UiFeedback.onSheetShown()
        onDispose { if (show) UiFeedback.onSheetHidden() }
    }

    GlasmioBottomSheet(
        onDismissRequest = onDismissRequest,
        visible = show,
        backdrop = backdrop,
        // 两段式：先半屏，上滑再撑满（官方默认 skipPartiallyExpanded = true 只有一段）
        skipPartiallyExpanded = false,
        topBarBlurProgress = edgeProgress,
        title = title ?: "",
        // 标题行由我们自己的 iOS 版画；不传就用官方标题
        topBar = header,
    ) {
        val sheetPadding = LocalGlasmioSheetContentPadding.current
        Box(Modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(sheetPadding)
                    .padding(contentPadding),
            ) {
                content()
                if (bottomBar != null) Spacer(Modifier.height(76.dp))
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
