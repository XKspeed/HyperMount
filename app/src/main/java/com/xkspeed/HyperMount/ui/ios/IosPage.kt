package com.xkspeed.HyperMount.ui.ios

import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xkspeed.HyperMount.R
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.util.stableNavigationBarHeight
import com.xkspeed.HyperMount.ui.util.stableStatusBarHeight
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.createAnimatedBlurComposeRenderEffect
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.scaffold.GlasmioPageBody
import io.github.neoruaa.glasmio.ui.GlasmioTopBar
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderCollapseState
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdgeState
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioPopUpButton
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.GlasmioSwitch

/**
 * 当前页面是否已经自带 16dp 横向留白。
 *
 * 二级页走 [IosPage]，它用 `horizontalContentPadding` 给整列内容留了
 * 16dp；一级页走项目自己的 `ScrollPage`，列表没有横向留白。分组卡 / 卡外滑杆要按
 * 这个值决定自己补不补——补齐时卡片才不贴屏幕左右边缘，二级页又不会变成 32dp。
 */
val LocalIosPageHasHorizontalInset = staticCompositionLocalOf { false }

/** 内容首项与工具栏底边的间距：见 GlasmioPinnedPage 的 `toolbarHeight + 10dp` */
private val IosToolbarContentGap = 10.dp

/** 返回键圆钮直径：与 miuix 的 GlassBackButton 同值 */
private val IosBackButtonSize = 42.dp

/** 返回键图标边长：与 miuix 的 GlassBackButton 同值 */
private val IosBackIconSize = 18.dp

/**
 * 返回键图标左移：照搬 miuix GlassBackButton 的 iconOffset（实心箭头重心偏右，
 * 左移 2dp 才视觉居中）。这是图标在圆钮内的光学偏移，不改按钮本身位置——
 * 官方 GlasmioToolbarActionGroup 仍负责左右摆位与按压扩散。
 */
private val IosBackIconOffsetX = (-2).dp

/**
 * iOS 二级页骨架：折叠大标题 + 玻璃返回键 + 顶栏动作。
 *
 * 没有直接用 `GlasmioPinnedListPage`：它的返回键是固定写法（SfSymbol 细箭头、默认直径），
 * 项目里要的是 miuix 那套实心箭头 + 42dp 圆钮 + 16.5dp 左边距。这里用官方公开的
 * [GlasmioPageBody] / [GlasmioTopBar] 自己拼一份，返回键换成 [IosBackButton]，
 * 其余（折叠曲线、顶栏模糊、滚动条、页面 backdrop）都沿用官方实现。
 */
@Composable
fun IosPage(
    title: String,
    onBack: (() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    actions: @Composable RowScope.() -> Unit = {},
    /** 页面级浮层（弹层 / 调色盘）：拿到与页面同一份真实 backdrop，弹层玻璃才能采到背后内容 */
    overlay: @Composable BoxScope.(Backdrop) -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    CompositionLocalProvider(LocalIosPageHasHorizontalInset provides true) {
        val colors = LocalGlassColors.current
        val collapse = rememberGlasmioHeaderCollapseState(listState)
        val scrollEdge = rememberGlasmioHeaderScrollEdgeState(listState)
        val backdrop = rememberLayerBackdrop()

        // 顶部避让用持久化状态栏高度：系统栏临时隐藏时顶栏与返回键不跟着跳
        val headerTop = stableStatusBarHeight()
        val toolbarHeight = headerTop + 62.dp
        val bottomInset = stableNavigationBarHeight()
        val contentPadding = remember(toolbarHeight, bottomInset) {
            PaddingValues(
                start = 16.dp,
                top = toolbarHeight + IosToolbarContentGap,
                end = 16.dp,
                bottom = bottomInset + 28.dp + 24.dp,
            )
        }

        val navigation: (@Composable () -> Unit)? = onBack?.let { back ->
            { IosBackButton(back) }
        }

        CompositionLocalProvider(LocalContentColor provides colors.content) {
            Box(Modifier.fillMaxSize()) {
                GlasmioPageBody(
                    contentPadding = contentPadding,
                    scrollBarState = listState,
                    topBarBlurProgress = { scrollEdge.value },
                    backgroundColor = colors.groupedBackground,
                    backdrop = backdrop,
                ) { padding ->
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = padding,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item(key = "ios-large-title:$title") {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        val progress = collapse.value.coerceIn(0f, 1f)
                                        alpha = 1f - progress
                                        val scale = 1f - 0.04f * progress
                                        scaleX = scale
                                        scaleY = scale
                                        transformOrigin =
                                            androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            val blurPx = 6.dp.toPx() * progress
                                            clip = blurPx >= 0.5f
                                            renderEffect = if (blurPx >= 0.5f) {
                                                createAnimatedBlurComposeRenderEffect(
                                                    blurPx,
                                                    Shader.TileMode.CLAMP,
                                                    size,
                                                )
                                            } else {
                                                null
                                            }
                                        }
                                    }
                                    .offset(y = (-10).dp)
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = title,
                                    style = IosTypography.largeTitle,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.content,
                                )
                            }
                        }
                        content()
                    }
                }

                CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                    GlasmioTopBar(
                        title = title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = headerTop)
                            .align(Alignment.TopCenter),
                        collapseProgressProvider = { collapse.value },
                        navigation = navigation,
                        actions = actions,
                    )
                }

                // 弹层浮层：把页面这份真实 backdrop 传出去，避免弹层只能拿纯色兜底。
                // 与 ScrollPage 的 overlay 槽位同一套做法。
                overlay(backdrop)
            }
        }
    }
}

/**
 * 返回键：交给 [GlasmioTopBar] 内置的官方 `GlasmioToolbarActionGroup` 统一摆位。
 *
 * 官方 group 把 navigation 与 actions 分别放进各自的胶囊，共用同一套
 * Navigation 材质、按压物理与扩散高光——这就是 demo 里左右按钮对齐且按压一致的做法。
 * 按钮本身的位置和按压全交给官方 group，不再套 padding/offset 魔数去凑坐标。
 * 只给图标内部保留一处光学偏移 `offset(x=-2dp)`（[IosBackIconOffsetX]，照搬 miuix
 * GlassBackButton 的 iconOffset）：实心箭头重心偏右，左移 2dp 才视觉居中。
 * 这是图标级偏移，不碰按钮摆位，不影响官方 group 的对齐与扩散按压。
 */
@Composable
private fun IosBackButton(onClick: () -> Unit) {
    GlasmioIconButton(
        onClick = onClick,
        size = IosBackButtonSize,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_back),
            contentDescription = t("返回", "Back"),
            tint = LocalContentColor.current,
            modifier = Modifier
                .size(IosBackIconSize)
                .offset(x = IosBackIconOffsetX),
        )
    }
}

/**
 * 给没有官方宿主的区域补一层玻璃采样源。
 *
 * 一级页用的是项目自己的 `LocalGlassBackdrop`（录内容给顶栏模糊），Glasmio 的
 * `LocalGlassBackdrop` 没人提供；开关 / 滑杆 / `GlasmioCard` 一进组合就会抛
 * «Glass controls must be hosted by …»。这里用一块纯色画布兜底：不采样页面内容，
 * 也就不会出现「玻璃采样到自己」的递归。
 */
@Composable
fun IosGlassScope(content: @Composable () -> Unit) {
    val colors = LocalGlassColors.current
    val backdrop = rememberCanvasBackdrop(colors.groupedBackground)
    CompositionLocalProvider(
        LocalGlassBackdrop provides backdrop,
        LocalBlurBackdrop provides backdrop,
        content = content,
    )
}

/** iOS 分组：可选小标题 + 圆角卡 + 可选脚注。行本身再带 16dp 内缩，卡不贴屏幕边。 */
@Composable
fun IosGroup(
    title: String? = null,
    footer: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalGlassColors.current
    val pageInset = LocalIosPageHasHorizontalInset.current
    Column(
        modifier
            .fillMaxWidth()
            // 二级页整列已有 16dp；一级页没有，分组自己补，卡片才不会顶到屏幕左右边缘
            .then(if (pageInset) Modifier else Modifier.padding(horizontal = 16.dp))
            // 一级页（ScrollPage）的列表没有 verticalArrangement 间距，相邻卡会贴死；
            // 这里上下各补 5dp，两张卡之间就是 10dp，和二级页（IosPage spacedBy 10dp）一致
            .then(if (pageInset) Modifier else Modifier.padding(vertical = 5.dp))
            .padding(top = if (title == null) 0.dp else 12.dp),
    ) {
        if (title != null) {
            // 官方分组标题：body / 590 / 次级灰，自带 16dp 缩进。
            // 一级页外层补过 16dp、二级页是列表自带的 16dp，两边加完都落在
            // 「卡片左沿 + 16dp」上，与卡片内文字同一条竖线——不要再自己 offset。
            GlasmioSectionTitle(title = title)
        }
        IosGlassScope {
            GlasmioGroupedList { content() }
        }
        if (footer != null) {
            Text(
                text = footer,
                style = IosTypography.footnote,
                color = colors.secondaryContent,
                modifier = Modifier.padding(top = 7.dp),
            )
        }
    }
}

/** 通用行：标题 + 可选说明 + 右侧值 + 可选箭头。 */
@Composable
fun IosRow(
    title: String,
    subtitle: String? = null,
    detail: String? = null,
    onClick: (() -> Unit)? = null,
    showTopSeparator: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** 右侧箭头：iOS 分组列表默认不画（太挤、也不好看），需要时才显式打开 */
    showDisclosure: Boolean = false,
) {
    GlasmioListRow(
        title = title,
        subtitle = subtitle,
        detail = detail,
        leading = leading,
        onClick = onClick,
        trailing = trailing,
        showTopSeparator = showTopSeparator,
        showDisclosure = showDisclosure,
    )
}

/** 开关行：整行可点，右侧是 iOS 开关。 */
@Composable
fun IosSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    showTopSeparator: Boolean = true,
) {
    GlasmioListRow(
        title = title,
        subtitle = subtitle,
        showTopSeparator = showTopSeparator,
        onClick = { onCheckedChange(!checked) },
        trailing = {
            GlasmioSwitch(checked = checked, onCheckedChange = onCheckedChange)
        },
    )
}

/** 纯展示行：右侧一个值，点了不跳转。 */
@Composable
fun IosValueRow(
    title: String,
    value: String,
    subtitle: String? = null,
    showTopSeparator: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    GlasmioListRow(
        title = title,
        subtitle = subtitle,
        detail = value,
        leading = leading,
        showTopSeparator = showTopSeparator,
    )
}

/** 居中动作行（重置 / 删除这类），不带箭头。 */
@Composable
fun IosActionRow(
    title: String,
    onClick: () -> Unit,
    destructive: Boolean = false,
    showTopSeparator: Boolean = true,
) {
    val colors = LocalGlassColors.current
    GlasmioListRow(
        title = title,
        titleColor = if (destructive) colors.destructive else colors.accent,
        titleAlignment = androidx.compose.ui.text.style.TextAlign.Center,
        onClick = onClick,
        showTopSeparator = showTopSeparator,
        showDisclosure = false,
    )
}

/**
 * 卡片滑杆：标题行（左标题右当前值）在上，滑杆在下，整行装在一张分组卡里。
 *
 * 之前是「标题在卡外 + 滑杆裸放」，一条滑杆独占一块空白、和上下分组也不齐；
 * 现在和其他行一样落在卡片内。[IosGroup] 自带玻璃宿主，滑杆直接放即可。
 */
@Composable
fun IosSliderRow(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    valueText: String? = null,
    summary: String? = null,
    onValueChangeFinished: (() -> Unit)? = null,
    /** false = 这一行已经有外层卡（多行合卡），只画卡内内容，不再自己套 IosGroup */
    grouped: Boolean = true,
    /** 合卡时顶部画一条与 GlasmioListRow 同款的分隔线；卡内第一行传 false */
    showTopSeparator: Boolean = true,
) {
    val colors = LocalGlassColors.current
    val body: @Composable ColumnScope.() -> Unit = {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = IosTypography.body,
                    color = colors.content,
                    modifier = Modifier.weight(1f),
                )
                if (valueText != null) {
                    Text(text = valueText, style = IosTypography.body, color = colors.secondaryContent)
                }
            }
            if (summary != null) {
                Text(
                    text = summary,
                    style = IosTypography.footnote,
                    color = colors.secondaryContent,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
            GlasmioSlider(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                valueRange = valueRange,
                onValueChangeFinished = onValueChangeFinished,
            )
        }
    }
    if (grouped) {
        IosGroup { body() }
    } else {
        Column(Modifier.fillMaxWidth()) {
            if (showTopSeparator) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp)
                        .height(0.5.dp)
                        .background(colors.separator),
                )
            }
            body()
        }
    }
}

/** 提示：设置页脚注常用的一句说明，包一层省得每处写样式。 */
@Composable
fun IosFootnote(text: String, modifier: Modifier = Modifier) {
    val pageInset = LocalIosPageHasHorizontalInset.current
    Text(
        text = text,
        style = IosTypography.footnote,
        color = LocalGlassColors.current.secondaryContent,
        modifier = modifier
            .then(if (pageInset) Modifier else Modifier.padding(horizontal = 16.dp))
            .padding(horizontal = 4.dp, vertical = 4.dp),
    )
}

/**
 * 下拉行：右侧是 Pop-up Button（值 + 上下箭头），点它展开菜单，选中项带勾。
 *
 * 箭头直接用官方件里的 `chevron.up.chevron.down`：`.sfc` 字形被剥离后，
 * 由 [rememberHyperMountIconResolver] 供矢量图（App 最外层注入），
 * 否则会退回 Material 的单箭头。展开位置与动画都跟示例（Menus › Pop-up Button）一致。
 */
@Composable
fun IosMenuRow(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    subtitle: String? = null,
    showTopSeparator: Boolean = true,
) {
    val index = selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))
    GlasmioListRow(
        title = title,
        subtitle = subtitle,
        showTopSeparator = showTopSeparator,
        trailing = {
            // 官方件：值 + `chevron.up.chevron.down`，展开位置与示例
            // （Menus › Pop-up Button）一致；图标由 HyperMountIconResolver 提供
            GlasmioPopUpButton(
                selected = index,
                items = options.indices.toList(),
                onSelected = onSelectedIndexChange,
                label = { options.getOrElse(it) { "" } },
            )
        },
    )
}

