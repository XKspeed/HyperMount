package com.xkspeed.HyperMount.ui.ios

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.ui.GlasmioTopBar

/**
 * iOS 风格一级页外壳的两块常数与全局顶栏。
 *
 * 底栏本身用官方 `GlasmioNavigationBar`（折叠驱动走
 * `rememberGlasmioNavigationScrollState`，直接绑页面自己的 LazyListState）；
 * 图标格式适配见 [rememberHyperMountIconResolver]（HyperMountIcons.kt）。
 */

/** 收起后的小胶囊边长：官方示例同样传 48dp */
val IosBarCompactSize = 48.dp

/** 底栏宽度：与 Miuix 液态底栏一致，左右各 3.5% */
const val IosBarWidthFraction = 0.93f

/**
 * 一级页（底栏三页共用）全局顶栏：直接委托官方 [GlasmioTopBar] 的 `Default` 档。
 *
 * - 折叠样式（headline 标题淡入 + blur + scale）与二级页 `IosPage` 用同一个官方组件，
 *   小顶栏样式彻底对齐官方，不再自绘 Row+Text。
 * - [collapseProgress] 是「收起进度」：0 = 大标题还在页面里，顶栏只留按钮；
 *   1 = 大标题已滚没，顶栏按官方 compact 样式淡入标题。
 * - 右侧 [actions] 直接放裸 `GlasmioIconButton`：官方 `GlasmioTopBar` 内部自带常驻
 *   `GlasmioToolbarActionGroup`，切页时只增减按钮成员，官方 spring 自动做合并/分离动画。
 */
@Composable
fun IosTopBar(
    title: String,
    collapseProgress: Float,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    GlasmioTopBar(
        title = title,
        modifier = modifier,
        collapseProgressProvider = { collapseProgress },
        actions = actions,
    )
}
