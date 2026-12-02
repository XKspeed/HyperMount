package com.xkspeed.HyperMount.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xkspeed.HyperMount.core.Module
import com.xkspeed.HyperMount.core.ModuleState
import com.xkspeed.HyperMount.core.Snapshots
import com.xkspeed.HyperMount.core.SystemVersion
import com.xkspeed.HyperMount.core.UpdateInfo
import com.xkspeed.HyperMount.i18n.t
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.xkspeed.HyperMount.ui.component.glass.ScrollPage
import com.xkspeed.HyperMount.ui.component.glass.TopBarTuning
import com.xkspeed.HyperMount.ui.components.BottomActions
import com.xkspeed.HyperMount.ui.components.InfoRow
import com.xkspeed.HyperMount.ui.components.locateHighlight
import com.xkspeed.HyperMount.ui.components.SectionCard
import com.xkspeed.HyperMount.ui.components.StatusDot
import com.xkspeed.HyperMount.ui.util.LocalIsWideScreen
import com.xkspeed.HyperMount.ui.util.pageContentPadding
import com.xkspeed.HyperMount.ui.util.pageScrollModifiers
import com.xkspeed.HyperMount.ui.util.rememberBlurBackdrop
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Update
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.window.WindowDialog
import com.xkspeed.HyperMount.ui.component.mountOverScrollVertical

/** 有新版本时的绿色胶囊 与主页那颗同色 */
private val UpdateGreen = Color(0xFF2E7D32)

@Composable
fun HomePage(
    padding: PaddingValues,
    state: ModuleState,
    rootOk: Boolean?,
    busy: Boolean,
    moduleLatest: UpdateInfo?,
    onOpenAbout: () -> Unit,
    onPickRescue: () -> Unit,
    onPickTarget: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenVolumeCheck: () -> Unit = {},
    onExportModule: () -> Unit = {},
) {
    // 快照从底部弹出 不另开页面
    var showSnapshots by remember { mutableStateOf(false) }
    val isWideScreen = LocalIsWideScreen.current
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // 拦截提示把用户带回来时：滚到文件卡再点亮
    // large-title(0) + 状态卡(1) + [root 提示卡] + 「文件」标题 + 文件卡
    LaunchedEffect(Locate.pending) {
        val target = Locate.pending ?: return@LaunchedEffect
        if (target.tab != 0) return@LaunchedEffect
        // large-title(0) + 状态卡(1) + [root 提示卡] + 「文件」标题 + 文件卡
        val index = if (rootOk == false) 4 else 3
        runCatching { listState.animateScrollToItem(index) }
        Locate.consume()
        Locate.hint(target)
    }
    var showStartConfirm by remember { mutableStateOf(false) }
    // 音量键没校验过：开测前先拦一道 救砖时按不动就白测了
    var showVolumeGate by remember { mutableStateOf(false) }
    // 拦下来是因为「校验过时」（系统版本变了）还是「从没校验」
    var volumeGateStale by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val backdrop = rememberBlurBackdrop()

    // 和主页同一条标准：模块默认不带日志目录 没选就不让开始
    val logDirReady = state.logDir.isNotBlank()

    // 守护运行时把状态卡撑开 直接在这里看脚本输出 停下来再收回
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val logListState = rememberLazyListState()
    // 放单例：切到设置再回来 这一轮的输出还在
    val logLines = HomeUiState.logLines
    val hasRun = HomeUiState.hasRun

    LaunchedEffect(state.daemonRunning) {
        if (state.daemonRunning) {
            // 新的一轮：先把上一轮留下的输出清掉，避免开场闪一下旧日志
            if (hasRun) HomeUiState.logLines = emptyList()
            HomeUiState.hasRun = true
            // 输出不再增长就慢慢看，守护静静待着时不必每 1.5 秒问一次
            var lastLen = -1
            var idle = 0
            while (true) {
                val text = Module.tailLog(300)
                HomeUiState.logLines = if (text.isBlank()) emptyList() else text.lines()
                idle = if (text.length != lastLen) 0 else idle + 1
                lastLen = text.length
                delay(if (idle < 2) 1500L else 5000L)
            }
        } else if (hasRun) {
            // 流程结束（走完页面 / 音量键）时再补读一次：
            // 轮询协程刚被取消，最后几行不能因此丢掉
            val text = Module.tailLog(300)
            if (text.isNotBlank()) HomeUiState.logLines = text.lines()
        }
    }

    // 只在贴底时跟随 往上翻历史不被拽回来
    LaunchedEffect(logLines.size) {
        if (logLines.isEmpty()) return@LaunchedEffect
        val last = logListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        if (last >= logLines.size - 3) {
            runCatching { logListState.scrollToItem(logLines.size - 1) }
        }
    }

    val logAreaHeight by animateDpAsState(
        // 跑完不收起：把上一次的输出留在原地，直到下次开始或退出页面
        targetValue = if (state.daemonRunning || logLines.isNotEmpty()) {
            (screenHeight * 0.3f - 96.dp).coerceAtLeast(120.dp)
        } else {
            0.dp
        },
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "logArea",
    )

    ScrollPage(
        title = t("系统界面", "System UI"),
        // 定位请求要滚动这一份才有效
        listState = listState,
        // 顶栏只留模块版本：前面那半句「救砖与界面替换」是这个页面的功能说明
        // 用户进来看一眼就知道在哪 不用再占一行
        subtitle = if (state.version.isNotBlank()) t("模块 v${state.version}", "Module v${state.version}") else null,
        // 右上角：进配置（常驻救砖 + 救砖逻辑）
        // 用齿轮：底栏「设置」已经换成扳手 不会再和它撞
        // 尺寸定稿 24dp 不偏移 不再进调试页
        onTopAction = onOpenSettings,
        topActionIcon = rememberVectorPainter(MiuixIcons.Settings),
        topActionDescription = t("配置", "Config"),
        topActionIconSize = TopBarTuning.MENU_ICON_SIZE.dp,
        // 和主页同款：版本号右边冒一颗绿色胶囊 只有清单里的模块版本比本地新才出现
        subtitleExtra = {
            AnimatedVisibility(
                visible = moduleLatest != null,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Row(
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(UpdateGreen)
                        .clickable(onClick = onOpenAbout)
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Update,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        t("模块有新版本", "Module update available"),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        },
        // 底栏高度由外层 Scaffold 给出；再留出底部操作条的高度 滚到底最后一项停在它上方
        bottomPadding = padding.calculateBottomPadding() + 128.dp,
        // 操作条钉在底栏上沿：盖在列表之上 不跟着滚 也不挡底栏
        // 操作条采样页面 backdrop 做磨砂卡片：和底栏同一套模糊 盖在列表上不穿透
        overlay = { pageBackdrop ->
            BottomActions(
                backdrop = pageBackdrop,
                running = state.daemonRunning,
                busy = busy,
                // 待测界面选好才把按钮升上来；救砖界面缺的话点了会拦一道
                ready = state.targetPath.isNotBlank(),
                // 条件不满足不再灰按钮：点了统一弹提示 并带用户去对应的卡
                onStart = {
                    when {
                        rootOk != true -> scope.launch { UiFeedback.toast(t("还没拿到 root 权限", "Root access not granted yet")) }
                        !state.rescueReady -> scope.launch {
                            if (UiFeedback.show(t("先选一个救砖界面", "Pick a rescue build first"), t("去选择", "Select"))) {
                                Locate.request(LocateTarget.HOME_RESCUE)
                            }
                        }
                        state.targetPath.isBlank() -> scope.launch {
                            if (UiFeedback.show(t("先选一个待测界面", "Pick a test build first"), t("去选择", "Select"))) {
                                Locate.request(LocateTarget.HOME_TARGET)
                            }
                        }
                        state.logDir.isBlank() -> scope.launch {
                            if (UiFeedback.show(t("未指定日志目录，去设置里选一个", "No log directory set — choose one in Settings"), t("去设置", "Settings"))) {
                                Locate.request(LocateTarget.LOG_DIR)
                            }
                        }
                        // 系统版本变了：上次校验记下的设备号可能全变了，必须重验
                        UiConfigState.needsVolumeRecheck() -> {
                            volumeGateStale = true
                            showVolumeGate = true
                        }
                        // 音量键没校验过就先拦下来 救砖全靠它 按不动等于白测
                        !state.volumeAssessed -> {
                            volumeGateStale = false
                            showVolumeGate = true
                        }
                        else -> showStartConfirm = true
                    }
                },
                onStop = onStop,
            )
        },
    ) {
                // ---- 状态卡 ----
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StatusDot(
                                    if (state.daemonRunning) MiuixTheme.colorScheme.primary
                                    else MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Text(
                                    if (state.daemonRunning) t("守护中", "Guarding") else t("空闲", "Idle"),
                                    style = MiuixTheme.textStyles.title2,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                buildString {
                                    if (state.daemonRunning) append("PID ${state.running}")
                                    else append(t("未在运行", "Not running"))
                                    append(t(" · 已救砖 ${state.protectCount} 次", " · Rescued ${state.protectCount} times"))
                                    if (state.rescueOff) append(t(" · 系统救援已屏蔽", " · System rescue blocked"))
                                },
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                style = MiuixTheme.textStyles.subtitle,
                            )
                            if (logAreaHeight > 0.dp) {
                                Spacer(Modifier.height(12.dp))
                                Box(
                                    Modifier.fillMaxWidth()
                                        .height(logAreaHeight)
                                        .clipToBounds()
                                ) {
                                    if (logLines.isEmpty()) {
                                        Text(
                                            t("等待脚本输出…", "Waiting for script output…"),
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            style = MiuixTheme.textStyles.subtitle,
                                        )
                                    } else {
                                        // 和主页一致：日志区自己吃掉滚动 到边只回弹不带走页面
                                        LazyColumn(
                                            state = logListState,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .scrollEndHaptic()
                                                .mountOverScrollVertical(nestedScrollToParent = false),
                                        ) {
                                            itemsIndexed(logLines) { _, line ->
                                                Text(
                                                    line.ifEmpty { " " },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    color = when {
                                                        isErrorLine(line) ->
                                                            MiuixTheme.colorScheme.error
                                                        line.contains("OK") || line.contains("成功") ->
                                                            MiuixTheme.colorScheme.primary
                                                        else -> MiuixTheme.colorScheme.onSurface
                                                    },
                                                    fontSize = 10.sp,
                                                    lineHeight = 14.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (rootOk == false) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    t("未获得 root 权限", "Root access not granted"),
                                    color = MiuixTheme.colorScheme.error,
                                    style = MiuixTheme.textStyles.main,
                                    fontWeight = FontWeight.Medium,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    t("请在弹出的授权框里允许本应用使用 su 然后重新打开", "Allow su for this app in the prompt, then reopen"),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    style = MiuixTheme.textStyles.subtitle,
                                )
                            }
                        }
                    }
                }

                // ---- 文件 ----
                item { SmallTitle(t("文件", "Files")) }
                item {
                    SectionCard {
                        ArrowPreference(
                            title = t("救砖界面", "Rescue build"),
                            // 没选就传 null 而不是空串：空串仍占一行行高 标题会被顶偏
                            summary = if (state.rescueReady) "MiuiSystemUI.apk" else null,
                            onClick = onPickRescue,
                            // 跑起来之后两个 apk 都锁死：脚本用的是启动那一刻的路径
                            enabled = !state.daemonRunning && !busy,
                            modifier = Modifier.locateHighlight(LocateTarget.HOME_RESCUE),
                        )
                        ArrowPreference(
                            title = t("待测界面", "Test build"),
                            summary = if (state.targetPath.isNotBlank()) {
                                state.targetPath.substringAfterLast('/')
                            } else {
                                null
                            },
                            onClick = onPickTarget,
                            enabled = !state.daemonRunning && !busy,
                            modifier = Modifier.locateHighlight(LocateTarget.HOME_TARGET),
                        )
                        // 快照：从底部拉起，记录当下这份 / 导出 / 设为救砖都在里面
                        ArrowPreference(
                            title = t("界面快照", "Interface snapshots"),
                            onClick = { showSnapshots = true },
                        )
                        // 保存无日志的「挂载界面」正式包：给改完界面的人分发用
                        ArrowPreference(
                            title = t("保存为挂载模块", "Save as mount module"),
                            onClick = onExportModule,
                        )
                    }
                }

                // ---- 设备 ----
                val sysBuild = SystemVersion.build
                if (state.model.isNotBlank() || sysBuild.isNotBlank() || state.androidVer.isNotBlank()) {
                    item { SmallTitle(t("设备", "Device")) }
                    item {
                        SectionCard {
                            // 只给 ROM 的具体版本串（4.0.24.0.WOCCNXM 这种）
                            // os4.0 / Android 16 这类大版本号不参与展示
                            val sysVer = sysBuild.ifBlank { state.androidVer }
                            if (sysVer.isNotBlank()) InfoRow(t("系统", "OS"), sysVer)
                            if (state.model.isNotBlank()) InfoRow(t("机型", "Model"), state.model)
                            InfoRow(
                                t("音量键", "Volume keys"),
                                when {
                                    UiConfigState.needsVolumeRecheck() -> t("校验已过时", "Outdated")
                                    state.volumeAssessed -> t("已校验完成", "Verified")
                                    else -> t("未校验", "Not verified")
                                },
                            )
                        }
                    }
                }
    }

    // 音量键没校验过：开测前拦一道 左右两个出口
    if (showVolumeGate) {
        WindowDialog(
            show = true,
            title = if (volumeGateStale) t("音量键校验已过时", "Volume key check outdated")
            else t("未完成音量键校验", "Volume key check not done"),
            summary = if (volumeGateStale)
                t("系统版本已变化，请重新校验音量键", "System version changed — verify the volume keys again")
            else null,
            maxWidth = 560.dp,
            onDismissRequest = { showVolumeGate = false },
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = t("暂不前往", "Not now"),
                    onClick = { showVolumeGate = false },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(20.dp))
                TextButton(
                    text = t("前往校验", "Check now"),
                    onClick = {
                        showVolumeGate = false
                        onOpenVolumeCheck()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }

    // 开始前二次确认：确认完立刻把待测界面换进模块目录 不再等
    if (showStartConfirm) {
        WindowDialog(
            show = true,
            title = t("开始测试", "Start test"),
            summary = t("确认后立即替换界面", "The build is swapped in right after you confirm"),
            maxWidth = 560.dp,
            onDismissRequest = { showStartConfirm = false },
        ) {
            Text(
                state.targetPath.substringAfterLast('/'),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.subtitle,
            )
            Spacer(Modifier.height(20.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = t("取消", "Cancel"),
                    onClick = { showStartConfirm = false },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(20.dp))
                TextButton(
                    text = t("继续", "Continue"),
                    onClick = {
                        // 确认这会儿配置也可能被清空：开跑前再核一次
                        if (state.logDir.isBlank()) {
                            scope.launch {
                                if (UiFeedback.show(t("未指定日志目录，去设置里选一个", "No log directory set — choose one in Settings"), t("去设置", "Settings"))) {
                                    Locate.request(LocateTarget.LOG_DIR)
                                }
                            }
                            return@TextButton
                        }
                        showStartConfirm = false
                        onStart()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }

    SnapshotSheet(
        show = showSnapshots,
        kind = Snapshots.KIND_SYSTEMUI,
        onDismiss = { showSnapshots = false },
    )
}

private object HomeUiState {
    var logLines by mutableStateOf<List<String>>(emptyList())
    var hasRun by mutableStateOf(false)
}

private fun toast(context: Context, msg: String) {
    if (msg.isNotBlank()) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
}
