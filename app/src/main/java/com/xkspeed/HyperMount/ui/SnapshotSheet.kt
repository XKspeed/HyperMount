package com.xkspeed.HyperMount.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xkspeed.HyperMount.ThemeState
import com.xkspeed.HyperMount.core.Snapshot
import com.xkspeed.HyperMount.core.Snapshots
import com.xkspeed.HyperMount.i18n.t
import com.kyant.backdrop.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop as IosBlurBackdrop
import io.github.neoruaa.glasmio.scaffold.GlasmioFloatingSearch
import com.xkspeed.HyperMount.ui.component.GlassSheet
import com.xkspeed.HyperMount.ui.ios.AppDialog
import com.xkspeed.HyperMount.ui.ios.IosSheetHeader
import com.xkspeed.HyperMount.ui.ios.AppDialogButton
import com.xkspeed.HyperMount.ui.ios.AppDialogRole
import com.xkspeed.HyperMount.ui.component.GlassSheetHeader
import com.xkspeed.HyperMount.ui.component.LocalSheetScrollOffset
import com.xkspeed.HyperMount.ui.component.rememberSheetBackdrop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.cos
import kotlin.math.sin
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import com.xkspeed.HyperMount.ui.util.g2Shape
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Edit
import com.xkspeed.HyperMount.ui.util.symbolPainter
import androidx.compose.ui.graphics.painter.Painter

/** √2：「＋」转成「×」后外接正方形缩到 1/√2，放大这么多才等大 */
private const val ROOT_TWO = 1.41421356f

/**
 * 导出包用的应用级 scope。
 *
 * 导出 job 不能挂在页面的 rememberCoroutineScope 上：点了「后台运行」后用户常会切 tab，
 * HorizontalPager 把离屏页面销毁，页面 scope 一取消，后台打包就被中断、完成提示再也弹不出来。
 * 这里用一个不随页面走的 scope，让后台导出真正跑到底；提示走全局 UiFeedback.host，
 * 面板开/关分别由面板内、页面层那两份宿主接力，所以两种状态都看得见。
 */
private val ExportScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

/** 底部面板里的几种视图：列表 → 单条详情 → 重命名 / 删除确认 / 批量重命名 */
private enum class SnapshotSheetView { List, Detail, Rename, Delete, BatchRename }

/**
 * 快照面板
 *
 * 不单开页面：界面页 / 组件页点「快照」直接从底部升起，记一份、挑一份设成救砖。
 * 列表走 [GlassSheet]（官方玻璃面板，常驻不关）；点进单条后
 * 在它上面再盖一个 [WindowDialog]（maxWidth 560dp）做详情 / 重命名 / 删除 —— 底下的
 * 列表还在，关掉对话框就回到原来的档位，不会连面板一起消失。
 *
 * 长按左上角「＋」进多选：[selected] 记录勾选顺序；底栏重命名 / 导出 / 删除都按这个顺序处理。
 *
 * @param kind [Snapshots.KIND_SYSTEMUI] 或 [Snapshots.KIND_PLUGIN]，决定记录哪一份、列哪些
 */
@Composable
fun SnapshotSheet(show: Boolean, kind: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isPlugin = kind == Snapshots.KIND_PLUGIN

    // 标题行那颗玻璃钮与整条模糊的采样源（与主页顶栏同一套）
    val backdrop = rememberSheetBackdrop()

    var view by remember { mutableStateOf(SnapshotSheetView.List) }
    var detail by remember { mutableStateOf<Snapshot?>(null) }
    var renameText by remember { mutableStateOf("") }
    var capturing by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    // 批量导出进度弹窗：exporting 控制显示；cancelRequested 供 pack7z 真中断；
    // exportJob 供「取消」主动取消协程；background 决定完成后直弹分享还是走底部提示
    var exporting by remember { mutableStateOf(false) }
    val cancelRequested = remember { AtomicBoolean(false) }
    var exportJob by remember { mutableStateOf<Job?>(null) }
    var background by remember { mutableStateOf(false) }

    // 多选：selected 是 id 列表，勾选先后即列表顺序（批量重命名的 -N 依此）
    var multiSelect by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<List<String>>(emptyList()) }

    // 每次拉开都回到列表并重读一次：另一个入口刚记的那份这边也要看到
    LaunchedEffect(show) {
        if (show) {
            view = SnapshotSheetView.List
            detail = null
            capturing = false
            working = false
            searching = false
            query = ""
            multiSelect = false
            selected = emptyList()
            Snapshots.load(context)
        }
    }

    // 进详情/重命名/删除就退出搜索：那几个视图里筛选没有意义
    LaunchedEffect(view) {
        if (view != SnapshotSheetView.List) {
            searching = false
            query = ""
        }
    }

    val list = Snapshots.of(kind)
    val shown = if (query.isBlank()) {
        list
    } else {
        list.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }
    // 按勾选顺序取出选中的快照（列表里被删掉的自动跳过）
    val selectedOrdered = selected.mapNotNull { id -> list.firstOrNull { it.id == id } }

    val title = when (view) {
        SnapshotSheetView.List ->
            if (multiSelect) {
                t("已选 ${selected.size} 项", "${selected.size} selected")
            } else if (isPlugin) {
                t("组件快照", "Component snapshots")
            } else {
                t("界面快照", "Interface snapshots")
            }
        SnapshotSheetView.Detail -> detail?.name.orEmpty()
        SnapshotSheetView.Rename -> t("重命名", "Rename")
        SnapshotSheetView.BatchRename -> t("批量重命名", "Batch rename")
        SnapshotSheetView.Delete -> t("删除快照", "Delete snapshot")
    }

    fun enterMultiSelect() {
        if (list.isEmpty()) return
        multiSelect = true
        selected = emptyList()
        searching = false
        query = ""
    }

    fun exitMultiSelect() {
        multiSelect = false
        selected = emptyList()
    }

    fun toggleSelect(snap: Snapshot) {
        selected = if (snap.id in selected) selected - snap.id else selected + snap.id
    }

    val capture = {
        if (!capturing && !working) {
            capturing = true
            scope.launch {
                val err = Snapshots.capture(context, kind)
                capturing = false
                if (err != null) {
                    UiFeedback.toast(err)
                } else {
                    // 刚记的那条就在列表最前面：撤销直接删它，不用再弹一次确认
                    val fresh = Snapshots.of(kind).firstOrNull()
                    val undo = UiFeedback.show(
                        t("已记录当前版本", "Snapshot saved"),
                        t("撤销", "Undo"),
                    )
                    if (undo && fresh != null) {
                        Snapshots.remove(context, fresh)
                        UiFeedback.toast(t("已删除刚记录的快照", "Snapshot removed"))
                    }
                }
            }
        }
    }

    // 多选底栏：重命名 / 导出 / 删除，按勾选顺序
    val multiBar: @Composable () -> Unit = {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(g2Shape(18.dp))
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MultiBarButton(
                text = t("重命名", "Rename"),
                icon = symbolPainter(MiuixIcons.Symbol.Edit),
                tint = MiuixTheme.colorScheme.onSurface,
            ) {
                if (selectedOrdered.isEmpty()) {
                    scope.launch { UiFeedback.toast(t("还没勾选快照", "No snapshot selected")) }
                } else {
                    renameText = ""
                    view = SnapshotSheetView.BatchRename
                }
            }
            MultiBarButton(
                text = t("导出", "Export"),
                icon = symbolPainter(MiuixIcons.Symbol.Download),
                tint = MiuixTheme.colorScheme.onSurface,
                // 需求：把 download 的箭头反向（朝上＝导出）
                flipIcon = true,
            ) {
                if (selectedOrdered.isEmpty()) {
                    scope.launch { UiFeedback.toast(t("还没勾选快照", "No snapshot selected")) }
                } else {
                    cancelRequested.set(false)
                    background = false
                    exporting = true
                    val chosen = selectedOrdered
                    exportJob = ExportScope.launch {
                        val result = Snapshots.pack7z(context, chosen, isCancelled = { cancelRequested.get() })
                        exporting = false
                        exportJob = null
                        when {
                            result.cancelled -> Unit // 用户取消：不弹任何提示
                            result.error != null -> UiFeedback.toast(result.error)
                            result.archive != null -> {
                                val archive = result.archive
                                val skippedMsg = if (result.skipped > 0) {
                                    t("已跳过 ${result.skipped} 份失效快照", "Skipped ${result.skipped} missing snapshots")
                                } else null
                                if (background) {
                                    // 后台模式：不直弹分享，用底部带 action 的提示，点提示再打开
                                    val base = t("打包完成 点击打开分享", "Packed — tap to share")
                                    val opened = UiFeedback.show(
                                        if (skippedMsg != null) "$base · $skippedMsg" else base,
                                        t("分享", "Share"),
                                    )
                                    if (opened) {
                                        val err = Snapshots.shareArchive(context, archive)
                                        if (err != null) UiFeedback.toast(err)
                                    }
                                } else {
                                    val err = Snapshots.shareArchive(context, archive)
                                    if (err != null) UiFeedback.toast(err)
                                    else if (skippedMsg != null) UiFeedback.toast(skippedMsg)
                                }
                            }
                        }
                    }
                }
            }
            MultiBarButton(
                text = t("删除", "Delete"),
                icon = symbolPainter(MiuixIcons.Symbol.Delete),
                tint = MiuixTheme.colorScheme.error,
            ) {
                if (selectedOrdered.isEmpty()) {
                    scope.launch { UiFeedback.toast(t("还没勾选快照", "No snapshot selected")) }
                } else {
                    val count = selectedOrdered.size
                    scope.launch {
                        val err = Snapshots.removeMany(context, selectedOrdered)
                        exitMultiSelect()
                        UiFeedback.toast(
                            err ?: t("已删除 $count 份快照", "Deleted $count snapshots"),
                        )
                    }
                }
            }
        }
    }

    // 底下的列表面板：常驻不关，弹对话框时它还在
    GlassSheet(
        show = show,
        onDismissRequest = onDismiss,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 18.dp),
        scrollResetKey = view,
        bottomBar = multiBar.takeIf { multiSelect && view == SnapshotSheetView.List },
        iosHeader = {
            // iOS：标题 + 左上「＋」（记录快照）+ 搜索 + 右上角关闭。
            // 图标放大到 1.5 倍；搜索走官方全屏浮动搜索，不再内嵌胶囊。
            // 进多选改成在列表里长按任意一条。
            IosSheetHeader(
                title = title,
                leadingIcon = symbolPainter(MiuixIcons.Symbol.Add),
                leadingDescription = if (capturing) {
                    t("正在复制…", "Copying…")
                } else {
                    t("记录当前快照", "Snapshot")
                },
                onLeading = if (multiSelect) null else capture,
                onSearch = if (view == SnapshotSheetView.List && !multiSelect) {
                    { searching = true }
                } else {
                    null
                },
                iconScale = 1.5f,
                // 多选态没有「取消多选」入口了：关面板时一并退出，避免下次打开还停在多选
                onClose = {
                    exitMultiSelect()
                    onDismiss()
                },
            )
        },
        // miuix：左右按钮走官方 GlassBottomSheet 的 startAction/endAction 插槽，
        // 槽里放我们自己的液态玻璃圆钮（对标 iOS 的 IosSheetHeader）。只留加号 + 关闭，
        // 搜索/多选入口收掉，进多选靠列表长按那一条。
        leadingAction = {
            com.xkspeed.HyperMount.ui.component.glass.LiquidTopBarButton(
                onClick = if (multiSelect) {
                    { exitMultiSelect() }
                } else {
                    capture
                },
                backdrop = backdrop,
                icon = symbolPainter(MiuixIcons.Symbol.Add),
                contentDescription = if (multiSelect) {
                    t("取消多选", "Exit selection")
                } else {
                    t("记录当前快照", "Snapshot")
                },
                iconRotation = if (multiSelect) -45f else 0f,
                iconScale = if (multiSelect) ROOT_TWO else 1f,
                samplingTick = LocalSheetScrollOffset.current,
            )
        },
        trailingAction = {
            com.xkspeed.HyperMount.ui.component.glass.LiquidTopBarButton(
                onClick = {
                    exitMultiSelect()
                    onDismiss()
                },
                backdrop = backdrop,
                icon = symbolPainter(MiuixIcons.Symbol.Close1),
                contentDescription = t("关闭", "Close"),
                samplingTick = LocalSheetScrollOffset.current,
            )
        },
        // iOS 长列表：走官方 LazyColumn，滚动只组合可见项、绘制阶段读进度，整表不再每帧重组。
        // 不套 layerBackdrop——列表内容不录进采样层，标题栏玻璃读 App 根采样源。
        lazyContent = {
            if (list.isEmpty()) {
                item {
                    Text(
                        t("还没有快照", "No snapshots yet"),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 26.dp),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.subtitle,
                        textAlign = TextAlign.Center,
                    )
                }
            } else if (shown.isEmpty()) {
                item {
                    Text(
                        t("没有匹配的快照", "No matching snapshots"),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 26.dp),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.subtitle,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                shown.forEach { snap ->
                    item {
                        SnapshotRow(
                            snap = snap,
                            multiSelect = multiSelect,
                            checked = snap.id in selected,
                            order = selected.indexOf(snap.id).let { if (it >= 0) it + 1 else 0 },
                            onClick = {
                                if (multiSelect) {
                                    toggleSelect(snap)
                                } else {
                                    detail = snap
                                    view = SnapshotSheetView.Detail
                                }
                            },
                            onLongClick = {
                                if (!multiSelect) {
                                    enterMultiSelect()
                                    toggleSelect(snap)
                                }
                            },
                        )
                    }
                }
            }
        },
    ) {
        Column(Modifier.fillMaxWidth().layerBackdrop(backdrop)) {
            if (list.isEmpty()) {
                Text(
                    t("还没有快照", "No snapshots yet"),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 26.dp),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.subtitle,
                    textAlign = TextAlign.Center,
                )
            } else if (shown.isEmpty()) {
                Text(
                    t("没有匹配的快照", "No matching snapshots"),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 26.dp),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.subtitle,
                    textAlign = TextAlign.Center,
                )
            } else {
                shown.forEach { snap ->
                    SnapshotRow(
                        snap = snap,
                        multiSelect = multiSelect,
                        checked = snap.id in selected,
                        order = selected.indexOf(snap.id).let { if (it >= 0) it + 1 else 0 },
                        onClick = {
                            if (multiSelect) {
                                toggleSelect(snap)
                            } else {
                                detail = snap
                                view = SnapshotSheetView.Detail
                            }
                        },
                        onLongClick = {
                            if (!multiSelect) {
                                enterMultiSelect()
                                // 长按进来的那条顺手选中，符合 iOS 的编辑模式习惯
                                toggleSelect(snap)
                            }
                        },
                    )
                }
            }
        }
    }

    // 单条详情 / 重命名 / 删除 / 批量重命名：iOS 下居中弹窗，miuix 下仍是宽对话框
    val dialogVisible = show && view != SnapshotSheetView.List
    AppDialog(
        visible = dialogVisible,
        title = title,
        onDismissRequest = {
            view = SnapshotSheetView.List
            detail = null
        },
        // 提示条宿主放进 overlay：它在滚动列外面。
        // miuix SnackbarHost 内部是 LazyColumn，塞进 iOS 对话框的
        // Column(verticalScroll) 会拿到无限高直接崩
        overlay = {
            SheetFeedback(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 12.dp),
            )
        },
    ) {
        // 对话框是独立 window，提示条得在它自己的窗口里接力
        DisposableEffect(dialogVisible) {
            if (dialogVisible) UiFeedback.onSheetShown()
            onDispose { if (dialogVisible) UiFeedback.onSheetHidden() }
        }
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().layerBackdrop(backdrop)) {
                AnimatedContent(
                    targetState = view,
                    transitionSpec = {
                        (fadeIn(tween(170)) togetherWith fadeOut(tween(110)))
                            .using(SizeTransform(clip = false))
                    },
                    label = "snapshotDialogView",
                ) { current ->
                    Column(Modifier.fillMaxWidth()) {
                        when (current) {
                            SnapshotSheetView.Detail -> {
                                val snap = detail
                                if (snap != null) {
                                    Text(
                                        "${snap.kindLabel} · ${snap.version} · ${snap.sizeLabel} · ${snap.timeLabel}",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 2.dp, bottom = 6.dp),
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        style = MiuixTheme.textStyles.subtitle,
                                        textAlign = TextAlign.Center,
                                    )
                                    SheetGroup {
                                        SheetAction(t("重命名", "Rename"), divider = false) {
                                            renameText = snap.name
                                            view = SnapshotSheetView.Rename
                                        }
                                        if (snap.exists) {
                                            SheetAction(t("设为救砖", "Use as rescue")) {
                                                if (working) return@SheetAction
                                                working = true
                                                scope.launch {
                                                    val err = Snapshots.setAsRescue(context, snap)
                                                    working = false
                                                    UiFeedback.toast(
                                                        err ?: if (snap.kind == Snapshots.KIND_PLUGIN) {
                                                            t("已设为救砖组件", "Set as rescue component")
                                                        } else {
                                                            t("已复制到模块 作为救砖界面", "Copied into the module as the rescue build")
                                                        },
                                                    )
                                                }
                                            }
                                            SheetAction(t("导出", "Export")) {
                                                scope.launch {
                                                    val err = Snapshots.share(context, snap)
                                                    if (err != null) UiFeedback.toast(err)
                                                }
                                            }
                                        }
                                        SheetAction(
                                            text = t("删除", "Delete"),
                                            color = MiuixTheme.colorScheme.error,
                                        ) {
                                            view = SnapshotSheetView.Delete
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    SheetGroup {
                                        SheetAction(
                                            text = t("返回", "Back"),
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            divider = false,
                                        ) {
                                            view = SnapshotSheetView.List
                                            detail = null
                                        }
                                    }
                                }
                            }

                            SnapshotSheetView.Rename -> {
                                val snap = detail
                                if (snap != null) {
                                    TextField(
                                        value = renameText,
                                        onValueChange = { renameText = it },
                                        label = t("名称", "Name"),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Spacer(Modifier.height(18.dp))
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        TextButton(
                                            text = t("取消", "Cancel"),
                                            onClick = { view = SnapshotSheetView.Detail },
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(Modifier.width(20.dp))
                                        TextButton(
                                            text = t("保存", "Save"),
                                            onClick = {
                                                val name = renameText
                                                view = SnapshotSheetView.Detail
                                                scope.launch {
                                                    val err = Snapshots.rename(context, snap, name)
                                                    if (err != null) {
                                                        UiFeedback.toast(err)
                                                    } else {
                                                        detail = Snapshots.of(kind).firstOrNull { it.id == snap.id } ?: snap
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.textButtonColorsPrimary(),
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    SheetGroup {
                                        SheetAction(
                                            text = t("返回", "Back"),
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            divider = false,
                                        ) { view = SnapshotSheetView.Detail }
                                    }
                                }
                            }

                            SnapshotSheetView.BatchRename -> {
                                Text(
                                    t("按勾选顺序加序号：名称-1、名称-2 …", "Numbered by selection order: name-1, name-2 …"),
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    style = MiuixTheme.textStyles.subtitle,
                                    textAlign = TextAlign.Center,
                                )
                                TextField(
                                    value = renameText,
                                    onValueChange = { renameText = it },
                                    label = t("名称", "Name"),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(18.dp))
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    TextButton(
                                        text = t("取消", "Cancel"),
                                        onClick = { view = SnapshotSheetView.List },
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(20.dp))
                                    TextButton(
                                        text = t("保存", "Save"),
                                        onClick = {
                                            val name = renameText
                                            val ordered = selectedOrdered
                                            view = SnapshotSheetView.List
                                            scope.launch {
                                                val err = Snapshots.renameMany(context, ordered, name)
                                                exitMultiSelect()
                                                UiFeedback.toast(
                                                    err ?: t("已重命名 ${ordered.size} 份快照", "Renamed ${ordered.size} snapshots"),
                                                )
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.textButtonColorsPrimary(),
                                    )
                                }
                            }

                            SnapshotSheetView.Delete -> {
                                val snap = detail
                                if (snap != null) {
                                    Text(
                                        t(
                                            "快照文件会一并删除，之后不能再用来恢复",
                                            "The snapshot file is deleted too and can't be used to restore later",
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        style = MiuixTheme.textStyles.subtitle,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(Modifier.height(18.dp))
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        TextButton(
                                            text = t("取消", "Cancel"),
                                            onClick = { view = SnapshotSheetView.Detail },
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(Modifier.width(20.dp))
                                        TextButton(
                                            text = t("删除", "Delete"),
                                            onClick = {
                                                view = SnapshotSheetView.List
                                                detail = null
                                                scope.launch { Snapshots.remove(context, snap) }
                                            },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.textButtonColorsPrimary(),
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    SheetGroup {
                                        SheetAction(
                                            text = t("返回", "Back"),
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            divider = false,
                                        ) { view = SnapshotSheetView.Detail }
                                    }
                                }
                            }

                            SnapshotSheetView.List -> Unit
                        }
                    }
                }
            }
        }
    }

    // 批量导出进度：盖在列表面板之上的独立对话框，导出中只能走「取消」或「后台运行」
    AppDialog(
        visible = exporting,
        title = t("打包中", "Packing"),
        onDismissRequest = {
            // 点外面 / 返回键当作取消：真中断并关弹窗
            cancelRequested.set(true)
            exportJob?.cancel()
            exporting = false
        },
        buttons = listOf(
            AppDialogButton(t("后台运行", "Run in background"), AppDialogRole.Cancel) {
                background = true
                exporting = false // job 继续跑，完成后走底部提示
            },
            AppDialogButton(t("取消", "Cancel"), AppDialogRole.Destructive) {
                cancelRequested.set(true)
                exportJob?.cancel()
                exporting = false
            },
        ),
    ) {
        DisposableEffect(exporting) {
            if (exporting) UiFeedback.onSheetShown()
            onDispose { if (exporting) UiFeedback.onSheetHidden() }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PackingSpinner()
            Spacer(Modifier.height(16.dp))
            Text(
                t("打包中", "Packing…"),
                color = MiuixTheme.colorScheme.onSurface,
                style = MiuixTheme.textStyles.main,
            )
        }
    }

    // iOS：点顶部搜索按钮后弹官方全屏浮动搜索。搜索框从底部浮起、结果覆盖全屏。
    // 用全屏透明 Dialog 承载（GlasmioFloatingSearch 是全屏包裹式组件，必须占满一整个窗口）。
    if (ThemeState.uiStyle == ThemeState.UI_STYLE_IOS && searching) {
        Dialog(
            onDismissRequest = { searching = false; query = "" },
            properties = DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
            ),
        ) {
            Box(Modifier.fillMaxSize()) {
                GlasmioFloatingSearch(
                    active = true,
                    query = TextFieldValue(query, TextRange(query.length)),
                    onQueryChange = { query = it.text },
                    onSearch = {},
                    onDismiss = { searching = false; query = "" },
                    placeholder = t("搜索快照名", "Search snapshots"),
                    cancelLabel = t("取消", "Cancel"),
                    backdrop = IosBlurBackdrop.current,
                    handleBack = true,
                    results = { padding ->
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(padding)
                                .padding(horizontal = 12.dp),
                        ) {
                            if (shown.isEmpty()) {
                                Text(
                                    t("没有匹配的快照", "No matching snapshots"),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 26.dp),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    style = MiuixTheme.textStyles.subtitle,
                                    textAlign = TextAlign.Center,
                                )
                            } else {
                                shown.forEach { snap ->
                                    SnapshotRow(
                                        snap = snap,
                                        onClick = {
                                            searching = false
                                            query = ""
                                            detail = snap
                                            view = SnapshotSheetView.Detail
                                        },
                                    )
                                }
                            }
                        }
                    },
                ) {}
            }
        }
    }
}

/**
 * 导出进度指示器：30dp 的圆，一颗内切点绕着圆顺时针一直转。
 *
 * 用无限动画驱动角度，点沿圆周半径 r-dot 的位置画，转满 360° 无缝循环。
 */
@Composable
private fun PackingSpinner() {
    val infinite = rememberInfiniteTransition(label = "packingSpinner")
    val angle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "packingAngle",
    )
    val ringColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val dotColor = MiuixTheme.colorScheme.primary
    Canvas(Modifier.size(30.dp)) {
        val radius = size.minDimension / 2f
        val dotRadius = radius * 0.22f
        val orbit = radius - dotRadius
        drawCircle(color = ringColor.copy(alpha = 0.25f), radius = radius, style = Stroke(1.5.dp.toPx()))
        val rad = Math.toRadians(angle.toDouble())
        val cx = center.x + orbit * cos(rad).toFloat()
        val cy = center.y + orbit * sin(rad).toFloat()
        drawCircle(color = dotColor, radius = dotRadius, center = Offset(cx, cy))
    }
}

/** 多选底栏里的一颗：图标在上、文字在下 */
@Composable
private fun RowScope.MultiBarButton(
    text: String,
    icon: Painter,
    tint: Color,
    flipIcon: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .weight(1f)
            .clip(g2Shape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painter = icon,
            contentDescription = text,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer { scaleY = if (flipIcon) -1f else 1f },
            tint = tint,
        )
        Spacer(Modifier.height(4.dp))
        Text(text, color = tint, style = MiuixTheme.textStyles.subtitle)
    }
}

/**
 * 列表里的一条：名字 + 版本 / 大小 / 时间。
 * 普通态右侧一个「›」表示能点进去；多选态换成 checkbox，旁边标勾选序号。
 */
@Composable
private fun SnapshotRow(
    snap: Snapshot,
    multiSelect: Boolean = false,
    checked: Boolean = false,
    order: Int = 0,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(g2Shape(14.dp))
            // 长按任意一条进多选：原来挂在标题行加号上，那个入口已经收掉
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 4.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                snap.name,
                color = MiuixTheme.colorScheme.onSurface,
                style = MiuixTheme.textStyles.main,
            )
            Text(
                buildString {
                    append(snap.version)
                    append(" · ").append(snap.sizeLabel)
                    append(" · ").append(snap.timeLabel)
                    if (!snap.exists) append(t(" · 文件已丢失", " · file missing"))
                },
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.subtitle,
            )
        }
        Spacer(Modifier.width(10.dp))
        if (multiSelect) {
            if (checked && order > 0) {
                Text(
                    order.toString(),
                    color = MiuixTheme.colorScheme.primary,
                    style = MiuixTheme.textStyles.main,
                )
                Spacer(Modifier.width(6.dp))
            }
            Checkbox(
                state = if (checked) ToggleableState.On else ToggleableState.Off,
                onClick = null,
                enabled = false,
            )
        } else {
            Text(
                "›",
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.main,
            )
        }
    }
}

/**
 * 面板里的一组操作：一张圆角卡，行都长在里面
 *
 * 面板底色是 surface，卡片用 surfaceContainer 提一层，行与行之间只靠卡内那条
 * 内缩的细线分开 —— 线不贯通整块面板，看起来是「卡里的分隔」而不是「面板被切开」。
 */
@Composable
internal fun SheetGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(g2Shape(16.dp))
            .background(MiuixTheme.colorScheme.surfaceContainer),
        content = content,
    )
}

/**
 * 卡片里的一行操作：整行可点、居中
 *
 * @param divider 顶上画一条 1px 细线，左右各缩 16dp。组里第一行不画。
 * 线画在这一行自己的绘制层里、贴着上边，不额外占高度。
 */
@Composable
internal fun SheetAction(
    text: String,
    color: Color = MiuixTheme.colorScheme.primary,
    divider: Boolean = true,
    onClick: () -> Unit,
) {
    val lineColor = MiuixTheme.colorScheme.dividerLine
    Box(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                if (divider) {
                    // 线以 y 为中心画，压在行边界上会被裁掉一半，往里挪半个线宽
                    val stroke = 1.dp.toPx()
                    val half = stroke / 2f
                    val inset = 16.dp.toPx()
                    drawLine(
                        color = lineColor,
                        start = Offset(inset, half),
                        end = Offset(size.width - inset, half),
                        strokeWidth = stroke,
                    )
                }
            }
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = color, style = MiuixTheme.textStyles.main)
    }
}
