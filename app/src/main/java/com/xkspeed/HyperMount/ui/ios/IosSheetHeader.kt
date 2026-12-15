package com.xkspeed.HyperMount.ui.ios

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.util.symbolPainter
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioSearchBar
import io.github.neoruaa.glasmio.ui.GlasmioSheetToolbarButton
import io.github.neoruaa.glasmio.ui.GlasmioSheetTopToolbar
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Search

/**
 * iOS 底部面板的标题行：官方 [GlasmioSheetTopToolbar]（标题 + 右侧圆钮），
 * 需要搜索时在下面再挂一条常驻搜索框。
 *
 * 位置、圆钮尺寸与按压表现都走官方示例那套（`Sheets` 页的 `Sheet`），
 * 不再自己算 20dp 内边距与 40dp 行高。
 *
 * @param onLeading 右侧第一颗圆钮（记录快照 / 关闭等），null 不画
 * @param onClose 右上角的叉，null 不画
 */
@Composable
fun IosSheetHeader(
    title: String,
    leadingIcon: Painter? = null,
    leadingDescription: String = "",
    onLeading: (() -> Unit)? = null,
    onLeadingLongPress: (() -> Unit)? = null,
    /** 左侧搜索按钮；null 不画。点开由调用方弹全屏浮动搜索 */
    onSearch: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    /** 图标长宽倍率：快照页用 1.5 把顶部图标放大 */
    iconScale: Float = 1f,
    searchable: Boolean = false,
    searching: Boolean = false,
    query: String = "",
    onQueryChange: (String) -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onCloseSearch: () -> Unit = {},
    searchHint: String = t("搜索", "Search"),
) {
    val colors = LocalGlassColors.current
    Column(Modifier.fillMaxWidth()) {
        GlasmioSheetTopToolbar(
            title = title,
            // 主操作（记录快照 / 加号）与搜索在左上角，叉在右上角，和示例 Sheet 的两端布局一致
            navigation = {
                Row {
                    if (onLeading != null && leadingIcon != null) {
                        GlasmioSheetToolbarButton(
                            onClick = onLeading,
                            onLongClick = onLeadingLongPress,
                            // 按住按钮拖动时不要让面板跟着走（官方 sheet 的拖动从标题行起算）
                            modifier = Modifier.holdNoScroll(),
                        ) {
                            Icon(
                                painter = leadingIcon,
                                contentDescription = leadingDescription,
                                tint = colors.content,
                                modifier = Modifier.size(20.dp * iconScale),
                            )
                        }
                    }
                    if (onSearch != null) {
                        GlasmioSheetToolbarButton(
                            onClick = onSearch,
                            modifier = Modifier.holdNoScroll(),
                        ) {
                            Icon(
                                painter = symbolPainter(MiuixIcons.Symbol.Search),
                                contentDescription = t("搜索", "Search"),
                                tint = colors.content,
                                modifier = Modifier.size(20.dp * iconScale),
                            )
                        }
                    }
                }
            },
            actions = {
                if (onClose != null) {
                    GlasmioSheetToolbarButton(
                        onClick = onClose,
                        modifier = Modifier.holdNoScroll(),
                    ) {
                        Icon(
                            painter = symbolPainter(MiuixIcons.Symbol.Close1),
                            contentDescription = t("关闭", "Close"),
                            tint = colors.content,
                            modifier = Modifier.size(18.dp * iconScale),
                        )
                    }
                }
            },
        )
        if (searchable) {
            GlasmioSearchBar(
                query = TextFieldValue(query, TextRange(query.length)),
                onQueryChange = { onQueryChange(it.text) },
                active = searching,
                onActiveChange = { if (it) onOpenSearch() else onCloseSearch() },
                onClose = onCloseSearch,
                placeholder = searchHint,
                closeContentDescription = t("关闭搜索", "Close search"),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
                onSearch = {},
            )
        }
    }
}

/**
 * 标题行按钮按住拖动时不把位移交给面板。
 *
 * 官方 sheet 在带 topBar 时「直接拖动从标题行开始」，按钮只处理点击、
 * 不消费 move，按住图标上下拖会把面板带着走。这里只吃拖动（点击照常），
 * 手感等同 iOS 面板标题行的按钮。
 */
private fun Modifier.holdNoScroll(): Modifier = pointerInput(Unit) {
    detectDragGestures { change, _ -> change.consume() }
}
