package com.xkspeed.HyperMount.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.xkspeed.HyperMount.core.Module
import com.xkspeed.HyperMount.core.ModuleState
import com.xkspeed.HyperMount.core.Root
import com.xkspeed.HyperMount.core.Snapshots
import com.xkspeed.HyperMount.core.SystemVersion
import com.xkspeed.HyperMount.core.UpdateInfo
import com.xkspeed.HyperMount.ThemeState
import com.xkspeed.HyperMount.i18n.t
import io.github.neoruaa.glasmio.core.LocalGlassColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.xkspeed.HyperMount.ui.component.glass.InteractiveHighlight
import com.xkspeed.HyperMount.ui.component.glass.LiquidGlassPill
import com.xkspeed.HyperMount.ui.component.glass.RebootIcon
import com.xkspeed.HyperMount.ui.component.glass.ScrollPage
import com.xkspeed.HyperMount.ui.ios.AppDialog
import com.xkspeed.HyperMount.ui.ios.AppDialogButton
import com.xkspeed.HyperMount.ui.ios.AppDialogRole
import com.xkspeed.HyperMount.ui.components.BottomActions
import com.xkspeed.HyperMount.ui.components.InfoRow
import com.xkspeed.HyperMount.ui.components.locateHighlight
import com.xkspeed.HyperMount.ui.components.SectionCard
import com.xkspeed.HyperMount.ui.ios.IosGroup
import com.xkspeed.HyperMount.ui.ios.IosRow
import com.xkspeed.HyperMount.ui.ios.IosValueRow
import com.xkspeed.HyperMount.ui.components.StatusDot
import com.xkspeed.HyperMount.ui.util.LocalIsWideScreen
import com.xkspeed.HyperMount.ui.util.isInDarkTheme
import com.xkspeed.HyperMount.ui.util.pageBackgroundColor
import com.xkspeed.HyperMount.ui.util.pageContentPadding
import com.xkspeed.HyperMount.ui.util.pageScrollModifiers
import com.xkspeed.HyperMount.ui.util.rememberBlurBackdrop
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.window.WindowDialog
import com.xkspeed.HyperMount.ui.component.mountOverScrollVertical
import com.xkspeed.HyperMount.ui.util.g2Capsule
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Update
import com.xkspeed.HyperMount.ui.util.symbolPainter

/** 有新版本时的绿色胶囊 与主页那颗同色 */
private val UpdateGreen = Color(0xFF2E7D32)

@Composable
fun HomePage(
    padding: PaddingValues,
    /** iOS 风格下折叠顶栏由外层接管；大标题仍保留，它是顶栏的展开态 */
    showTopBar: Boolean = true,
    /** 大标题按 iOS 排版 */
    iosTitle: Boolean = false,
    /** 折叠进度：0 = 大标题展开，1 = 已滚出顶栏 */
    onCollapse: ((Float) -> Unit)? = null,
    /** 外层 iOS 底栏要跟着这一页的滚动折叠/展开，所以列表状态由 MainScaffold 持有 */
    listState: LazyListState = rememberLazyListState(),
    state: ModuleState,
    stateLoaded: Boolean,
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
    val context = LocalContext.current
    // 进页面先照常显示系统界面页，模块在后台校验，校验中不弹锁（避免冷启动闪一下锁定）。
    // 只有校验结束（stateLoaded）且确认无模块 / 作者非 XKspeed 才弹锁；校验通过才受理操作。
    // 没有 root 时交给 root 提示卡，不算模块校验失败。
    val lockReason = when {
        !stateLoaded -> null
        rootOk != true -> null
        state.version.isBlank() -> t("未刷入配套挂载模块", "No matching mount module installed")
        !state.moduleAuthor.equals("XKspeed", ignoreCase = true) ->
            t("当前模块不是 XKspeed 版", "Module is not an XKspeed build")
        else -> null
    }
    // 校验已结束 + 校验通过，才允许执行界面页内的操作；
    // 校验中点任何操作都给明确提示，不静默 return（UI 规范）。
    val moduleVerified = stateLoaded && rootOk == true && lockReason == null
    fun blockIfUnverified(): Boolean {
        if (moduleVerified) return false
        toast(
            context,
            if (!stateLoaded) t("正在校验模块 稍后再试", "Verifying module, try again shortly")
            else t("模块校验未通过 操作已停用", "Module check failed, actions disabled"),
        )
        return true
    }
    if (lockReason != null) {
        SystemUiLockedPage(reason = lockReason)
        return
    }

    // 快照从底部弹出 不另开页面
    var showSnapshots by remember { mutableStateOf(false) }
    val isWideScreen = LocalIsWideScreen.current
    val scrollBehavior = MiuixScrollBehavior()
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
            // 抄进 app.log 的游标也跟着重置，别把上一轮的尾巴当成已写
            Module.resetTailLogCursor()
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

    val iosStyle = ThemeState.uiStyle == ThemeState.UI_STYLE_IOS
    ScrollPage(
        title = t("系统界面", "System UI"),
        showTopBar = showTopBar,
        iosTitle = iosTitle,
        onCollapse = onCollapse,
        // 定位请求要滚动这一份才有效
        listState = listState,
        // 顶栏只留模块版本：前面那半句「救砖与界面替换」是这个页面的功能说明
        // 用户进来看一眼就知道在哪 不用再占一行
        subtitle = if (state.version.isNotBlank()) t("模块 v${state.version}", "Module v${state.version}") else null,
        // 右上角：一个玻璃胶囊里并排两个按钮——左「强制重启系统界面」、右「配置」
        // 原来是单个圆形齿轮，改成胶囊后两个动作各有独立热区
        actions = { backdrop, glassAlpha ->
            SystemUiKillPill(
                backdrop = backdrop,
                glassAlpha = glassAlpha,
                rootOk = rootOk,
                guard = ::blockIfUnverified,
                onOpenSettings = onOpenSettings,
            )
        },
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
                        .clip(g2Capsule())
                        .background(UpdateGreen)
                        .clickable(onClick = onOpenAbout)
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = symbolPainter(MiuixIcons.Symbol.Update),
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
                    if (blockIfUnverified()) return@BottomActions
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
                onStop = {
                    if (!blockIfUnverified()) onStop()
                },
            )
        },
    ) {
                // ---- 状态卡 ----
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth()
                            // iOS 分组卡按 16dp 贴边，这张共用卡跟着走，左右才不差一截
                            .padding(horizontal = if (iosStyle) 16.dp else 12.dp, vertical = 4.dp),
                        // iOS 下用 Glasmio 的卡片底色：这块里就是实时代码（日志）区，
                        // 不跟着 iOS 会是一块 miuix 灰，和上下分组卡两种颜色
                        colors = if (iosStyle) {
                            CardDefaults.defaultColors(color = LocalGlassColors.current.elevatedBackground)
                        } else {
                            CardDefaults.defaultColors()
                        },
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

                item {
                    AnimatedVisibility(
                        visible = rootOk == false,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        Card(
                            modifier = Modifier.fillMaxWidth()
                                .padding(horizontal = if (iosStyle) 16.dp else 12.dp, vertical = 4.dp),
                            colors = if (iosStyle) {
                                CardDefaults.defaultColors(color = LocalGlassColors.current.elevatedBackground)
                            } else {
                                CardDefaults.defaultColors()
                            },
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

                if (iosStyle) {
                    item {
                        IosGroup(title = t("文件", "Files")) {
                            IosRow(
                                title = t("救砖界面", "Rescue build"),
                                subtitle = if (state.rescueReady) "MiuiSystemUI.apk" else null,
                                onClick = { if (!blockIfUnverified()) onPickRescue() },
                                showTopSeparator = false,
                            )
                            IosRow(
                                title = t("待测界面", "Test build"),
                                subtitle = if (state.targetPath.isNotBlank()) {
                                    state.targetPath.substringAfterLast('/')
                                } else {
                                    null
                                },
                                onClick = { if (!blockIfUnverified()) onPickTarget() },
                            )
                            IosRow(
                                title = t("界面快照", "Interface snapshots"),
                                onClick = { if (!blockIfUnverified()) showSnapshots = true },
                            )
                            IosRow(
                                title = t("保存为挂载模块", "Save as mount module"),
                                onClick = { if (!blockIfUnverified()) onExportModule() },
                            )
                        }
                    }
                    val sysBuildIos = SystemVersion.build
                    item {
                        AnimatedVisibility(
                            visible = state.model.isNotBlank() || sysBuildIos.isNotBlank() || state.androidVer.isNotBlank(),
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically(),
                        ) {
                            IosGroup(title = t("设备", "Device")) {
                                val sysVerIos = sysBuildIos.ifBlank { state.androidVer }
                                AnimatedVisibility(
                                    visible = sysVerIos.isNotBlank(),
                                    enter = fadeIn() + expandVertically(),
                                    exit = fadeOut() + shrinkVertically(),
                                ) {
                                    IosValueRow(
                                        title = t("系统", "OS"),
                                        value = sysVerIos,
                                        showTopSeparator = false,
                                    )
                                }
                                AnimatedVisibility(
                                    visible = state.model.isNotBlank(),
                                    enter = fadeIn() + expandVertically(),
                                    exit = fadeOut() + shrinkVertically(),
                                ) {
                                    IosValueRow(title = t("机型", "Model"), value = state.model)
                                }
                                IosValueRow(
                                    title = t("音量键", "Volume keys"),
                                    value = when {
                                        UiConfigState.needsVolumeRecheck() -> t("校验已过时", "Outdated")
                                        state.volumeAssessed -> t("已校验完成", "Verified")
                                        else -> t("未校验", "Not verified")
                                    },
                                )
                            }
                        }
                    }
                } else {
                // ---- 文件 ----
                item { SmallTitle(t("文件", "Files")) }
                item {
                    SectionCard {
                        ArrowPreference(
                            title = t("救砖界面", "Rescue build"),
                            // 没选就传 null 而不是空串：空串仍占一行行高 标题会被顶偏
                            summary = if (state.rescueReady) "MiuiSystemUI.apk" else null,
                            onClick = { if (!blockIfUnverified()) onPickRescue() },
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
                            onClick = { if (!blockIfUnverified()) onPickTarget() },
                            enabled = !state.daemonRunning && !busy,
                            modifier = Modifier.locateHighlight(LocateTarget.HOME_TARGET),
                        )
                        // 快照：从底部拉起，记录当下这份 / 导出 / 设为救砖都在里面
                        ArrowPreference(
                            title = t("界面快照", "Interface snapshots"),
                            onClick = { if (!blockIfUnverified()) showSnapshots = true },
                        )
                        // 保存无日志的「挂载界面」正式包：给改完界面的人分发用
                        ArrowPreference(
                            title = t("保存为挂载模块", "Save as mount module"),
                            onClick = { if (!blockIfUnverified()) onExportModule() },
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
    }

    // 音量键没校验过：开测前拦一道 左右两个出口
    AppDialog(
        visible = showVolumeGate,
        title = if (volumeGateStale) t("音量键校验已过时", "Volume key check outdated")
        else t("未完成音量键校验", "Volume key check not done"),
        message = if (volumeGateStale)
            t("系统版本已变化，请重新校验音量键", "System version changed — verify the volume keys again")
        else null,
        onDismissRequest = { showVolumeGate = false },
        buttons = listOf(
            AppDialogButton(t("暂不前往", "Not now"), AppDialogRole.Cancel) { showVolumeGate = false },
            AppDialogButton(t("前往校验", "Check now")) {
                showVolumeGate = false
                onOpenVolumeCheck()
            },
        ),
    )

    // 开始前二次确认：确认完立刻把待测界面换进模块目录 不再等
    AppDialog(
        visible = showStartConfirm,
        title = t("开始测试", "Start test"),
        message = t("确认后立即替换界面", "The build is swapped in right after you confirm"),
        onDismissRequest = { showStartConfirm = false },
        buttons = listOf(
            AppDialogButton(t("取消", "Cancel"), AppDialogRole.Cancel) { showStartConfirm = false },
            AppDialogButton(t("继续", "Continue")) {
                // 确认这会儿配置也可能被清空：开跑前再核一次
                if (state.logDir.isBlank()) {
                    scope.launch {
                        if (UiFeedback.show(t("未指定日志目录，去设置里选一个", "No log directory set — choose one in Settings"), t("去设置", "Settings"))) {
                            Locate.request(LocateTarget.LOG_DIR)
                        }
                    }
                } else {
                    showStartConfirm = false
                    onStart()
                }
            },
        ),
    ) {
        Text(
            state.targetPath.substringAfterLast('/'),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.subtitle,
        )
    }

    SnapshotSheet(
        show = showSnapshots,
        kind = Snapshots.KIND_SYSTEMUI,
        onDismiss = { showSnapshots = false },
    )
}

/**
 * 系统界面页的锁定态：没有配套模块 / 作者不是 XKspeed 时显示。
 *
 * 版式照音量校验页的居中骨架：屏幕中上方一个大锁图标（带缓慢呼吸动画），
 * 底下写清锁定原因。底栏三页切换在 App 外层，锁这里不影响切到组件 / 设置页。
 */
@Composable
private fun SystemUiLockedPage(reason: String) {
    val uriHandler = LocalUriHandler.current
    val infinite = rememberInfiniteTransition(label = "sysUiLockBreath")
    // 轻微呼吸：96% ↔ 104%，2 秒一轮来回，只是"活着"的提示，不抢注意力
    val breath by infinite.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "sysUiLockScale",
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(pageBackgroundColor()),
    ) {
        AnimatedVisibility(
            visible = true,
            // align/offset 必须挂在 AnimatedVisibility 本身（BoxScope 内才生效）；
            // 放到 content 的 Column 上对齐的是内容自身，等于没对齐，图标会贴顶被裁掉
            modifier = Modifier.align(Alignment.Center).offset(y = (-48).dp),
            enter = fadeIn(tween(320)) + scaleIn(tween(320), initialScale = 0.92f),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    painter = symbolPainter(MiuixIcons.Symbol.Lock),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(96.dp)
                        .graphicsLayer {
                            scaleX = breath
                            scaleY = breath
                        },
                )
                Spacer(Modifier.height(24.dp))
                Text(
                    t("界面已锁定", "Interface locked"),
                    color = MiuixTheme.colorScheme.onSurface,
                    style = MiuixTheme.textStyles.title2,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    reason,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.subtitle,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    t("访问官网了解更多", "Visit our website"),
                    color = MiuixTheme.colorScheme.primary,
                    style = MiuixTheme.textStyles.subtitle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.clickable {
                        runCatching { uriHandler.openUri("https://xkspeed.github.io/HyperMount/") }
                    },
                )
            }
        }
    }
}

/** 顶栏胶囊左侧「强制重启系统界面」键的状态 */
private enum class KillPillState { Idle, Vanishing, Armed, Firing, Resetting }

/** 顶栏胶囊：口径与快照页标题栏一致，46dp 高、单格 46dp（25dp 图标） */
private val PILL_HEIGHT = 46.dp
private val PILL_WIDTH = 92.dp

/** 胶囊内图标边长，同快照页标题栏 HEADER_ICON */
private val PILL_ICON = 25.dp

/**
 * 系统界面页右上角胶囊：左「强制重启系统界面」，右「配置」
 *
 * 重启键走两段式确认，避免误触把正在用的界面打断：
 * 点击 → 图标模糊 + 淡出 + 向中心缩小；透明度降到 30% 时勾从中心反向放大出现；
 * 勾完全出现后再点一下才真正 killall com.android.systemui；
 * 勾出现后 3 秒内没有任何点击，则动画退回原图标。
 */
@Composable
private fun SystemUiKillPill(
    backdrop: Backdrop,
    glassAlpha: () -> Float,
    rootOk: Boolean?,
    /** 模块校验未通过时拦下操作并提示；返回 true 表示已拦下 */
    guard: () -> Boolean,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    var state by remember { mutableStateOf(KillPillState.Idle) }

    val iconAlpha = remember { Animatable(1f) }
    val iconScale = remember { Animatable(1f) }
    val iconBlur = remember { Animatable(0f) }
    val checkAlpha = remember { Animatable(0f) }
    val checkScale = remember { Animatable(0.45f) }
    var armJob by remember { mutableStateOf<Job?>(null) }

    val tint = if (isInDarkTheme()) Color.White.copy(alpha = 0.86f) else Color.Black.copy(alpha = 0.86f)

    /** 勾退回、原图标复原 */
    fun resetToIdle() {
        if (state == KillPillState.Idle || state == KillPillState.Resetting) return
        armJob?.cancel()
        armJob = null
        state = KillPillState.Resetting
        scope.launch {
            launch { checkScale.animateTo(0.45f, tween(150, easing = FastOutSlowInEasing)) }
            checkAlpha.animateTo(0f, tween(130))
            launch { iconScale.animateTo(1f, tween(250, easing = FastOutSlowInEasing)) }
            launch { iconBlur.animateTo(0f, tween(250, easing = FastOutSlowInEasing)) }
            iconAlpha.animateTo(1f, tween(230, easing = FastOutSlowInEasing))
            state = KillPillState.Idle
        }
    }

    fun onKillTap() {
        if (guard()) return
        when (state) {
            KillPillState.Idle -> {
                if (rootOk != true) {
                    toast(context, t("还没拿到 root 权限", "Root access not granted yet"))
                    return
                }
                state = KillPillState.Vanishing
                scope.launch {
                    launch { iconScale.animateTo(0.55f, tween(220, easing = FastOutSlowInEasing)) }
                    launch { iconBlur.animateTo(9f, tween(220, easing = FastOutSlowInEasing)) }
                    // 先淡到 30%：这一刻勾开始从中心反向出现
                    iconAlpha.animateTo(0.3f, tween(150, easing = LinearEasing))
                    launch { iconAlpha.animateTo(0f, tween(110)) }
                    launch { iconBlur.animateTo(11f, tween(110)) }
                    launch { checkScale.animateTo(1f, tween(240, easing = FastOutSlowInEasing)) }
                    checkAlpha.animateTo(1f, tween(190))
                    // 勾完全出现后才接受点击
                    state = KillPillState.Armed
                    armJob = launch {
                        delay(3000)
                        if (state == KillPillState.Armed) resetToIdle()
                    }
                }
            }
            KillPillState.Armed -> {
                armJob?.cancel()
                armJob = null
                state = KillPillState.Firing
                scope.launch {
                    // 按下反馈：勾轻弹一下
                    launch { checkScale.animateTo(1.12f, tween(90)) }
                    withContext(Dispatchers.IO) {
                        Root.exec("killall com.android.systemui 2>/dev/null")
                    }
                    delay(620)
                    resetToIdle()
                }
            }
            else -> Unit
        }
    }

    // 整块胶囊当一颗按钮（与快照页标题栏右上角那颗同一套）：
    // 按压 = 整条一起压下去 + 弥散高光跟手，松手按落点分到左右两格
    val widthNow = rememberUpdatedState(PILL_WIDTH)
    val tapState = rememberUpdatedState<(Offset) -> Unit>({ pos ->
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        val halfPx = with(density) { widthNow.value.toPx() } / 2f
        if (pos.x < halfPx) {
            onKillTap()
        } else if (!guard()) {
            onOpenSettings()
        }
    })
    val pillPress = remember(scope) {
        InteractiveHighlight(
            animationScope = scope,
            onTapAt = { pos -> tapState.value(pos) },
            glowAlpha = glassAlpha,
            consumeDrag = true,
        )
    }

    LiquidGlassPill(
        backdrop = backdrop,
        height = PILL_HEIGHT,
        glassAlpha = glassAlpha,
        // 与左上角返回键对称：Row 已留 6dp，这里再补 10dp
        modifier = Modifier
            .padding(end = 10.dp)
            .width(PILL_WIDTH)
            // 按压变换作用在整块胶囊上，口径与快照页标题栏一致：+6dp 当量、朝手指方向微倾 5%
            .graphicsLayer {
                val p = pillPress.pressProgress
                if (p > 0f) {
                    val scale = 1f + 6f.dp.toPx() / PILL_HEIGHT.toPx() * p
                    scaleX = scale
                    scaleY = scale
                    val press = pillPress.offset
                    translationX = size.minDimension * 0.05f * press.x / size.maxDimension
                    translationY = size.minDimension * 0.05f * press.y / size.maxDimension
                }
            },
    ) {
        // 高光单独垫在最底层：没有指针输入，不会阻断命中
        Box(Modifier.matchParentSize().then(pillPress.modifier))

        Row(Modifier.fillMaxSize()) {
            // 左格：重启 / 勾（只画图标，点击交给整块手势层按落点分发）
            Box(
                Modifier.weight(1f).fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = RebootIcon,
                    contentDescription = t("强制重启系统界面", "Force restart System UI"),
                    tint = tint,
                    modifier = Modifier
                        .size(PILL_ICON)
                        .graphicsLayer {
                            alpha = iconAlpha.value
                            scaleX = iconScale.value
                            scaleY = iconScale.value
                        }
                        .blur(iconBlur.value.dp, BlurredEdgeTreatment.Unbounded),
                )
                Icon(
                    painter = symbolPainter(MiuixIcons.Symbol.Ok),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier
                        .size(PILL_ICON)
                        .graphicsLayer {
                            alpha = checkAlpha.value
                            scaleX = checkScale.value
                            scaleY = checkScale.value
                        },
                )
            }
            // 右格：设置
            Box(
                Modifier.weight(1f).fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = symbolPainter(MiuixIcons.Symbol.Settings),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(PILL_ICON),
                )
            }
        }

        // 手势层必须是 content 的最后一个子项：命中测试从最上层往下，
        // 放图标下面会被它们拦住；clickable 只消费 down，点击由 onTapAt 承接
        Box(
            Modifier
                .matchParentSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = {},
                )
                .then(pillPress.gestureModifier),
        )
    }
}

private object HomeUiState {
    var logLines by mutableStateOf<List<String>>(emptyList())
    var hasRun by mutableStateOf(false)
}

private fun toast(context: Context, msg: String) {
    if (msg.isNotBlank()) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
}
