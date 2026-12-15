package com.xkspeed.HyperMount.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xkspeed.HyperMount.ThemeState
import com.xkspeed.HyperMount.core.CacheConfig
import com.xkspeed.HyperMount.core.Logcat
import com.xkspeed.HyperMount.core.Module
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.component.glass.ScrollPage
import com.xkspeed.HyperMount.ui.ios.AppDialog
import com.xkspeed.HyperMount.ui.ios.AppDialogButton
import com.xkspeed.HyperMount.ui.ios.AppDialogRole
import com.xkspeed.HyperMount.ui.ios.IosGroup
import com.xkspeed.HyperMount.ui.ios.IosMenuRow
import com.xkspeed.HyperMount.ui.ios.IosPage
import com.xkspeed.HyperMount.ui.ios.IosRow
import com.xkspeed.HyperMount.ui.components.LiquidSelectHost
import com.xkspeed.HyperMount.ui.components.LiquidSelectPreference
import com.xkspeed.HyperMount.ui.components.rememberLiquidSelectState
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.render.Backdrop as GlasmioBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.xkspeed.HyperMount.ui.util.pageBackgroundColor
import com.xkspeed.HyperMount.ui.util.stableNavigationBarHeight
import com.xkspeed.HyperMount.ui.util.g2Shape

private const val MB = 1024L * 1024L

/** 缓存上限三档：256 MB / 1 GB / 2 GB（与 CacheConfig 的字节值对应） */
private val LIMIT_BYTES = listOf(256L * MB, 1024L * MB, 2048L * MB)
private val LIMIT_LABELS = listOf("256 MB", "1 GB", "2 GB")

/** 从已存字节数反查档位索引：取不超过它的最大档，0（无限制）归到最大档 */
private fun limitIndexOf(bytes: Long): Int {
    if (bytes <= 0L) return LIMIT_BYTES.lastIndex
    for (i in LIMIT_BYTES.indices) {
        if (bytes <= LIMIT_BYTES[i]) return i
    }
    return LIMIT_BYTES.lastIndex
}

/**
 * 缓存页：占用进度 + 上限下拉栏 + 缓存文件勾选 + 底部删除条。
 *
 * 上限从原来的自绘无级滑条改成三档下拉栏（256 MB / 1 GB / 2 GB），
 * miuix 走 [LiquidSelectPreference]（玻璃下拉），iOS 走 [IosMenuRow]。
 * 两套 UI 共用状态与删除逻辑。
 */
@Composable
fun CachePage(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val isIos = ThemeState.uiStyle == ThemeState.UI_STYLE_IOS

    var files by remember { mutableStateOf(emptyList<java.io.File>()) }
    var total by remember { mutableStateOf(0L) }
    var marked by remember { mutableStateOf(emptySet<String>()) }
    var limitIndex by remember { mutableIntStateOf(limitIndexOf(CacheConfig.limit)) }
    var askDelete by remember { mutableStateOf(false) }

    fun reload() {
        val list = Logcat.stageFiles()
        files = list
        total = list.sumOf { it.length() }
        marked = marked.filter { p -> list.any { it.absolutePath == p } }.toSet()
    }

    /** 选档：写配置 + 按新上限收一次 */
    fun pickLimit(index: Int) {
        limitIndex = index
        CacheConfig.set(context, LIMIT_BYTES[index])
        Logcat.pruneStage()
        reload()
    }

    LaunchedEffect(Unit) { reload() }

    val picked = files.filter { it.absolutePath in marked }
    val pickedSize = picked.sumOf { it.length() }
    val limitBytes = LIMIT_BYTES[limitIndex]
    val ratio = (total.toFloat() / limitBytes).coerceIn(0f, 1f)

    // 删除确认：两套 UI 都走统一 AppDialog
    AppDialog(
        visible = askDelete,
        title = t("删除缓存", "Delete cache"),
        message = t("释放 ${Module.fmtSize(pickedSize)}", "Frees ${Module.fmtSize(pickedSize)}"),
        onDismissRequest = { askDelete = false },
        buttons = listOf(
            AppDialogButton(t("取消", "Cancel"), AppDialogRole.Cancel) { askDelete = false },
            AppDialogButton(t("删除", "Delete"), AppDialogRole.Destructive) {
                Logcat.deleteStage(picked)
                marked = emptySet()
                askDelete = false
                reload()
            },
        ),
    ) {
        Text(
            t("将删除 ${picked.size} 个 apk 缓存 下次测试会重新复制一份", "${picked.size} cached apks will be deleted — they're copied again on the next test"),
            color = MiuixTheme.colorScheme.onSurface,
            style = MiuixTheme.textStyles.subtitle,
        )
    }

    if (isIos) {
        IosPage(
            title = t("缓存", "Cache"),
            onBack = onBack,
            overlay = { bd ->
                IosDeleteBar(visible = picked.isNotEmpty(), backdrop = bd) { askDelete = true }
            },
        ) {
            // 占用 + 上限下拉（下拉栏自身已显示当前档位，不再单列「上限」行）
            item {
                IosGroup(title = t("占用", "Usage")) {
                    IosRow(
                        title = t("已用", "Used"),
                        detail = Module.fmtSize(total),
                        showTopSeparator = false,
                    )
                    IosMenuRow(
                        title = t("缓存上限", "Cache limit"),
                        options = LIMIT_LABELS,
                        selectedIndex = limitIndex,
                        onSelectedIndexChange = { pickLimit(it) },
                    )
                }
            }
            // 缓存文件：点行切换勾选，勾选的用 detail 打勾
            if (files.isNotEmpty()) {
                item {
                    IosGroup(title = t("缓存文件", "Cached files")) {
                        files.forEachIndexed { idx, f ->
                            val checked = f.absolutePath in marked
                            IosRow(
                                title = f.name,
                                subtitle = Module.fmtSize(f.length()),
                                detail = if (checked) "✓" else null,
                                showTopSeparator = idx != 0,
                                onClick = {
                                    marked = if (checked) marked - f.absolutePath else marked + f.absolutePath
                                },
                            )
                        }
                    }
                }
                // 给悬浮删除条让位：滚到底时最后一项停在它上方
                if (picked.isNotEmpty()) {
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
        return
    }

    // ---- miuix ----
    val select = rememberLiquidSelectState()
    ScrollPage(
        title = t("缓存", "Cache"),
        onBack = onBack,
        bottomPadding = stableNavigationBarHeight() + 138.dp,
        overlay = { bd ->
            Box(Modifier.fillMaxSize()) {
                LiquidSelectHost(select, bd, bottomInset = stableNavigationBarHeight())
                MiuixDeleteBar(
                    visible = picked.isNotEmpty(),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) { askDelete = true }
            }
        },
    ) {
        // 占用进度 + 已用/上限
        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 18.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(g2Shape(3.dp))
                        .background(MiuixTheme.colorScheme.secondaryVariant)
                ) {
                    if (ratio > 0f) {
                        Box(
                            Modifier
                                .fillMaxWidth(ratio)
                                .fillMaxHeight()
                                .background(MiuixTheme.colorScheme.primary)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        t("已用 ", "Used ") + Module.fmtSize(total),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.subtitle,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        t("上限 ", "Limit ") + LIMIT_LABELS[limitIndex],
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.subtitle,
                    )
                }
            }
        }

        // 上限下拉栏：一张卡 + 左边标题右边下拉
        item {
            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                LiquidSelectPreference(
                    title = t("缓存上限", "Cache limit"),
                    items = LIMIT_LABELS,
                    selectedIndex = limitIndex,
                    onSelectedIndexChange = { pickLimit(it) },
                    state = select,
                )
            }
        }

        // 缓存文件
        if (files.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    Column {
                        files.forEach { f ->
                            val checked = f.absolutePath in marked
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        marked = if (checked) {
                                            marked - f.absolutePath
                                        } else {
                                            marked + f.absolutePath
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        f.name,
                                        style = MiuixTheme.textStyles.main,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        Module.fmtSize(f.length()),
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        style = MiuixTheme.textStyles.subtitle,
                                    )
                                }
                                Checkbox(
                                    state = if (checked) ToggleableState.On else ToggleableState.Off,
                                    onClick = {
                                        marked = if (checked) {
                                            marked - f.absolutePath
                                        } else {
                                            marked + f.absolutePath
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** iOS 底部删除条：用 IosPage 的 overlay 槽位悬浮钉底，Glasmio 玻璃胶囊，字走 destructive 红 */
@Composable
private fun BoxScope.IosDeleteBar(visible: Boolean, backdrop: GlasmioBackdrop?, onClick: () -> Unit) {
    val colors = LocalGlassColors.current
    val glass = backdrop ?: rememberCanvasBackdrop(colors.groupedBackground)
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = stableNavigationBarHeight() + 16.dp),
        enter = slideInVertically(animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f)) { it } +
            fadeIn(tween(140)),
        exit = slideOutVertically(animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f)) { it } +
            fadeOut(tween(120)),
    ) {
        GlasmioDeleteButton(backdrop = glass, onClick = onClick)
    }
}

/** iOS 删除胶囊：与底栏同一块玻璃料，文字走 destructive */
@Composable
private fun GlasmioDeleteButton(
    backdrop: GlasmioBackdrop,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    GlasmioButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        backdrop = backdrop,
        size = GlasmioButtonSize.Large,
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                t("删除", "Delete"),
                color = colors.destructive,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/** miuix 底部删除条：钉底、渐隐遮罩、没有勾选就不出现 */
@Composable
private fun MiuixDeleteBar(visible: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideInVertically(animationSpec = spring(dampingRatio = 0.86f, stiffness = 1755f)) { it } +
            fadeIn(tween(120)),
        exit = slideOutVertically(animationSpec = spring(dampingRatio = 0.86f, stiffness = 1755f)) { it } +
            fadeOut(tween(120)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, pageBackgroundColor())))
                .padding(top = 20.dp)
                .padding(horizontal = 24.dp)
                .padding(bottom = 38.dp),
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onClick() }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        t("删除", "Delete"),
                        color = MiuixTheme.colorScheme.error,
                        style = MiuixTheme.textStyles.main,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}
