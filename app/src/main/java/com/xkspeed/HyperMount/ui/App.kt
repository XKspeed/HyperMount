package com.xkspeed.HyperMount.ui

import android.app.Activity
import android.net.Uri
import android.widget.Toast
import java.io.File
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xkspeed.HyperMount.MainActivity
import com.xkspeed.HyperMount.R
import com.xkspeed.HyperMount.core.AppLog
import com.xkspeed.HyperMount.core.ConfigBus
import com.xkspeed.HyperMount.core.DaemonService
import com.xkspeed.HyperMount.core.DownloadCache
import com.xkspeed.HyperMount.core.Downloader
import com.xkspeed.HyperMount.core.Installer
import com.xkspeed.HyperMount.core.Module
import com.xkspeed.HyperMount.core.ModuleExport
import com.xkspeed.HyperMount.core.ModuleState
import com.xkspeed.HyperMount.core.ApkStore
import com.xkspeed.HyperMount.core.LogConfig
import com.xkspeed.HyperMount.core.Logcat
import com.xkspeed.HyperMount.core.Root
import com.xkspeed.HyperMount.core.Update
import com.xkspeed.HyperMount.core.UpdateChannel
import com.xkspeed.HyperMount.core.UpdateInfo
import com.xkspeed.HyperMount.i18n.AppLang
import com.xkspeed.HyperMount.i18n.t
import com.kyant.backdrop.backdrops.layerBackdrop as kyantLayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop as kyantRememberLayerBackdrop
import com.xkspeed.HyperMount.ui.component.glass.GlassBottomNav
import com.xkspeed.HyperMount.ui.component.glass.GlassNavItem
import com.xkspeed.HyperMount.ui.component.glass.StandardBottomNav
import com.xkspeed.HyperMount.ui.component.glass.StandardBottomNavHeight
import com.xkspeed.HyperMount.ui.components.MiuixDialog
import com.xkspeed.HyperMount.ui.component.glass.bottomBarTopOffset
import com.xkspeed.HyperMount.ui.components.BottomActionBarGap
import com.xkspeed.HyperMount.ui.components.BottomActionCardHeight
import com.xkspeed.HyperMount.ui.component.glass.trackBottomBarTop
import com.xkspeed.HyperMount.ui.util.LocalIsWideScreen
import com.xkspeed.HyperMount.ui.util.pageBackgroundColor
import com.xkspeed.HyperMount.ui.util.rememberBlurBackdrop
import com.xkspeed.HyperMount.ui.util.shouldShowSplitPane
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import com.xkspeed.HyperMount.ui.util.stableNavigationBarHeight
import com.xkspeed.HyperMount.ui.util.stableNavigationBarsPadding
import com.xkspeed.HyperMount.ui.util.g2Shape

@Serializable
sealed interface Route : NavKey {
    @Serializable
    data object Main : Route

    @Serializable
    data object UiSettings : Route

    /** 界面设置：界面页右上角齿轮进入 常驻救砖 + 救砖逻辑 */
    @Serializable
    data object InterfaceSettings : Route

    /** 配置：主页右上角三点进入 目标包名 / 抓取时长 / 日志大小判定 */
    @Serializable
    data object Config : Route

    @Serializable
    data object VolumeCheck : Route

    @Serializable
    data object Debug : Route

    @Serializable
    data object AppLogs : Route

    @Serializable
    data object Cache : Route

    @Serializable
    data object ThirdPartyLicenses : Route

    /** 移植参考：玻璃组件与图标的上游出处 */
    @Serializable
    data object PortingReference : Route

    /** MCP 服务：给 AI 客户端传 apk / 跑测试 / 取日志 */
    @Serializable
    data object Mcp : Route

    @Serializable
    data object About : Route

    /** 向作者捐赠：收款码 + 说明 */
    @Serializable
    data object Donate : Route
}

/** 底栏三页 默认停在中间的主页 */
private const val HOME_PAGE = 1

/** 组件页里被拦下的系统界面本体 */
private enum class SysUiBlock { Target }

@Composable
fun App() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 首次启动先走引导：欢迎 / 权限 / 协议 / 基础设置 / 音量键 / 完毕
    // 校验收在这里做 装完模块第一次打开就能确认按键读得到
    // 引导页自己带版本号（ONBOARD_VERSION）：内容改了就把版本 +1 老用户重开也会进来
    val onboardFresh = UiConfigState.onboardVersion != ONBOARD_VERSION
    var onboarded by remember {
        mutableStateOf(UiConfigState.onboarded && !onboardFresh)
    }
    // 系统版本变了（升级/刷机）：旧校验里的 /dev/input/eventN 不一定还在
    // 启动就直接把校验面板拉起来 同时把模块侧的 VOLUME_CHECK_ASSESS 归零
    // 引导版本变了就先完整走一遍 别从音量页半路开始
    var volumeStale by remember {
        mutableStateOf(
            UiConfigState.onboarded && !onboardFresh && UiConfigState.needsVolumeRecheck()
        )
    }
    // 调试页的「进入 OOBE」：只影响本轮显示 不改 onboarded 标记
    var showOnboarding by remember { mutableStateOf(false) }
    if (!onboarded || volumeStale || showOnboarding) {
        OobePage(
            startAtVolume = volumeStale,
            forceVolume = volumeStale,
            onCancel = if (showOnboarding) ({ showOnboarding = false }) else null,
            onDone = {
                UiConfigState.onboarded = true
                UiConfigState.onboardVersion = ONBOARD_VERSION
                UiConfigState.save(context)
                onboarded = true
                // 跳过也算本次已提醒过 下次启动版本仍不一致会再拉起
                volumeStale = false
                showOnboarding = false
            },
        )
        return
    }

    // 返回（含预测性返回手势）由 NavDisplay 内部统一处理 这里不再注册 handler：
    // 两层 handler 会互相抢事件 反而让手势失效
    val backStack = rememberNavBackStack<Route>(Route.Main)

    // 连点两下同一个入口会往栈里塞两条一模一样的路由
    // NavDisplay 随即抛 Duplicate contentKey 整个界面崩掉 这里拦住
    fun push(route: Route) {
        if (backStack.lastOrNull() != route) backStack.add(route)
    }

    // 守护通知点进来：直接翻到应用日志 用户能看到这一轮为什么救砖
    LaunchedEffect(Unit) {
        val act = context as? Activity
        if (act?.intent?.getBooleanExtra(MainActivity.EXTRA_OPEN_LOGS, false) == true) {
            act.intent.removeExtra(MainActivity.EXTRA_OPEN_LOGS)
            push(Route.AppLogs)
        }
        MainActivity.openLogs.collect { push(Route.AppLogs) }
    }
    var state by remember { mutableStateOf(ModuleState()) }
    // 乐观更新：改配置时界面先走一步，写盘在后台跑
    // 1 秒后回读 settings.conf，实际值对不上就把界面拉回去
    var pendingConf by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val uiState = remember(state, pendingConf) {
        pendingConf.entries.fold(state) { acc, e -> acc.withConf(e.key, e.value) }
    }
    // settings.conf 的写入不能并发：连点几下会同时跑好几条 sed 互相踩。
    // 回读也要认人 —— 每次写入带一个序号，只有「我还是这个 key 的最新一次」才收尾，
    // 否则先前那次的回读会把后一次刚点的值连同 pending 一起冲掉（表现就是闪回旧值）。
    val confWriteLock = remember { Mutex() }
    val confSeq = remember { mutableMapOf<String, Int>() }

    fun nextConfSeq(key: String): Int {
        val n = (confSeq[key] ?: 0) + 1
        confSeq[key] = n
        return n
    }
    var rootOk by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(false) }
    var busyTitle by remember { mutableStateOf<String?>(null) }
    var busySub by remember { mutableStateOf("") }
    var showRootDialog by remember { mutableStateOf(false) }
    // 保存为挂载模块：表单 5 个字段，缺省对齐上传的挂载包模板
    var showExportDialog by remember { mutableStateOf(false) }
    var expName by remember { mutableStateOf("系统模块挂载") }
    var expVersion by remember { mutableStateOf("v1") }
    var expVersionCode by remember { mutableStateOf("2") }
    var expAuthor by remember { mutableStateOf("XKspeed") }
    var expDesc by remember { mutableStateOf("挂载系统界面，做好黑屏救砖措施。") }
    // 保存为挂载模块：是否把当前模块的 system.prop（机型/指纹/DPI 覆盖）一起打进产物
    var expSysProp by remember { mutableStateOf(false) }
    var crashText by remember { mutableStateOf<String?>(null) }
    // 记录当前弹窗对应的是哪份崩溃文件 关闭时用来标记「已看过」
    var crashFile by remember { mutableStateOf<File?>(null) }

    // 应用页选到了系统界面本体：拦下来并引导去系统界面页
    // 待测 apk 会被 pm install 进系统 系统界面本体必须挡
    var sysUiBlock by remember { mutableStateOf<SysUiBlock?>(null) }
    // 救砖包已经写进私有目录但还没确认：取消时删掉新包 旧配置原样不动
    // 让底栏跳到指定页（-1 表示无）
    var jumpTab by remember { mutableIntStateOf(-1) }

    // 更新：先垫上次查到的结果 再后台查一次
    // 缓存这一步很关键：查到更新后断网、或者用户重启了应用，提示不能凭空消失
    // 本地已下好的包（sha256 核对通过）：参与更新判定，下过没装就不再提示
    var appReady by remember { mutableStateOf<DownloadCache.Record?>(null) }
    var moduleReady by remember { mutableStateOf<DownloadCache.Record?>(null) }

    // 两个来源各有一份缓存 进页面时先按当前来源垫上 切来源时再换
    val cachedInfo = remember { Update.cached(UiConfigState.updateChannel) }
    var latest by remember(cachedInfo, appReady) {
        mutableStateOf(cachedInfo?.takeIf { Update.isNewer(it, UiConfigState.updateChannel) && appReady == null })
    }
    // 清单原样留着：模块版本要等 state 读回来才比得了 判定放在渲染时做
    // （检查更新可能比首屏状态先回来 那时 state 还是空的）
    var manifest by remember { mutableStateOf(cachedInfo) }
    // 本地模块版本：state 还没拉回来时先用 module.prop 顶上
    var moduleVer by remember { mutableStateOf("" to 0) }
    var checkingUpdate by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current

    // root 读到的 state 优先；还没读到就用 propVersion 那次的结果
    val localModuleName = state.version.ifBlank { moduleVer.first }
    val localModuleCode = state.versionCode.toIntOrNull()?.takeIf { it > 0 } ?: moduleVer.second
    // 有模块新版时这里才非空 与 latest（App 新版）各自独立
    // 本地模块版本读不到（没装模块 / 还没授 root）时不判定 免得在不知道装了什么的情况下弹提示
    val moduleLatest = remember(manifest, localModuleName, localModuleCode, moduleReady) {
        val hasLocal = localModuleName.isNotBlank() || localModuleCode > 0
        if (hasLocal && Update.isModuleNewer(manifest, localModuleCode, localModuleName) && moduleReady == null) {
            manifest
        } else {
            null
        }
    }

    /** App 更新卡当前形态：下载与安装全程都在这张卡里原地切换 */
    var appStage by remember { mutableStateOf<UpdateStage>(UpdateStage.Idle) }
    /** 模块卡当前形态 */
    var moduleStage by remember { mutableStateOf<UpdateStage>(UpdateStage.Idle) }

    /** 模块包下载完后弹「打开方式」chooser，让用户自己挑 MT 管理器之类去刷 */
    /**
     * 打开下好的模块包。
     *
     * 装了 KSU 系管理器就直接把 zip 交给它进安装确认；Magisk 没有 zip 的 VIEW
     * 入口（拉起来只到首页），仍走「选择打开方式」让用户自己在管理器里选。
     *
     * [src] 是 App 私有目录里那份原件：KSU 只认 content://，公共目录那份 App 读不到。
     */
    fun openModuleZip(path: String, src: File? = null) {
        val reached = src != null && Installer.openKsuInstaller(context, src)
        moduleStage = UpdateStage.Saved(path)
        if (!reached) {
            val ok = Installer.openWith(context, path)
            if (!ok) toast(context, t("没有能打开 zip 的应用 包在 $path", "No app can open the zip — saved at $path"))
        }
    }

    /**
     * 启动时用 sha256 核对本地有没有下好没装的包。
     * 清单里的摘要和登记的摘要一致、且文件还在，才算「这一版已经下过」：
     * 不提示更新、卡片恢复成安装/打开态。真出了新版（摘要变了）照常提示。
     */
    fun refreshDownloaded(info: UpdateInfo?) {
        scope.launch {
            appReady = DownloadCache.verified(context, DownloadCache.appRecord(context), info?.sha256.orEmpty())
            moduleReady = DownloadCache.verified(context, DownloadCache.moduleRecord(context), info?.moduleSha256.orEmpty())
            appReady?.let { appStage = UpdateStage.ReadyToInstall(it.path) }
            moduleReady?.let { moduleStage = UpdateStage.Saved(it.path) }
        }
    }

    /**
     * 下好之后直接交给系统安装器（不再 root 静默安装）。
     *
     * `pm install` 在部分机型上装不上，用户点更新还得再手动点一次安装器；
     * 干脆一步到位。拉起失败也停在安装卡上，点卡片能再试。
     */
    fun openInstaller(path: String) {
        val ok = Installer.openInstaller(context, path)
        appStage = UpdateStage.ReadyToInstall(path)
        if (!ok) toast(context, t("打不开安装器 到 $path 手动安装", "Can't open the installer — install manually from $path"))
    }

    /**
     * 下载 App 更新包：按清单来源单流下载 → 校验 → root 搬到公共目录 → 拉起系统安装器。
     *
     * 卡片形态全程跟着走，不再单独弹进度框。
     */
    fun downloadApp() {
        val cur = appStage
        if (cur is UpdateStage.Downloading || cur is UpdateStage.Probing) return
        val info = latest ?: return
        val sources = Update.apkSources(info)
        scope.launch {
            // 主源已由清单来源确定，这里只是占位，随即进入进度态
            appStage = UpdateStage.Probing(0, 1)
            // 文件名直接用 GitHub 上的附件名（HyperMount-1.6.0.apk）
            // 与模块 zip 同一套规则：下到公共目录后一眼认得出是哪个包、哪个版本。
            // 清单里的 url 始终指向 GitHub，镜像只换前缀不换尾段。
            // 内测资产名固定（HyperMount-internal.apk），同名覆盖时安装器可能拿到
            // 上一版的文件，装完还是旧包；带上构建号，每版落到不同名字。
            val base = info.url.substringAfterLast('/').substringBefore('?')
                .takeIf { it.endsWith(".apk", ignoreCase = true) }
                ?: "HyperMount-${Update.label(info)}.apk"
            val buildTag = info.buildId.trim()
            val name = if (buildTag.isBlank()) base
            else base.removeSuffix(".apk") + "-b" + buildTag + ".apk"
            val tmp = File(Installer.stagingDir(context), name)
            val result = runCatching {
                Downloader.fetch(
                    candidates = sources,
                    dest = tmp,
                    sha256 = info.sha256,
                    onProbe = { done, total -> appStage = UpdateStage.Probing(done, total) },
                ) { done, total ->
                    if (total > 0) {
                        val p = (done.toFloat() / total).coerceIn(0f, 1f)
                        scope.launch {
                            // 第一次进度回调要把卡片从「查询镜像」切到进度态；
                            // 之后分段回调不保证顺序 进度只许涨 不许回退
                            val now = appStage
                            if (now !is UpdateStage.Downloading || p > now.progress) {
                                appStage = UpdateStage.Downloading(p)
                            }
                        }
                    }
                }
            }
            if (result.isFailure) {
                val why = result.exceptionOrNull()?.message ?: t("网络异常", "Network error")
                appStage = UpdateStage.Failed(why)
                // 卡片上不写失败原因了 用 toast 交代一句
                AppLog.i("更新", "更新包下载失败 ${why.take(50)}")
                toast(context, t("更新包下载失败 ${why.take(50)}", "Update download failed: ${why.take(50)}"))
                return@launch
            }
            appStage = UpdateStage.Downloading(1f)
            // 下到的必须就是清单声明的那个包：镜像、固定名资产都可能还挂着上一版
            val archive = runCatching {
                context.packageManager.getPackageArchiveInfo(
                    tmp.absolutePath,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0L),
                )
            }.getOrNull()
            if (archive == null || archive.packageName != context.packageName ||
                (info.versionCode > 0 && archive.longVersionCode != info.versionCode.toLong())
            ) {
                tmp.delete()
                appStage = UpdateStage.Failed(
                    t("下载到的包与清单不一致", "The downloaded build doesn't match the manifest"),
                )
                AppLog.i(
                    "更新",
                    "包校验不通过 pkg=${archive?.packageName} code=${archive?.longVersionCode} " +
                        "期望 ${context.packageName}(${info.versionCode})",
                )
                toast(
                    context,
                    t("下载到的包与清单不一致 请重试", "The downloaded build doesn't match the manifest — try again"),
                )
                return@launch
            }
            // 上一版那份先删：公共目录里躺着两个包，用户很容易刷错
            val oldPath = DownloadCache.appRecord(context)?.path
            val path = Installer.publish(tmp, name, oldPath)
            if (path == null) {
                appStage = UpdateStage.Failed(t("无法写入 /sdcard/Download", "Can't write to /sdcard/Download"))
                toast(context, t("更新包存不进 /sdcard/Download", "Couldn't save the update to /sdcard/Download"))
                return@launch
            }
            runCatching { tmp.delete() }
            // 登记这份包：启动时按 sha256 核对，下过没装就不再提示更新
            DownloadCache.recordApp(context, info.sha256, path, info.buildTime.toString())
            appReady = DownloadCache.Record(info.sha256.trim(), path, info.buildTime.toString())
            openInstaller(path)
        }
    }

    /**
     * 模块只给下载，不代装。
     *
     * 刷模块要重启手机、要用户在 Root 管理器里确认，App 这边直接装上去风险太大；
     * 下到公共目录交给用户自己刷就够了。
     */
    fun downloadModule() {
        if (moduleStage is UpdateStage.Downloading || moduleStage is UpdateStage.Probing) return
        val info = manifest ?: return
        val sources = Update.moduleSources(info)
        if (sources.isEmpty()) {
            // 老清单没给模块直链：退回 Release 页
            runCatching { uriHandler.openUri(Update.downloadUrl("")) }
            return
        }
        scope.launch {
            moduleStage = UpdateStage.Probing(0, 1)
            // 文件名直接用 GitHub 上的附件名（SystemUI_mount_1.6.0.zip）：
            // 下到公共目录后，用户在文件管理器里一眼认得出是哪个包、哪个版本。
            // 主地址跟着清单来源走，失败才换另一个域名，清单里 moduleUrl 始终是 GitHub 那条。
            // 内测资产名同样固定，带构建号避免同名旧包被当成新版刷进去
            val base = info.moduleUrl.substringAfterLast('/').substringBefore('?')
                .takeIf { it.endsWith(".zip", ignoreCase = true) }
                ?: "SystemUI_mount_${Update.moduleLabel(info)}.zip"
            val buildTag = info.buildId.trim()
            val name = if (buildTag.isBlank()) base
            else base.removeSuffix(".zip") + "-b" + buildTag + ".zip"
            val tmp = File(Installer.stagingDir(context), name)
            val result = runCatching {
                Downloader.fetch(
                    candidates = sources,
                    dest = tmp,
                    sha256 = info.moduleSha256,
                    onProbe = { done, total -> moduleStage = UpdateStage.Probing(done, total) },
                ) { done, total ->
                    if (total > 0) {
                        val p = (done.toFloat() / total).coerceIn(0f, 1f)
                        scope.launch {
                            val now = moduleStage
                            if (now !is UpdateStage.Downloading || p > now.progress) {
                                moduleStage = UpdateStage.Downloading(p)
                            }
                        }
                    }
                }
            }
            if (result.isFailure) {
                val why = result.exceptionOrNull()?.message ?: t("网络异常", "Network error")
                moduleStage = UpdateStage.Failed(why)
                AppLog.i("更新", "模块包下载失败 ${why.take(50)}")
                toast(context, t("模块包下载失败 ${why.take(50)}", "Module download failed: ${why.take(50)}"))
                return@launch
            }
            moduleStage = UpdateStage.Downloading(1f)
            val path = Installer.publish(tmp, name, DownloadCache.moduleRecord(context)?.path)
                ?: tmp.absolutePath
            moduleStage = UpdateStage.Saved(path)
            // 登记这份包：启动时按 sha256 核对，下过没刷就不再提示更新
            DownloadCache.recordModule(context, info.moduleSha256, path, info.moduleVersionName)
            moduleReady = DownloadCache.Record(info.moduleSha256.trim(), path, info.moduleVersionName)
            AppLog.i("更新", "模块已保存到 ${java.io.File(path).name}")
            openModuleZip(path, tmp)
        }
    }

    fun checkUpdate(manual: Boolean) {
        if (checkingUpdate) return
        val channel = UiConfigState.updateChannel
        scope.launch {
            checkingUpdate = true
            // 多镜像轮询 给足时间（内部每条 3.5s 就放弃 不会死等）
            // 手动检查时 API 排最前：镜像站整片挂掉也能查到（启动那次不打 免得吃光匿名配额）
            val info = Update.check(channel, preferApi = manual)
            checkingUpdate = false
            if (info == null) {
                // 超时/断网：手动点才提示 启动那次安静失败
                // 缓存不清空：上次查到的更新继续挂在页面上 只是说明是上一次的结果
                if (manual) {
                    toast(
                        context,
                        when {
                            // 内测清单是内测工作流构建时才写的 没有就是还没发过内测包
                            channel == UpdateChannel.INTERNAL -> t("内测通道暂时没有可用的包", "No internal beta package available yet")
                            manifest != null -> t("网络不通 显示上次查到的结果", "No network — showing the last known result")
                            else -> t("检查更新失败 网络不通", "Update check failed — no network")
                        },
                    )
                }
                return@launch
            }
            manifest = info
            // 状态还没读回来时自己读一眼 module.prop 否则模块判定会漏
            if (rootOk == true && state.version.isBlank() && moduleVer.first.isBlank()) {
                moduleVer = runCatching { Module.propVersion() }.getOrElse { "" to 0 }
            }
            val name = state.version.ifBlank { moduleVer.first }
            val code = state.versionCode.toIntOrNull()?.takeIf { it > 0 } ?: moduleVer.second
            // 先按 sha256 核对本地有没有下好没装的包：有就把这一版从更新提示里挡掉
            appReady = DownloadCache.verified(context, DownloadCache.appRecord(context), info.sha256)
            moduleReady = DownloadCache.verified(context, DownloadCache.moduleRecord(context), info.moduleSha256)
            appReady?.let { appStage = UpdateStage.ReadyToInstall(it.path) }
            moduleReady?.let { moduleStage = UpdateStage.Saved(it.path) }

            val appNew = Update.isNewer(info, channel) && appReady == null
            // 本地模块版本读不到就不判 与界面那边同一个口径
            // 模块挂在 Release 里 与更新来源无关：内测通道下 info 里的模块信息
            // 是 Update 从正式清单补过来的 所以这里不再按渠道跳过
            val hasLocalModule = name.isNotBlank() || code > 0
            val moduleNew = hasLocalModule && Update.isModuleNewer(info, code, name) && moduleReady == null
            latest = if (appNew) info else null

            // App 和模块一起报：两个都有新版就一条 toast 说完 不连着弹两次
            val parts = buildList {
                // 内测包版本号可能跟手上这份一样 提示里先写「内测版」免得用户以为是重复弹窗
                if (appNew) {
                    add(
                        if (channel == UpdateChannel.INTERNAL) t("内测版 v${Update.label(info)}", "Internal beta v${Update.label(info)}")
                        else "App v${Update.label(info)}",
                    )
                }
                if (moduleNew) add(t("模块 v${Update.moduleLabel(info)}", "Module v${Update.moduleLabel(info)}"))
            }
            if (parts.isNotEmpty()) {
                AppLog.i("更新", "发现更新 ${parts.joinToString(" · ")}")
                toast(context, t("发现 ${parts.joinToString(" · ")} 更新", "Update available: ${parts.joinToString(" · ")}"))
            } else if (manual) {
                toast(
                    context,
                    buildString {
                        append(t("已是最新 App v${Update.currentName}", "Already up to date: App v${Update.currentName}"))
                        if (name.isNotBlank()) append(t(" · 模块 v$name", " · Module v$name"))
                    },
                )
            }
        }
    }

    // 抓取配置存在 App 自己这边 进界面先读一次
    LaunchedEffect(Unit) {
        LogConfig.load(context)
        // 救砖只认私有目录里的副本：旧配置指向外部原文件的在这里迁进来，
        // 副本被清掉的直接作废，免得真崩了才发现包不在了
        withContext(Dispatchers.IO) { ApkStore.ensureRescue(context) }
    }

    // 启动查一次；换了更新来源也重查一次
    // 第一次安静失败 之后（切来源）手动跑 该提示就提示
    var firstCheck by remember { mutableStateOf(true) }
    LaunchedEffect(UiConfigState.updateChannel) {
        val manual = !firstCheck
        firstCheck = false
        // 换来源先把另一份缓存垫上 免得切过去还挂着上一个来源的提示
        val cachedOfChannel = Update.cached(UiConfigState.updateChannel)
        manifest = cachedOfChannel
        latest = cachedOfChannel?.takeIf { Update.isNewer(it, UiConfigState.updateChannel) }
        // 不管自动检查开不开，都先核对本地下好没装的包：去重 + 恢复卡片可打开态
        refreshDownloaded(cachedOfChannel)
        if (manual || UiConfigState.autoCheckUpdate) checkUpdate(manual = manual)
    }

    // 关闭启动崩溃弹窗：标记这份崩溃已展示过 下次启动不再弹（只提醒一次）
    fun dismissCrash() {
        crashText = null
        val f = crashFile
        crashFile = null
        if (f != null) AppLog.markCrashShown(f)
    }

    // 启动时先看上次有没有崩：把堆栈直接摊给用户看
    // 不用去抓 logcat（没 root 抓不到） 同一份崩溃只弹一次
    LaunchedEffect(Unit) {
        val file = AppLog.pendingCrash()
        if (file != null) {
            // 崩溃堆栈可能很长，读文件放到 IO 线程，别卡住启动后的首帧
            crashText = withContext(Dispatchers.IO) { file.readText() }
            AppLog.d("启动", "检测到上次崩溃记录 长度 ${crashText?.length ?: 0}")
            crashFile = file
        } else {
            // 能走到这里说明这次启动没崩（或崩溃已展示过） 清掉连续计数
            AppLog.markAlive()
        }
    }

    // 启动时拿不到 root 就直接提示 别让用户点进一堆"操作失败"
    LaunchedEffect(rootOk) {
        if (rootOk == false) showRootDialog = true
    }

    suspend fun refresh() {
        state = Module.readState()
    }

    /**
     * 写一项配置：先把新值盖到界面，后台写模块，1 秒后回读校准。
     *
     * 用户点一下开关就该立刻看到它动了，而不是等 root shell 跑完；
     * 写失败或模块没吃进去时，用回读到的真实值把界面还原，只往错误日志里记一笔。
     */
    fun writeConf(key: String, value: String) {
        pendingConf = pendingConf + (key to value)
        val seq = nextConfSeq(key)
        scope.launch {
            AppLog.d("配置", "写入 $key=$value")
            val ok = confWriteLock.withLock { Module.setConf(key, value) }
            // 留出落盘时间：sed 刚写完立刻 cat 偶尔还能读到旧内容
            delay(1000)
            // 这一秒里又点过别的值：这次的回读作废 收尾交给最后一次
            if (confSeq[key] != seq) return@launch
            // 只回读 settings.conf：写的就是这一个文件 不必再拉一遍完整状态
            // 读不出来（文件丢了 / root 掉了）才退回全量读
            val conf = runCatching { Module.readConf() }.getOrNull()?.takeIf { it.isNotEmpty() }
            val fresh = if (conf != null) state.mergeConf(conf) else null
            val patched = fresh ?: runCatching { Module.readState() }.getOrNull()
            if (patched != null) state = patched
            pendingConf = pendingConf - key
            val base = patched ?: state
            val expected = base.withConf(key, value).confValue(key)
            val actual = base.confValue(key)
            if (!ok || expected != actual) {
                // 界面已经按回读值还原了 不再弹 toast 打扰 只留一条错误日志
                AppLog.e(
                    "配置",
                    "写入失败 已按实际配置显示 $key 期望=$expected 实际=$actual ok=$ok",
                )
            }
        }
    }

    // 首次进入：先要 root 再读状态
    LaunchedEffect(Unit) {
        rootOk = Root.available()
        if (rootOk == true) runCatching { refresh() }
    }

    // 后台改过配置（MCP 换待测包）：重新读一次 界面上的待测界面跟着变
    LaunchedEffect(ConfigBus.tick) {
        if (ConfigBus.tick > 0) runCatching { refresh() }
    }

    // 升级上来的老用户：模块里已经是校验过的状态 但没有版本记录
    // 补记当前版本 不然这次系统版本变化永远检测不到
    LaunchedEffect(state.volumeAssessed) {
        if (state.volumeAssessed && UiConfigState.volCheckedVersion.isBlank()) {
            UiConfigState.markVolumeChecked(context)
        }
    }

    // 守护运行中定时刷新（PID / 救砖次数会变）
    // 只在界面可见时轮询：退到后台就停。通知那边有前台服务自己刷
    // 这里一次 refresh 要拉好几个进程 挂在后台纯属白烧电
    val appLifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state.daemonRunning, appLifecycle) {
        if (!state.daemonRunning) return@LaunchedEffect
        appLifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(2000)
                runCatching { refresh() }
            }
        }
    }

    // 守护状态与前台服务保持一致：运行就挂服务 停了就撤 避免进程被冻结
    // 测试停了不代表守护停了：全局常驻守护是独立脚本 要再问一次
    LaunchedEffect(state.daemonRunning) {
        val active = state.daemonRunning ||
            runCatching { Module.daemonStatus().active }.getOrDefault(false)
        if (active) DaemonService.start(context) else DaemonService.stop(context)
    }

    // 选文件：固定拉 MT 管理器 不再弹来源选择
    var pendingPick by remember { mutableStateOf<PickerTarget?>(null) }

    fun applyPicked(target: PickerTarget, path: String) {
        scope.launch {
            if (target == PickerTarget.RESCUE) {
                // 复制到模块根并统一改名 MiuiSystemUI.apk
                busy = true
                busyTitle = t("救砖界面至模块根目录", "Copying rescue build to module root")
                busySub = t("正在复制…", "Copying…")
                val out = Module.prepare(path)
                if (out.contains("OK")) {
                    AppLog.i("救砖界面", "已准备 ${java.io.File(path).name}")
                    busySub = t("已完成", "Done")
                    runCatching { refresh() }
                } else {
                    AppLog.i("救砖界面", "准备失败 ${firstLine(out)}")
                    busyTitle = t("复制失败", "Copy failed")
                    busySub = firstLine(out)
                }
                delay(600)
                busy = false
                busyTitle = null
            } else {
                AppLog.i("测试", "已选择待测界面 ${java.io.File(path).name}")
                writeConf("TARGET_APK_PATH", path)
                toast(context, t("已选择待测界面", "Test build selected"))
            }
        }
    }

    fun handlePicked(target: PickerTarget, uri: Uri) {
        AppLog.d("选文件", "handlePicked target=$target uri=$uri")
        // 复制动辄上百兆 不能压在主线线程上 否则选择器刚回来就 ANR
        scope.launch {
            // 主页的待测组件：只认组件包，和界面页只认系统界面是一个道理
            if (target == PickerTarget.MAIN_TARGET) {
                // 只记真实路径 —— 开跑时由 root 直接装这个文件
                val real = withContext(Dispatchers.IO) { folderPathOf(context, uri) }
                if (real.isNullOrBlank()) {
                    AppLog.i("测试", "选择失败 管理器没给出真实路径")
                    toast(
                        context,
                        pickFailToast(
                            context,
                            t("这个管理器没给出真实路径 换 MT 的 root 模式再选一次", "This manager gave no real path — pick again with MT's root mode"),
                        ),
                    )
                    return@launch
                }
                // 只读一次做校验，不留副本
                val pkg = withContext(Dispatchers.IO) { packageOfUri(context, uri, real) }
                if (pkg == SYSTEMUI_PACKAGE) {
                    AppLog.i("测试", "已选择系统界面组件")
                    sysUiBlock = SysUiBlock.Target
                    return@launch
                }
                if (pkg == null) {
                    AppLog.i("测试", "选择失败 不是有效 apk")
                    toast(context, t("这个文件不是有效的 apk", "Not a valid apk file"))
                    return@launch
                }
                if (pkg != Logcat.PLUGIN_PKG) {
                    AppLog.i("测试", "选择失败 包名 $pkg 不是组件")
                    toast(context, t("包名是 $pkg 不是组件", "Package $pkg is not the component"))
                    return@launch
                }
                LogConfig.targetPath = real
                LogConfig.targetSize = Logcat.sizeOf(real)
                LogConfig.targetPkg = pkg
                LogConfig.save(context)
                AppLog.i("测试", "已选择待测apk ${java.io.File(real).name}")
                toast(context, t("已选择待测apk", "Test apk selected"))
                return@launch
            }

            // 界面页的待测：同样不留副本 只记真实路径
            // 开跑那一刻再去找 原文件被挪走 / 删掉 就当场提示重选
            if (target == PickerTarget.TARGET) {
                val real = withContext(Dispatchers.IO) { folderPathOf(context, uri) }
                if (real.isNullOrBlank()) {
                    AppLog.i("测试", "选择失败 管理器没给出真实路径")
                    toast(
                        context,
                        pickFailToast(
                            context,
                            t("这个管理器没给出真实路径 换 MT 的 root 模式再选一次", "This manager gave no real path — pick again with MT's root mode"),
                        ),
                    )
                    return@launch
                }
                // 只读一次做校验：不是系统界面的一律不收
                val pkg = withContext(Dispatchers.IO) { packageOfUri(context, uri, real) }
                if (pkg != SYSTEMUI_PACKAGE) {
                    AppLog.i("测试", if (pkg == null) "选择失败 不是有效 apk" else "选择失败 包名 $pkg 不是系统界面")
                    toast(
                        context,
                        if (pkg == null) t("这个文件不是有效的 apk", "Not a valid apk file")
                        else t("包名是 $pkg 不是系统界面", "Package $pkg is not System UI"),
                    )
                    return@launch
                }
                applyPicked(target, real)
                return@launch
            }

            // 界面页：救砖要留副本，交给模块脚本
            val file = withContext(Dispatchers.IO) { copyPickedFile(context, uri) }
            if (file == null) {
                AppLog.i("救砖界面", "选择失败 读取不到文件")
                toast(
                    context,
                    pickFailToast(
                        context,
                        t("读取失败 这个文件管理器给的地址打不开 换一个再试", "Read failed — the address from that manager won't open, try another"),
                    ),
                )
                return@launch
            }
            if (!file.looksLikeApk()) {
                AppLog.i("救砖界面", "选择失败 不是 apk")
                withContext(Dispatchers.IO) { file.delete() }
                toast(context, t("不是 apk 请选择后缀为 apk 的安装包", "Not an apk — pick a package with the apk extension"))
                return@launch
            }

            // 装错界面救砖流程直接废掉 这里必须拦住
            val pkg = withContext(Dispatchers.IO) { packageNameOf(context, file) }
            if (pkg != SYSTEMUI_PACKAGE) {
                AppLog.i("救砖界面", if (pkg == null) "选择失败 不是有效 apk" else "选择失败 包名 $pkg 不是系统界面")
                withContext(Dispatchers.IO) { file.delete() }
                toast(
                    context,
                    if (pkg == null) t("这个文件不是有效的 apk", "Not a valid apk file") else t("包名是 $pkg 不是系统界面", "Package $pkg is not System UI"),
                )
                return@launch
            }
            applyPicked(target, file.absolutePath)
        }
    }

    val pickLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val target = pendingPick
        pendingPick = null
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null && target != null) {
            handlePicked(target, uri)
        }
    }

    /** 固定走 MT 管理器 设备上正版优先 没有再退共存版 */
    fun pickFile(target: PickerTarget) {
        val source = queryMtPickers(context).firstOrNull()
        if (source == null) {
            toast(context, t("未找到mt管理器 你连这个都没有吗", "MT Manager not found — install it first"))
            return
        }
        pendingPick = target
        runCatching { pickLauncher.launch(buildSourcePickIntent(source.component)) }
            .onFailure {
                pendingPick = null
                toast(
                    context,
                    pickFailToast(context, t("打不开 ${source.label}", "Can't open ${source.label}")),
                )
            }
    }

    // 救砖配置的写入：主界面和「界面设置」二级页共用同一套回调
    // 原来直接写在 MainScaffold 参数里 二级页拿不到 所以提到这儿
    val setConfCb: (String, String) -> Unit = { k, v -> writeConf(k, v) }
    val rescueToggleCb: (Boolean) -> Unit = { off ->
        pendingConf = pendingConf + ("RESCUE_OFF" to if (off) "1" else "0")
        val seq = nextConfSeq("RESCUE_OFF")
        scope.launch {
            val out = confWriteLock.withLock { Module.setRescueOff(off) }
            delay(1000)
            if (confSeq["RESCUE_OFF"] != seq) return@launch
            pendingConf = pendingConf - "RESCUE_OFF"
            // 这个值在 AMS 里 不在 settings.conf，ctl 自己会 dumpsys 复核才回 OK，
            // 所以成功时不必再拉全量状态；只有失败才回读一次 把开关还原成真实值
            if (out.contains("OK")) {
                state = state.withConf("RESCUE_OFF", if (off) "1" else "0")
            } else {
                // 失败不弹 toast：开关自己弹回就是反馈，脚本原文只进日志
                val fresh = runCatching { Module.readState() }.getOrNull()
                if (fresh != null) state = fresh
                AppLog.e(
                    "配置",
                    "写入失败 已按实际配置还原 RESCUE_OFF 期望=$off 输出=${firstLine(out)}",
                )
            }
        }
    }
    val crashLimitCb: (Int) -> Unit = { limit ->
        pendingConf = pendingConf + ("CRASH_LIMIT" to limit.toString())
        val seq = nextConfSeq("CRASH_LIMIT")
        scope.launch {
            val out = confWriteLock.withLock { Module.setCrashLimit(limit) }
            delay(1000)
            if (confSeq["CRASH_LIMIT"] != seq) return@launch
            pendingConf = pendingConf - "CRASH_LIMIT"
            // 同上：setCrashLimit 内部已经用 dumpsys 回读确认过 成功就不再拉全量状态
            if (out.contains("OK")) {
                state = state.withConf("CRASH_LIMIT", limit.toString())
            } else {
                toast(context, firstLine(out))
                val fresh = runCatching { Module.readState() }.getOrNull()
                if (fresh != null) state = fresh
                AppLog.e("配置", "写入失败 已按实际配置还原 CRASH_LIMIT 期望=$limit")
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
    NavDisplay(
        backStack = backStack,
        // 转场用 MiuixDefault 圆角裁剪直接读系统圆角 和 LiftArc 一致
        // 返回（含预测性返回手势）全交给 NavDisplay 自己接管
        transition = NavTransitions.MiuixDefault,
        effects = NavDisplayEffects(
            cornerClipRadius = rememberNavSystemCornerRadius(),
            backdropColor = pageBackgroundColor(),
        ),
    ) {
        entry<Route.Main> {
            MainScaffold(
                state = uiState,
                rootOk = rootOk,
                busy = busy,
                jumpTab = jumpTab,
                onJumpTabConsumed = { jumpTab = -1 },
                onPickRescue = { pickFile(PickerTarget.RESCUE) },
                onPickTarget = { pickFile(PickerTarget.TARGET) },
                onPickMainTarget = { pickFile(PickerTarget.MAIN_TARGET) },
                onStart = start@{
                    val target = state.targetPath
                    if (target.isBlank()) {
                        scope.launch {
                            if (UiFeedback.show(t("先选一个待测界面", "Pick a test build first"), t("去选择", "Select"))) {
                                Locate.request(LocateTarget.HOME_TARGET)
                            }
                        }
                        return@start
                    }
                    // 只记了原路径 没有副本：开跑前现找 找不到就明确说 别让脚本空跑
                    if (!java.io.File(target).exists()) {
                        scope.launch {
                            if (UiFeedback.show(t("待测 apk 不见了，重新选一次", "Test apk is missing — pick again"), t("去选择", "Select"))) {
                                Locate.request(LocateTarget.HOME_TARGET)
                            }
                        }
                        return@start
                    }
                    // 完全禁用时 action.sh 会直接退出，webctl 却先回了 OK
                    // 不拦住的话用户看到「已启动」但状态立刻变回未运行，根本猜不到原因
                    if (uiState.logMode == "0") {
                        scope.launch {
                            if (UiFeedback.show(t("运行模式是完全禁用，先改成「日志 + 救砖」", "Run mode is fully disabled — switch to \"Logs + rescue\" first"), t("去设置", "Settings"))) {
                                // 运行模式在「设置 → 界面设置」里 先切到设置页
                                jumpTab = 2
                            }
                        }
                        return@start
                    }
                    busy = true
                    busyTitle = t("启动测试", "Starting test")
                    busySub = t("对比当前界面…", "Comparing with current build…")
                    scope.launch {
                        // 与当前界面同一份包：原地覆盖不会让界面重启，等下去只会超时收场
                        if (Module.sameAsCurrent(target) == true) {
                            AppLog.i("测试", "启动跳过 与当前界面一致")
                            busy = false
                            busyTitle = null
                            toast(context, t("当前测试界面与正在使用的一致", "Test build matches the one already in use"))
                            return@launch
                        }
                        busySub = t("正在准备救砖文件…", "Preparing rescue file…")
                        val out = Module.testRun(target)
                        if (out.contains("OK")) {
                            AppLog.i("测试", "已启动 ${java.io.File(target).name}")
                            busySub = t("已启动", "Started")
                            runCatching { refresh() }
                            DaemonService.start(context)
                        } else {
                            AppLog.i("测试", "启动失败 ${firstLine(out)}")
                            busyTitle = t("启动失败", "Start failed")
                            busySub = firstLine(out)
                        }
                        delay(700)
                        busy = false
                        busyTitle = null
                    }
                },
                onStop = {
                    busy = true
                    busyTitle = t("停止守护", "Stopping daemon")
                    busySub = t("正在结束进程…", "Ending process…")
                    scope.launch {
                        val out = Module.stop()
                        AppLog.i("测试", "已停止")
                        runCatching { refresh() }
                        DaemonService.stop(context)
                        busyTitle = null
                        busy = false
                        toast(context, firstLine(out).ifBlank { t("已停止", "Stopped") })
                    }
                },
                onOpenUiSettings = { push(Route.UiSettings) },
                onOpenInterfaceSettings = { push(Route.InterfaceSettings) },
                onOpenConfig = { push(Route.Config) },
                onOpenVolumeCheck = { push(Route.VolumeCheck) },
                onExportModule = { showExportDialog = true },
                onOpenDebug = { push(Route.Debug) },
                onOpenCache = { push(Route.Cache) },
                onOpenMcp = { push(Route.Mcp) },
                onOpenThirdPartyLicenses = { push(Route.ThirdPartyLicenses) },
                onOpenAbout = { push(Route.About) },
                latest = latest,
                moduleLatest = moduleLatest,
                onCheckUpdate = {
                    // 点了至少要有反应 否则像没按到
                    toast(context, t("正在检查更新…", "Checking for updates…"))
                    checkUpdate(manual = true)
                },
                checkingUpdate = checkingUpdate,
                onSetConf = setConfCb,
                onRescueToggle = rescueToggleCb,
                onSetCrashLimit = crashLimitCb,
            )
        }

        entry<Route.Config> {
            ConfigPage(onBack = { backStack.removeLastOrNull() })
        }

        entry<Route.UiSettings> {
            UiSettingsPage(onBack = { backStack.removeLastOrNull() })
        }

        entry<Route.InterfaceSettings> {
            // 必须传 uiState：它叠了 pendingConf（刚点下去还没写盘的值）
            // 传裸 state 的话 写盘那一秒里回读到的还是旧值 连着点几次就会被甩回去
            InterfaceSettingsPage(
                state = uiState,
                onBack = { backStack.removeLastOrNull() },
                onOpenVolumeCheck = { push(Route.VolumeCheck) },
                onSetConf = setConfCb,
                onRescueToggle = rescueToggleCb,
                onSetCrashLimit = crashLimitCb,
            )
        }

        entry<Route.Debug> {
            DebugPage(
                onBack = { backStack.removeLastOrNull() },
                onOpenOobe = { showOnboarding = true },
                onOpenAppLog = { push(Route.AppLogs) },
            )
        }

        entry<Route.VolumeCheck> {
            // 进来先看校验过没有：校验过且系统版本没变 → 直接显示「已校验完成」；
            // 校验过但版本变了 → 显示「校验已过时」，提示重验
            val volStale = UiConfigState.needsVolumeRecheck()
            VolumeTest(
                onBack = { backStack.removeLastOrNull() },
                onPassed = { scope.launch { runCatching { refresh() } } },
                alreadyPassed = uiState.volumeAssessed && !volStale,
                stale = volStale,
            )
        }

        entry<Route.AppLogs> {
            AppLogPage(onBack = { backStack.removeLastOrNull() })
        }

        entry<Route.Cache> {
            CachePage(onBack = { backStack.removeLastOrNull() })
        }

        entry<Route.ThirdPartyLicenses> {
            ThirdPartyLicensesPage(
                onBack = { backStack.removeLastOrNull() },
                onOpenPorting = { push(Route.PortingReference) },
            )
        }

        entry<Route.PortingReference> {
            PortingReferencePage(onBack = { backStack.removeLastOrNull() })
        }

        entry<Route.Mcp> {
            McpPage(onBack = { backStack.removeLastOrNull() })
        }

        entry<Route.Donate> {
            DonatePage(onBack = { backStack.removeLastOrNull() })
        }

        entry<Route.About> {
            AboutPage(
                moduleVersion = localModuleName,
                latest = latest,
                channel = UiConfigState.updateChannel,
                moduleLatest = moduleLatest,
                appStage = appStage,
                moduleStage = moduleStage,
                onInstallApp = { downloadApp() },
                onOpenInstaller = { path -> openInstaller(path) },
                onDownloadModule = { downloadModule() },
                onOpenModuleZip = { path ->
                    // 下载时留过一份私有副本的话，这里也能直接交给 KSU 安装
                    val shared = java.io.File(context.filesDir, "share/${java.io.File(path).name}")
                    openModuleZip(path, shared.takeIf { it.isFile })
                },
                onOpenThirdPartyLicenses = { push(Route.ThirdPartyLicenses) },
                onOpenDonate = { push(Route.Donate) },
                onBack = { backStack.removeLastOrNull() },
            )
        }

    }

    // 关掉预测性返回预览时把返回事件拦在 NavDisplay 前面：
    // 手势拖动期间页面完全不跟手（等于把手势进度上限压成 0）
    // 松手提交后才 pop 播放普通返回动画
    val noPreviewBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = noPreviewBackState,
        isBackEnabled = !UiConfigState.predictiveBack && backStack.size > 1,
        onBackCompleted = { backStack.removeLastOrNull() },
    )

    // 等待框：复制几十兆 APK 时要看得见状态 且不允许误触关闭
    busyTitle?.let { title ->
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
            ),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 48.dp),
                shape = g2Shape(22.dp),
                color = MiuixTheme.colorScheme.surface,
            ) {
                Column(
                    Modifier.padding(horizontal = 24.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(16.dp))
                    Text(
                        title,
                        style = MiuixTheme.textStyles.title2,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    if (busySub.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            busySub,
                            style = MiuixTheme.textStyles.subtitle,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }

    // 保存为挂载模块：窗级表单，字段写进导出包的 module.prop
    if (showExportDialog) {
        WindowDialog(
            show = true,
            title = t("保存为挂载模块", "Save as mount module"),
            summary = t("填写模块信息，将写入导出的安装包", "Module info written into the exported package"),
            maxWidth = 560.dp,
            onDismissRequest = { showExportDialog = false },
        ) {
            TextField(
                value = expName,
                onValueChange = { expName = it },
                label = t("模块名", "Module name"),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            TextField(
                value = expVersion,
                onValueChange = { expVersion = it },
                label = t("版本号", "Version"),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            TextField(
                value = expVersionCode,
                onValueChange = { v -> expVersionCode = v.filter { it.isDigit() } },
                label = t("版本代号（仅数字）", "Version code (digits only)"),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            TextField(
                value = expAuthor,
                onValueChange = { expAuthor = it },
                label = t("作者", "Author"),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            TextField(
                value = expDesc,
                onValueChange = { expDesc = it },
                label = t("描述", "Description"),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = t("保留system.prop", "Keep system.prop"),
                    style = MiuixTheme.textStyles.subtitle,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = expSysProp,
                    onCheckedChange = { expSysProp = it },
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = t("取消", "Cancel"),
                    onClick = { showExportDialog = false },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(20.dp))
                TextButton(
                    text = t("保存", "Save"),
                    onClick = {
                        val fields = ModuleExport.Fields(
                            name = expName.trim().ifEmpty { "系统模块挂载" },
                            version = expVersion.trim().ifEmpty { "v1" },
                            versionCode = expVersionCode.trim().ifEmpty { "2" },
                            author = expAuthor.trim().ifEmpty { "XKspeed" },
                            description = expDesc.trim().ifEmpty { "挂载系统界面，做好黑屏救砖措施。" },
                            includeSysProp = expSysProp,
                        )
                        showExportDialog = false
                        scope.launch {
                            val err = ModuleExport.export(context, fields)
                            if (err == null) AppLog.i("导出", "已保存挂载模块 ${fields.name} ${fields.version}")
                            else AppLog.i("导出", "导出失败 $err")
                            if (err != null) UiFeedback.toast(err)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }

    // 上次崩溃的现场：直接把堆栈摊出来 用户复制走就能贴给我
    crashText?.let { text ->
        WindowDialog(
            show = true,
            title = t("上次启动时崩溃了", "Crashed on last launch"),
            maxWidth = 560.dp,
            onDismissRequest = { dismissCrash() },
        ) {
            if (UiConfigState.safeMode) {
                Text(
                    t("已连续崩溃多次 已自动关闭玻璃效果（安全模式）", "Crashed repeatedly — glass effects auto-disabled (safe mode)"),
                    color = MiuixTheme.colorScheme.error,
                    style = MiuixTheme.textStyles.subtitle,
                )
                Spacer(Modifier.height(6.dp))
            }
            Text(
                text.take(1200),
                color = MiuixTheme.colorScheme.onSurface,
                style = MiuixTheme.textStyles.subtitle,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                maxLines = 18,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                t("文件位置：", "File: ") + (AppLog.externalCrashFile()?.absolutePath
                    ?: AppLog.lastCrashFile()?.absolutePath ?: t("未知", "unknown")),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.subtitle,
                fontSize = 10.sp,
            )
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(onClick = { dismissCrash() }) { Text(t("关闭", "Close")) }
                Spacer(Modifier.width(10.dp))
                Button(
                    onClick = {
                        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                            as? android.content.ClipboardManager
                        cm?.setPrimaryClip(
                            android.content.ClipData.newPlainText("crash", text)
                        )
                        toast(context, t("已复制堆栈", "Stack copied"))
                    },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) { Text(t("复制堆栈", "Copy stack")) }
            }
        }
    }

    // 组件页塞了系统界面本体：直接把话说死 赶去「界面」页
    val blocked = sysUiBlock
    if (blocked != null) {
        WindowDialog(
            show = true,
            title = t("这个包不能装", "This package can't be installed"),
            summary = t("系统界面本体 请走「界面」页的模块流程", "This is System UI itself — use the module flow on the Interface page"),
            maxWidth = 560.dp,
            onDismissRequest = { sysUiBlock = null },
        ) {
            Text(
                t(
                    "$SYSTEMUI_PACKAGE 是系统界面本体 组件页会把待测apk直接装进系统 " +
                        "装坏一次就是黑砖 所以这里不让选 ",
                    "$SYSTEMUI_PACKAGE is System UI itself. The component page installs the test apk straight into the system — " +
                        "one bad install bricks the phone, so it's not allowed here. ",
                ),
                color = MiuixTheme.colorScheme.onSurface,
                style = MiuixTheme.textStyles.subtitle,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                t(
                    "要测系统界面请去「界面」 那边走模块挂载和救砖守护 " +
                        "崩了会自动换回救砖包",
                    "To test System UI, use the Interface page — module mounting and the rescue daemon run there, " +
                        "rolling back to the rescue build automatically on crash",
                ),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.subtitle,
            )
            Spacer(Modifier.height(20.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = t("知道了", "Got it"),
                    onClick = { sysUiBlock = null },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(20.dp))
                TextButton(
                    text = t("前往系统界面", "Go to System UI"),
                    onClick = {
                        sysUiBlock = null
                        jumpTab = 0
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }

    // 根层弹层：放在 NavDisplay 之后，任何路由（含二级页）都能用
    com.xkspeed.HyperMount.ui.component.OverlayHostLayer()
    }

    // 没有 root：直接给两个选择 别让用户点进一堆"操作失败"
    if (showRootDialog) {
        MiuixDialog(
            title = t("需要 ROOT 权限", "ROOT access required"),
            onDismiss = { showRootDialog = false },
        ) {
            Text(
                t(
                    "本应用通过 su 调用脚本读取配置 没有 root 就改不了运行模式 " +
                        "也起不了救砖守护",
                    "This app runs scripts through su to read config — without root you can't change the run mode " +
                        "or start the rescue daemon",
                ),
                color = MiuixTheme.colorScheme.onSurface,
                style = MiuixTheme.textStyles.subtitle,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                t(
                    "请在 su 授权框里选「允许」后重新打开；" +
                        "如果之前点过拒绝 去 root 管理器的授权列表里改回来",
                    "Pick \"Allow\" in the su prompt and reopen; if you denied it before, " +
                        "flip it back in your root manager's grant list",
                ),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.subtitle,
            )
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(onClick = { showRootDialog = false }) { Text(t("忽略", "Ignore")) }
                Spacer(Modifier.width(10.dp))
                Button(
                    onClick = { (context as? android.app.Activity)?.finish() },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) { Text(t("退出", "Exit")) }
            }
        }
    }

}

@Composable
private fun MainScaffold(
    state: ModuleState,
    rootOk: Boolean?,
    busy: Boolean,
    jumpTab: Int,
    onJumpTabConsumed: () -> Unit,
    onPickRescue: () -> Unit,
    onPickTarget: () -> Unit,
    onPickMainTarget: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenUiSettings: () -> Unit,
    onOpenInterfaceSettings: () -> Unit,
    onOpenConfig: () -> Unit,
    onOpenVolumeCheck: () -> Unit,
    onExportModule: () -> Unit,
    onOpenDebug: () -> Unit,
    onOpenCache: () -> Unit,
    onOpenMcp: () -> Unit,
    onOpenThirdPartyLicenses: () -> Unit,
    onOpenAbout: () -> Unit,
    latest: UpdateInfo?,
    moduleLatest: UpdateInfo?,
    onCheckUpdate: () -> Unit,
    checkingUpdate: Boolean,
    onSetConf: (String, String) -> Unit,
    onRescueToggle: (Boolean) -> Unit,
    onSetCrashLimit: (Int) -> Unit,
) {
    // 三页：系统界面 / 应用 / 设置
    // 冷启动落回上次停留的那一页；从没切过页时 lastTab 就是 1（应用）
    val context = LocalContext.current
    val startTab = remember { UiConfigState.lastTab }
    val pagerState = rememberPagerState(initialPage = startTab, pageCount = { 3 })
    var selected by remember { mutableIntStateOf(startTab) }
    // 系统界面页换成九宫格图标（原图的圆角底板已经去掉 只留 3×3 方块）
    // 深浅两档靠 alpha 区分 底栏的 tint 只换颜色 不动透明度
    val systemUiIcon = ImageVector.vectorResource(R.drawable.ic_systemui_grid)
    // 组件页换成六边形立方体线框（球与立方体面镂空）
    val componentIcon = ImageVector.vectorResource(R.drawable.ic_nav_component)
    // 设置页换成开口扳手（Miuix 图标库里没有扳手 自绘）
    val settingsIcon = ImageVector.vectorResource(R.drawable.ic_nav_settings_wrench)
    // 语言也是 remember 的 key：切语言底栏标签要跟着换 不然缓存的还是旧字
    val navItems = remember(AppLang.pref, systemUiIcon, componentIcon, settingsIcon) {
        listOf(
            GlassNavItem(t("系统界面", "System UI"), systemUiIcon),
            GlassNavItem(t("组件", "Component"), componentIcon),
            GlassNavItem(t("设置", "Settings"), settingsIcon),
        )
    }
    val scope = rememberCoroutineScope()

    // 渲染阶段埋点：崩了能知道是第几个 tab / 哪一层出的问题
    LaunchedEffect(selected) {
        AppLog.stage("主界面 tab=${listOf("系统界面", "组件", "设置").getOrElse(selected) { "?" }}")
    }

    // 用 settledPage（动画结束后的落点）而不是 currentPage：
    // 底栏从「界面」点到「设置」时 currentPage 中途会路过 1（主页）
    // 若用它同步 selected 底栏会在动画中途跳到「主页」
    // 反过来又触发一次 animateScrollToPage(1) —— 结果永远停在中间页
    LaunchedEffect(pagerState.settledPage) {
        selected = pagerState.settledPage
        // 记住落点：下次冷启动直接回到这一页
        if (UiConfigState.lastTab != pagerState.settledPage) {
            UiConfigState.lastTab = pagerState.settledPage
            UiConfigState.save(context)
        }
    }

    // 应用页误选系统界面包被拦下后 点弹窗里的「前往系统界面」直接切过去
    LaunchedEffect(jumpTab) {
        if (jumpTab < 0) return@LaunchedEffect
        pagerState.animateScrollToPage(jumpTab)
        onJumpTabConsumed()
    }

    // 系统返回键：不在主页时按返回 → 回到主页 而不是退出应用
    // （底栏三页是同一个 pager 不是三条路由 所以要在这一层自己吃掉返回）
    val mainBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = mainBackState,
        isBackEnabled = pagerState.currentPage != HOME_PAGE,
        onBackCompleted = { scope.launch { pagerState.animateScrollToPage(HOME_PAGE) } },
    )

    // 拦截提示里点了「去选择 / 去设置」：先切到那一页，页面自己滚到位再点亮卡片
    LaunchedEffect(Locate.pending) {
        val target = Locate.pending ?: return@LaunchedEffect
        if (pagerState.settledPage != target.tab) {
            pagerState.animateScrollToPage(target.tab)
        }
    }

    // 底栏采样源：kyant backdrop 采样整个页面内容（含滚动中的列表）
    val surfaceColor = pageBackgroundColor()
    val backdrop = kyantRememberLayerBackdrop()
    // 标准底栏走 miuix 的 textureBlur（材质与 miuix-example 一致），需要它自己的一份采样层：
    // 只在标准底栏模式下挂到内容层，液态玻璃模式不录制 不会白花这份开销
    val standardBarBackdrop = rememberBlurBackdrop()
    // 根层弹层在 App 最外层，这里把页面这份 backdrop 登记过去给它采样
    androidx.compose.runtime.SideEffect {
        com.xkspeed.HyperMount.ui.component.OverlayHost.backdrop = backdrop
    }
    // 离开这一页（推到二级页）时把采样层撤掉：留着旧图层会让弹层采到一帧冻住的画面，
    // 弹层这时退回实色面，比采样到黑图安全
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { com.xkspeed.HyperMount.ui.component.OverlayHost.backdrop = null }
    }
    CompositionLocalProvider(LocalIsWideScreen provides shouldShowSplitPane()) {
        // 底栏是浮在内容上的（内容延伸到它后面 玻璃采样才有东西）
        // 所以不走 Scaffold 的 bottomBar —— 那会把内容顶开 玻璃后面就是空背景
        // 两种底栏高度不同：标准条 64dp 贴底 液态玻璃悬浮条再加 6dp 呼吸，
        // 统一按实测的底栏顶边给内容留白，换样式不会差一截
        val pagePadding = PaddingValues(bottom = bottomBarTopOffset())
        Box(
            Modifier
                .fillMaxSize()
                .background(surfaceColor),
        ) {
            // 采样层只包住页面内容 底栏必须放在这个 Box 之外 ——
            // 否则底栏自己被录进它要采样的那一层 形成自采样递归 绘制时直接崩
            // （Sonify 的 NavPageVisual / NavBottomVisual 同样是两个平级节点 ）
            Box(
                Modifier
                    .fillMaxSize()
                    .kyantLayerBackdrop(backdrop)
                    .then(
                        if (!UiConfigState.iosBottomBar && standardBarBackdrop != null) {
                            Modifier.layerBackdrop(standardBarBackdrop)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                // 只认底栏切页：左右滑动会把「主页」误带到设置/界面
                // userScrollEnabled=false 只关手势 底栏的 animateScrollToPage 照常走
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    userScrollEnabled = false,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    when (page) {
                        // 界面：选救砖 / 待测 与启动测试
                        0 -> HomePage(
                            padding = pagePadding,
                            state = state,
                            rootOk = rootOk,
                            busy = busy,
                            moduleLatest = moduleLatest,
                            onOpenAbout = onOpenAbout,
                            onPickRescue = onPickRescue,
                            onPickTarget = onPickTarget,
                            onStart = onStart,
                            onStop = onStop,
                            onOpenSettings = onOpenInterfaceSettings,
                            onOpenVolumeCheck = onOpenVolumeCheck,
                            onExportModule = onExportModule,
                        )

                        // 主页：自己的测试脚本 自带开抓与自动回滚 不碰模块守护
                        1 -> MainPage(
                            padding = pagePadding,
                            state = state,
                            rootOk = rootOk,
                            latest = latest,
                            onOpenAbout = onOpenAbout,
                            onPickTarget = onPickMainTarget,
                            onOpenConfig = onOpenConfig,
                        )

                        // 设置：运行 / 自动救砖 / 外观 / 调试 / 关于入口
                        else -> SettingsPage(
                            padding = pagePadding,
                            state = state,
                            onSetConf = onSetConf,
                            onOpenUiSettings = onOpenUiSettings,
                            onOpenDebug = onOpenDebug,
                            onOpenCache = onOpenCache,
                            onOpenMcp = onOpenMcp,
                            onOpenAbout = onOpenAbout,
                            onCheckUpdate = onCheckUpdate,
                            checkingUpdate = checkingUpdate,
                        )
                    }
                }
            }

            // 底栏浮层：垫在导航栏之上、宽度照原版收窄到 93%
            // 液态玻璃条是悬浮胶囊 自己不吃 inset（由这层壳抬起来）；
            // 标准底栏要一路铺到屏幕底 所以 inset 交给它自己处理
            // 顺带量出「底栏顶边到屏幕底」：操作卡 / Snackbar / 列表留白都按它相对定位
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .trackBottomBarTop()
                    .then(if (UiConfigState.iosBottomBar) Modifier.stableNavigationBarsPadding() else Modifier),
                contentAlignment = Alignment.BottomCenter,
            ) {
                if (UiConfigState.iosBottomBar) {
                    GlassBottomNav(
                        selectedIndex = { selected },
                        onTabSelected = { idx ->
                            selected = idx
                            scope.launch { pagerState.animateScrollToPage(idx) }
                        },
                        items = navItems,
                        backdrop = backdrop,
                    )
                } else {
                    StandardBottomNav(
                        selectedIndex = { selected },
                        onTabSelected = { idx ->
                            selected = idx
                            scope.launch { pagerState.animateScrollToPage(idx) }
                        },
                        items = navItems,
                        backdrop = standardBarBackdrop,
                    )
                }
            }

            // 提示条：贴在悬浮底栏 + 操作卡上方 8dp，宽度整行、库自带样式。
            // 面板开着时这处自动退场，由面板窗口里那份接力（页面这层压不过面板的 window）
            FeedbackOverlay(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom = bottomBarTopOffset() + BottomActionBarGap +
                            BottomActionCardHeight + 8.dp,
                    ),
            )

        }
    }
}

/** webctl 的输出首行去掉 FAIL 前缀 拿来当提示语 */
private fun firstLine(out: String): String =
    out.lineSequence().firstOrNull { it.isNotBlank() }
        ?.removePrefix("FAIL")?.trim().orEmpty()

private fun toast(context: android.content.Context, msg: String) {
    if (msg.isNotBlank()) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
}

/**
 * 选文件失败的提示：装了 HMA / HMA-OSS 时改口说「疑似被隐藏应用列表拦截」，
 * 否则维持原来的提示。这类模块会把 MT 从包列表里抹掉，光说「没找到 MT」会误导。
 */
private fun pickFailToast(context: android.content.Context, normal: String): String =
    if (hasHiddenAppListModule(context)) {
        t(
            "疑似被隐藏应用列表拦截 到 LSPosed 取消对本应用隐藏 或关掉 HMA 再试",
            "Possibly blocked by a hidden-app list — unhide HyperMount in LSPosed or disable HMA",
        )
    } else normal
