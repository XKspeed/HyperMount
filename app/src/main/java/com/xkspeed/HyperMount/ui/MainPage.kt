package com.xkspeed.HyperMount.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xkspeed.HyperMount.core.AppVersion
import com.xkspeed.HyperMount.core.ApkStore
import com.xkspeed.HyperMount.core.LastRun
import com.xkspeed.HyperMount.core.LogConfig
import com.xkspeed.HyperMount.core.Snapshots
import com.xkspeed.HyperMount.core.ModuleState
import com.xkspeed.HyperMount.core.Logcat
import com.xkspeed.HyperMount.core.Module
import com.xkspeed.HyperMount.core.UpdateInfo
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.component.glass.ScrollPage
import com.xkspeed.HyperMount.ui.component.glass.TopBarTuning
import com.xkspeed.HyperMount.ui.components.BottomActions
import com.xkspeed.HyperMount.ui.components.SectionCard
import com.xkspeed.HyperMount.ui.components.locateHighlight
import com.xkspeed.HyperMount.ui.components.StatusDot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Update
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.window.WindowDialog
import kotlin.math.roundToInt
import com.xkspeed.HyperMount.ui.component.mountOverScrollVertical

/** 有新版本时的绿色胶囊 */
private val UpdateGreen = Color(0xFF2E7D32)

/**
 * 主页：自己的测试流程
 *
 * 逻辑照搬「双兼容版 logcat.sh」：
 * 后台 pm install 待测 apk → 等 2 秒 → 只抓 crash 缓冲区
 * 自动回滚打开时再盯日志大小 超阈值就回滚到系统预装组件
 *
 * 和「界面」页完全独立：两份 apk 都不复制，脚本直接读原路径安装
 * 也不依赖模块守护 自动回滚关掉也能单独抓日志
 */
@Composable
fun MainPage(
    padding: PaddingValues,
    state: ModuleState,
    rootOk: Boolean?,
    latest: UpdateInfo?,
    onOpenAbout: () -> Unit,
    onPickTarget: () -> Unit,
    onOpenConfig: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 自动回滚是主页自己的开关 存在本地 不读也不改模块的 LOG_MODE
    val autoReplace = LogConfig.autoReplace

    var showStartConfirm by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    // 手动回滚组件：不经过崩溃检测，点了就退回预装版
    var showRollbackConfirm by remember { mutableStateOf(false) }
    // 指定组件救砖包：可以从快照里挑，也可以不用（回滚系统预装版）
    var showRescuePick by remember { mutableStateOf(false) }
    // 快照从底部弹出 不另开页面
    var showSnapshots by remember { mutableStateOf(false) }
    var rollingBack by remember { mutableStateOf(false) }
    // 会话与输出放单例：切到设置/关于再回来 还在跑的那一轮不会“凭空消失”
    val session = MainUiState.session
    val running = MainUiState.running
    val logLines = MainUiState.logLines
    val logSize = MainUiState.logSize
    val logListState = rememberLazyListState()

    // 进页面先把累计回滚次数捞出来 不用等第一次轮询
    LaunchedEffect(Unit) { MainUiState.rescued = Logcat.rescuedCount() }

    // 救砖组件的备选来自快照仓库 进页面读一次
    LaunchedEffect(Unit) { Snapshots.load(context) }

    // 测试在跑 或者脚本刚起来还没读到状态 就把日志区撑开
    val showLog = running || session != null

    // 跑着就每 1.5 秒拉一次运行日志与状态
    LaunchedEffect(session?.file) {
        val s = session ?: return@LaunchedEffect
        // 只有「跑着 → 停下」这一刻才落盘，重进页面不刷新时间
        var wasRunning = MainUiState.running
        // 日志不再增长就慢慢看：守护静静待着时没必要每 1.5 秒问一次
        var lastSize = -1L
        var idle = 0
        while (true) {
            val p = Logcat.poll(s.file)
            MainUiState.logLines = if (p.text.isBlank()) emptyList() else p.text.lines()
            MainUiState.logSize = p.size
            MainUiState.running = p.running
            if (!p.running) {
                MainUiState.rescued = Logcat.rescuedCount()
                if (wasRunning) {
                    // 结束时把结论落盘：SystemUI 反复重启时看不见界面 只能事后看
                    val r = p.text.lineSequence()
                        .lastOrNull { it.contains("结果:") }
                        ?.substringAfter("结果:")?.trim().orEmpty()
                    if (r.isNotBlank()) LastRun.save(context, Logcat.DEFAULT_PKG, r)
                }
                break
            }
            wasRunning = true
            idle = if (p.size != lastSize) 0 else idle + 1
            lastSize = p.size
            delay(if (idle < 2) 1500L else 5000L)
        }
    }

    // 只在已经贴底时跟随：用户往上翻历史时不再被硬拽回来
    LaunchedEffect(logLines.size) {
        if (logLines.isEmpty()) return@LaunchedEffect
        val last = logListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        if (last >= logLines.size - 3) {
            runCatching { logListState.scrollToItem(logLines.size - 1) }
        }
    }

    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val logAreaHeight by animateDpAsState(
        targetValue = if (showLog) {
            (screenHeight * 0.3f - 96.dp).coerceAtLeast(120.dp)
        } else {
            0.dp
        },
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "mainLogArea",
    )

    // 只有一个待测 apk 要选 救砖改成崩溃后直接回滚
    val targetReady = LogConfig.targetPath.isNotBlank()

    // 日志目录是开机测试的硬前提：模块里默认是空的 没选就写不了日志
    // 光看配置还不够 目录可能被删了 真正启动前再问一次 shell
    val logDirReady = state.logDir.isNotBlank()

    // 测试一旦开跑 三样东西就锁死：路径在启动那一刻已经交给脚本了
    // 这时候还能改只会让人以为改的是正在跑的这一轮
    val locked = running || starting

    // 拦截提示把用户带回来时：滚到文件卡再点亮
    // large-title(0) + 状态卡(1) + [root 提示卡] + 「文件」标题 + 文件卡
    val listState = rememberLazyListState()
    LaunchedEffect(Locate.pending) {
        val target = Locate.pending ?: return@LaunchedEffect
        if (target.tab != 1) return@LaunchedEffect
        // large-title(0) + 状态卡(1) + [root 提示卡] + 「文件」标题 + 文件卡
        val index = if (rootOk == false) 4 else 3
        runCatching { listState.animateScrollToItem(index) }
        Locate.consume()
        Locate.hint(target)
    }

    val rescueCount = MainUiState.rescued

    fun startTest() {
        scope.launch {
            if (!targetReady) {
                if (UiFeedback.show(t("先选待测组件", "Pick a test component first"), t("去选择", "Select"))) {
                    Locate.request(LocateTarget.MAIN_TARGET)
                }
                return@launch
            }
            // 二次确认这一会儿也可能被清空：开跑前再核一次 免得脚本空跑一趟
            if (state.logDir.isBlank()) {
                if (UiFeedback.show(t("未指定日志目录，去设置里选一个", "No log directory set — choose one in Settings"), t("去设置", "Settings"))) {
                    Locate.request(LocateTarget.LOG_DIR)
                }
                return@launch
            }
            starting = true
            // 待测原文件位置不动 只做存在性检查
            val target = LogConfig.targetPath
            if (!Logcat.exists(target)) {
                starting = false
                if (UiFeedback.show(t("待测组件不见了，重新选一次", "Test component is missing — pick again"), t("去选择", "Select"))) {
                    Locate.request(LocateTarget.MAIN_TARGET)
                }
                return@launch
            }
            // 老配置没记包名：开跑前补读一次，用来判断是不是 plugin
            val tpkg = LogConfig.targetPkg.ifBlank {
                withContext(Dispatchers.IO) { packageNameOf(context, java.io.File(target)) }.orEmpty()
            }
            if (tpkg.isNotBlank() && tpkg != LogConfig.targetPkg) {
                LogConfig.targetPkg = tpkg
                LogConfig.save(context)
            }
            val pluginMode = tpkg == Logcat.PLUGIN_PKG

            // 待测复制到 cache 再装：system_server 读不了 /storage 下的 fuse 文件
            val staged = when (val r = Logcat.stageTarget(target)) {
                is Logcat.StageResult.Ok -> r.path
                is Logcat.StageResult.Fail -> {
                    starting = false
                    UiFeedback.toast(r.reason)
                    return@launch
                }
            }
            when (
                val r = Logcat.start(
                    pkg = Logcat.DEFAULT_PKG,
                    seconds = LogConfig.seconds,
                    sizeLimitKb = LogConfig.sizeLimitKb,
                    targetApk = staged,
                    autoRollback = autoReplace,
                    rescueApk = LogConfig.componentRescue,
                    pluginMode = pluginMode,
                    fatalThreshold = state.fatalThreshold.toIntOrNull() ?: 3,
                    dir = state.logDir,
                )
            ) {
                is Logcat.StartResult.Fail -> {
                    starting = false
                    UiFeedback.toast(r.reason)
                }
                is Logcat.StartResult.Ok -> {
                    val s = r.session
                    starting = false
                    MainUiState.session = s
                    MainUiState.running = true
                    MainUiState.logLines = emptyList()
                    MainUiState.logSize = 0L
                }
            }
        }
    }

    fun stopTest() {
        scope.launch {
            Logcat.stop()
            MainUiState.running = false
            // 手动停止后保留这一轮的输出 方便回看跑到哪一步
            // session 不清空 日志区就不会收起来 下次开始时会自动重置
            val s = session
            if (s != null) {
                val p = Logcat.poll(s.file)
                if (p.text.isNotBlank()) MainUiState.logLines = p.text.lines()
                MainUiState.logSize = p.size
                MainUiState.running = false
            }
        }
    }

    ScrollPage(
        title = t("组件", "Component"),
        // 定位请求要滚动这一份才有效
        listState = listState,
        subtitle = "v${AppVersion.name}",
        subtitleExtra = {
            AnimatedVisibility(
                visible = latest != null,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                // 平时整块不占位 只有查到新版本才冒出来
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
                        t("有新版本可用", "Update available"),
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
                running = running,
                busy = starting,
                // 待测 apk 选好才把按钮升上来；日志目录缺的话点了会拦一道
                ready = targetReady,
                // 条件不满足不再灰按钮：点了统一弹提示 并带用户去对应的卡
                onStart = {
                    when {
                        rootOk != true -> scope.launch { UiFeedback.toast(t("还没拿到 root 权限", "Root access not granted yet")) }
                        !targetReady -> scope.launch {
                            if (UiFeedback.show(t("先选待测组件", "Pick a test component first"), t("去选择", "Select"))) {
                                Locate.request(LocateTarget.MAIN_TARGET)
                            }
                        }
                        // 只判「有没有配」：目录不存在会由脚本 mkdir -p 建出来
                        state.logDir.isBlank() -> scope.launch {
                            if (UiFeedback.show(t("未指定日志目录，去设置里选一个", "No log directory set — choose one in Settings"), t("去设置", "Settings"))) {
                                Locate.request(LocateTarget.LOG_DIR)
                            }
                        }
                        else -> showStartConfirm = true
                    }
                },
                onStop = { stopTest() },
            )
        },
        // 右上角：进配置页（抓取时长 / 日志大小判定）
        // 用齿轮：底栏「设置」已经换成扳手 这里再放齿轮不会撞
        onTopAction = onOpenConfig,
        topActionIcon = rememberVectorPainter(MiuixIcons.Settings),
        topActionDescription = t("配置", "Config"),
        topActionIconSize = TopBarTuning.MENU_ICON_SIZE.dp,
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
                            if (running) MiuixTheme.colorScheme.primary
                            else MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Text(
                            if (running) t("测试中", "Testing") else t("空闲", "Idle"),
                            style = MiuixTheme.textStyles.title2,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        buildString {
                            if (running) {
                                append(Logcat.DEFAULT_PKG)
                                append(t(" · 抓取 ", " · Capturing ")).append(LogConfig.seconds).append(t(" 秒", " s"))
                            } else {
                                val last = LastRun.text()
                                if (last.isBlank()) {
                                    append(t("未在运行", "Not running"))
                                } else {
                                    append(t("上次 ", "Last ")).append(LastRun.timeText()).append(" · ").append(last)
                                }
                            }
                            append(t(" · 自动回滚", " · Auto-rollback")).append(if (autoReplace) t("开", " on") else t("关", " off"))
                            if (rescueCount > 0) append(t(" · 已回滚 ", " · Rolled back ")).append(rescueCount).append(t(" 次", " times"))
                            if (logSize > 0) append(" · ").append(Module.fmtSize(logSize))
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
                                    t("等待输出…", "Waiting for output…"),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    style = MiuixTheme.textStyles.subtitle,
                                )
                            } else {
                                // 日志区自己吃下滚动：到边也不再把页面带着走
                                // nestedScrollToParent = false 时不往父级派发 只留自己的阻尼回弹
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
                                                line.contains("回滚成功") || line.contains("安装完成") ->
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

        // ---- 文件：开关 + 待测 apk ----
        item { SmallTitle(t("文件", "Files")) }
        item {
            SectionCard {
                SwitchPreference(
                    checked = autoReplace,
                    onCheckedChange = {
                        LogConfig.autoReplace = it
                        LogConfig.save(context)
                    },
                    title = t("崩溃自动恢复", "Auto-recover"),
                    enabled = !locked,
                )
                ArrowPreference(
                    title = t("救砖组件", "Rescue component"),
                    summary = if (LogConfig.componentRescue.isNotBlank()) {
                        LogConfig.componentRescue.substringAfterLast('/')
                    } else {
                        t("未指定 · 回滚系统预装版", "Not set — rolls back to the system build")
                    },
                    onClick = { if (!locked) showRescuePick = true },
                    enabled = !locked,
                )
                ArrowPreference(
                    title = t("待测组件", "Test component"),
                    summary = if (targetReady) {
                        LogConfig.targetPath.substringAfterLast('/')
                    } else {
                        null
                    },
                    onClick = onPickTarget,
                    enabled = !locked,
                    modifier = Modifier.locateHighlight(LocateTarget.MAIN_TARGET),
                )
                // 快照：从底部拉起，记录当下这份 / 导出 / 直接设为救砖
                ArrowPreference(
                    title = t("组件快照", "Component snapshots"),
                    onClick = { showSnapshots = true },
                )
            }
        }

        // 组件自己的区域：和测试分开，测试跑着也不会误点到
        item {
            SectionCard {
                ArrowPreference(
                    title = t("回滚组件", "Roll back component"),
                    summary = if (rollingBack) {
                        t("正在回滚…", "Rolling back…")
                    } else {
                        t("恢复到系统预装版本", "Restore the preinstalled build")
                    },
                    onClick = { if (!rollingBack) showRollbackConfirm = true },
                    enabled = !locked && !rollingBack,
                )
            }
        }
    }

    // 开始前二次确认：确认完立刻装待测 apk 不再等
    if (showStartConfirm) {
        WindowDialog(
            show = true,
            title = t("开始测试", "Start test"),
            summary = t("确认后立即安装待测组件", "The test component is installed right after you confirm"),
            maxWidth = 560.dp,
            onDismissRequest = { showStartConfirm = false },
        ) {
            Text(
                LogConfig.targetPath.substringAfterLast('/'),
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
                        showStartConfirm = false
                        startTest()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }

    // 指定救砖组件：从组件快照里挑一份，或干脆不用（回滚系统预装版）
    // 与快照面板同一套底部弹出，左上是关闭而不是记录
    RescuePickSheet(
        show = showRescuePick,
        onDismiss = { showRescuePick = false },
        onPick = { snap ->
            // 先存一份私有加固副本，避免快照本体被删后救砖失效
            // 复制要走 root 且文件上百兆，不能压在点击回调所在的主线程上
            showRescuePick = false
            scope.launch {
                val pin = Snapshots.rescueCopyPath(context, snap)
                if (pin != null) {
                    LogConfig.componentRescue = pin
                    LogConfig.autoReplace = true
                    LogConfig.save(context)
                } else {
                    UiFeedback.toast(t("加固副本失败 详见应用日志", "Failed to save the rescue copy — see the app log"))
                }
            }
        },
        onClear = {
            LogConfig.componentRescue = ""
            LogConfig.save(context)
            showRescuePick = false
        },
    )

    // 手动回滚：只卸更新层，不动用户选的任何文件，也不经过崩溃检测
    if (showRollbackConfirm) {
        WindowDialog(
            show = true,
            title = t("回滚组件", "Roll back component"),
            summary = t(
                "卸载组件更新，回到系统预装版本。界面会重启一次。",
                "Remove the component update and restore the preinstalled build. System UI restarts once.",
            ),
            maxWidth = 560.dp,
            onDismissRequest = { showRollbackConfirm = false },
        ) {
            Text(
                "miui.systemui.plugin",
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.subtitle,
            )
            Spacer(Modifier.height(20.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = t("取消", "Cancel"),
                    onClick = { showRollbackConfirm = false },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(20.dp))
                TextButton(
                    text = t("回滚", "Roll back"),
                    onClick = {
                        showRollbackConfirm = false
                        scope.launch {
                            rollingBack = true
                            val err = Module.rollbackComponent()
                            rollingBack = false
                            if (err == null) {
                                UiFeedback.toast(t("已回滚到预装版", "Restored the preinstalled build"))
                            } else {
                                UiFeedback.show(err, t("知道了", "OK"))
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }

    SnapshotSheet(
        show = showSnapshots,
        kind = Snapshots.KIND_PLUGIN,
        onDismiss = { showSnapshots = false },
    )
}


/** 主页这一轮的状态：放外面 切页回来还在 */
private object MainUiState {
    var session by mutableStateOf<Logcat.Session?>(null)
    var running by mutableStateOf(false)
    var logLines by mutableStateOf<List<String>>(emptyList())
    var logSize by mutableStateOf(0L)
    var rescued by mutableIntStateOf(0)
}

/** 失败判定统一一份：中文、英文、以及 pm install 的非零返回码 */
internal fun isErrorLine(line: String): Boolean =
    line.contains("失败") || line.contains("错误") || line.contains("中止") ||
        line.contains("超时") ||
        line.contains("FAIL") || line.contains("Failure") || line.contains("Exception") ||
        Regex("""exit=[1-9]""").containsMatchIn(line)

