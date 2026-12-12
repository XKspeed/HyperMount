package com.xkspeed.HyperMount.ui.ios

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.xkspeed.HyperMount.ThemeState
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.component.glass.GlassEffectState
import com.xkspeed.HyperMount.ui.component.glass.ScrollPage
import com.xkspeed.HyperMount.ui.util.stableNavigationBarHeight
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdge
import io.github.neoruaa.glasmio.ui.GlasmioAdaptiveSlider
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioCard
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle
import io.github.neoruaa.glasmio.ui.GlasmioSheetToolbarButton
import io.github.neoruaa.glasmio.ui.GlasmioSheetTopToolbar
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import io.github.neoruaa.glasmio.ui.LocalGlasmioSheetContentPadding
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import com.xkspeed.HyperMount.ui.util.symbolPainter

/**
 * 基础组件预览（开发者选项入口）。
 *
 * 目的只有一个：把打算接进 iOS 页面的几类 Glasmio 组件先摆出来看观感，
 * 定了再往真正的二级页里铺。现在放了四类：
 *
 * - 普通卡（[GlasmioCard]）
 * - 进度条（[GlasmioSlider] / [GlasmioAdaptiveSlider]）
 * - 分组列表（[GlasmioGroupedList] + [GlasmioListRow] + [GlasmioSwitch]）
 * - 底部面板（[GlasmioBottomSheet]）
 *
 * 壳暂时还是 Miuix 的 [ScrollPage]（返回键、状态栏、滚动都现成），
 * 等二级页统一 iOS 化时连壳一起换，这里的组件原样搬过去即可。
 */
@Composable
fun GlasmioDemoPage(onBack: () -> Unit) {
    // iOS 风格下外层已经有 GlasmioTheme，这里再包一层同参数的没有副作用；
    // miuix 风格下没有外层，靠这一层把 Glasmio 的颜色 / 字体备齐，
    // 不然卡片会按浅色默认值画在深色页面上。
    val dark = when (ThemeState.mode % 3) {
        ThemeState.MODE_LIGHT -> false
        ThemeState.MODE_DARK -> true
        else -> isSystemInDarkTheme()
    }
    GlasmioTheme(
        isDark = dark,
        colors = rememberIosGlassColors(dark),
        appearance = GlassAppearance(glassDiffusion = GlassEffectState.diffusion),
    ) {
        // 官方规定的形态：采样层只放纯色，玻璃控件全部画在 overlay 里。
        // 一旦把玻璃件放进被采样的那一层，backdrop 会采样到自己，
        // 每帧递归重绘 → 页面进不去 / 黑屏，而且不是 Java 异常，崩溃日志抓不到。
        GlasmioBackdropHost(
            sampledColor = LocalGlassColors.current.groupedBackground,
            modifier = Modifier.fillMaxSize(),
        ) { _ ->
            GlasmioDemoContent(onBack)
        }
    }
}

@Composable
private fun GlasmioDemoContent(onBack: () -> Unit) {
    val colors = LocalGlassColors.current
    var progress by remember { mutableFloatStateOf(0.45f) }
    var adaptive by remember { mutableFloatStateOf(0.5f) }
    var toggle by remember { mutableStateOf(true) }
    var choice by remember { mutableIntStateOf(0) }
    var sheet by remember { mutableStateOf(false) }
    // 面板自己的列表状态：顶栏模糊按它的滚动量渐显（与示例 Sheets 页同一套）
    val sheetListState = rememberLazyListState()
    val sheetEdgeProgress = rememberGlasmioHeaderScrollEdge(sheetListState)

    ScrollPage(
        title = t("基础组件", "Components"),
        onBack = onBack,
        bottomPadding = stableNavigationBarHeight() + 24.dp,
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // 一：普通卡
                GlasmioCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            t("普通卡片", "Card"),
                            style = IosTypography.headline,
                            color = colors.content,
                        )
                        Text(
                            t("最普通的圆角块，里面放标题和说明", "A plain rounded block with a title and a note"),
                            style = IosTypography.subheadline,
                            color = colors.secondaryContent,
                        )
                    }
                }

                // 二：进度条
                GlasmioSectionTitle(t("进度条", "Slider"))
                GlasmioCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            "${(progress * 100f).roundToInt()}%",
                            style = IosTypography.headline,
                            color = colors.content,
                        )
                        GlasmioSlider(
                            value = progress,
                            onValueChange = { progress = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // 三：自适应滑杆（选中项自己撑成一条刻度，拖动时读两端含义）
                GlasmioSectionTitle(t("自适应滑杆", "Adaptive slider"))
                GlasmioCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        GlasmioAdaptiveSlider(
                            value = adaptive,
                            onValueChange = { adaptive = it },
                            modifier = Modifier.fillMaxWidth(),
                            showLabels = true,
                            labels = listOf(
                                t("关", "Off"),
                                t("默认", "Default"),
                                t("强", "Strong"),
                            ),
                        )
                    }
                }

                // 四：分组列表 + 底部面板
                GlasmioSectionTitle(t("分组列表", "Grouped list"))
                GlasmioGroupedList {
                    GlasmioListRow(
                        title = t("开关", "Switch"),
                        showTopSeparator = false,
                        trailing = {
                            GlasmioSwitch(toggle, { toggle = it })
                        },
                    )
                    val options = listOf(
                        t("第一个", "First"),
                        t("第二个", "Second"),
                        t("第三个", "Third"),
                    )
                    GlasmioListRow(
                        title = t("切换选项", "Cycle option"),
                        detail = options[choice],
                        onClick = { choice = (choice + 1) % options.size },
                    )
                    GlasmioListRow(
                        title = t("打开底部面板", "Open bottom sheet"),
                        onClick = { sheet = true },
                    )
                }

                // 五：下拉菜单（点一行从行上方弹出，选中项带勾）
                GlasmioSectionTitle(t("下拉菜单", "Dropdown"))
                val dropdownOptions = listOf(
                    t("选项一", "Option 1"),
                    t("选项二", "Option 2"),
                    t("选项三", "Option 3"),
                )
                var picked by remember { mutableIntStateOf(0) }
                var menuOpen by remember { mutableStateOf(false) }
                // 与 IosMenuRow 同款：菜单只从右侧当前值那一截展开，整行不参与拉起
                var valueBounds by remember { mutableStateOf<Rect?>(null) }
                var valueCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                val demoColors = LocalGlassColors.current
                GlasmioMenu(
                    expanded = menuOpen,
                    onExpandedChange = { menuOpen = it },
                    itemCount = dropdownOptions.size,
                    externalAnchorBounds = valueBounds,
                    anchor = { open ->
                        GlasmioGroupedList {
                            GlasmioListRow(
                                title = t("下拉菜单", "Dropdown"),
                                showTopSeparator = false,
                                onClick = {
                                    valueBounds = valueCoords?.boundsInWindow()
                                    open()
                                },
                                trailing = {
                                    Text(
                                        dropdownOptions[picked],
                                        style = IosTypography.body,
                                        color = demoColors.secondaryContent,
                                        maxLines = 1,
                                        modifier = Modifier.onGloballyPositioned {
                                            valueCoords = it
                                            if (!menuOpen) valueBounds = it.boundsInWindow()
                                        },
                                    )
                                },
                            )
                        }
                    },
                ) { backdrop, close ->
                    dropdownOptions.forEachIndexed { index, label ->
                        GlasmioMenuItem(
                            title = label,
                            onClick = {
                                picked = index
                                close()
                            },
                            checked = index == picked,
                            backdrop = backdrop,
                        )
                    }
                }
            }
        }
    }

    // 面板常驻、用 visible 控制：进出场动画才不会被 if 拆掉
    // 形态照官方示例（Sheets › Sheet）：两段式、顶栏工具栏 + 内容滚过去时渐显模糊
    GlasmioBottomSheet(
        visible = sheet,
        // 两段式：先半屏，上滑再撑满（官方默认 skipPartiallyExpanded = true 只有一段）
        skipPartiallyExpanded = false,
        onDismissRequest = { sheet = false },
        topBarBlurProgress = sheetEdgeProgress,
        topBar = {
            GlasmioSheetTopToolbar(
                title = t("底部面板", "Bottom sheet"),
                actions = {
                    GlasmioSheetToolbarButton(onClick = { sheet = false }) {
                        Icon(
                            painter = symbolPainter(MiuixIcons.Symbol.Close1),
                            contentDescription = t("关闭", "Close"),
                            tint = LocalGlassColors.current.content,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
            )
        },
    ) {
        val sheetPadding = LocalGlasmioSheetContentPadding.current
        // 制品里没有示例的 GlasmioSheetCardList，直接用 LazyColumn：
        // 卡片之间的间距与示例一致（每组之间 24dp）
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = sheetListState,
            verticalArrangement = Arrangement.spacedBy(24.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = sheetPadding.calculateTopPadding() + 8.dp,
                end = 16.dp,
                bottom = sheetPadding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            item {
                GlasmioGroupedList {
                    GlasmioListRow(
                        title = t("面板里的普通行", "A plain row"),
                        showTopSeparator = false,
                        onClick = { sheet = false },
                    )
                    GlasmioListRow(
                        title = t("开关", "Switch"),
                        trailing = { GlasmioSwitch(toggle, { toggle = it }) },
                    )
                }
            }
            // 内容要够长：滚到顶栏底下才看得见那层模糊
            item {
                GlasmioGroupedList {
                    repeat(20) { index ->
                        GlasmioListRow(
                            title = t("列表项 ${index + 1}", "Item ${index + 1}"),
                            showTopSeparator = index > 0,
                        )
                    }
                }
            }
        }
    }
}
