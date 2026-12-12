package com.xkspeed.HyperMount.ui

import android.app.Activity
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.xkspeed.HyperMount.ThemeState
import com.xkspeed.HyperMount.core.AppLog
import com.xkspeed.HyperMount.core.Logcat
import com.xkspeed.HyperMount.core.Module
import com.xkspeed.HyperMount.core.ModuleState
import com.xkspeed.HyperMount.core.SnapshotConfig
import com.xkspeed.HyperMount.core.UpdateChannel
import com.xkspeed.HyperMount.i18n.AppLang
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.component.glass.ScrollPage
import com.xkspeed.HyperMount.ui.component.glass.TopBarTuning
import com.xkspeed.HyperMount.ui.components.SectionCard
import com.xkspeed.HyperMount.ui.ios.AppDialog
import com.xkspeed.HyperMount.ui.ios.AppDialogButton
import com.xkspeed.HyperMount.ui.ios.AppDialogRole
import com.xkspeed.HyperMount.ui.ios.AppFieldGroup
import com.xkspeed.HyperMount.ui.ios.AppTextField
import com.xkspeed.HyperMount.ui.ios.IosGroup
import com.xkspeed.HyperMount.ui.ios.IosMenuRow
import com.xkspeed.HyperMount.ui.ios.IosRow
import com.xkspeed.HyperMount.ui.ios.IosSliderRow
import com.xkspeed.HyperMount.ui.util.compactPathLabel
import com.xkspeed.HyperMount.ui.ios.IosSwitchRow
import com.xkspeed.HyperMount.ui.components.CardSliderPreference
import com.xkspeed.HyperMount.ui.components.locateHighlight
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import com.xkspeed.HyperMount.ui.components.LiquidSelectHost
import com.xkspeed.HyperMount.ui.components.LiquidSelectPreference
import com.xkspeed.HyperMount.ui.components.rememberLiquidSelectState
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.icon.symbol.Theme
import com.xkspeed.HyperMount.ui.util.symbolPainter

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsPage(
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
    onSetConf: (String, String) -> Unit,
    onOpenUiSettings: () -> Unit = {},
    onOpenDebug: () -> Unit = {},
    onOpenCache: () -> Unit = {},
    onOpenMcp: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onCheckUpdate: () -> Unit = {},
    checkingUpdate: Boolean = false,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val iosStyle = ThemeState.uiStyle == ThemeState.UI_STYLE_IOS

    // 缓存占用：进页面时扫一遍 stage 里的副本，右侧直接给「已用多少」
    var cacheLabel by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        cacheLabel = runCatching {
            Module.fmtSize(Logcat.stageFiles().sumOf { it.length() })
        }.getOrDefault("")
    }

    // MT 不交目录时的兜底：手动填路径（默认填当前值）
    var showManualDir by remember { mutableStateOf(false) }
    var manualDirText by remember(state.logDir) { mutableStateOf(state.logDir) }

    // SAF 目录选择器：选完直接落盘 不用再点保存
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        // 返回码、原始 Intent 全貌、解析出的真实路径都是排查细节 放调试档
        AppLog.d("选目录", "返回 resultCode=${result.resultCode}")
        val pick = resolveFolderResult(context, result.data)
        AppLog.d("选目录", "来源=${pick.source} path=${pick.path}")
        if (pick.dump.isNotBlank()) AppLog.d("选目录", "原始返回 ${pick.dump}")
        if (result.resultCode != Activity.RESULT_OK) {
            AppLog.d("选目录", "用户取消")
            return@rememberLauncherForActivityResult
        }
        val path = pick.path
        if (path == null) {
            // SAF 只给系统认识的位置 解不出来就让人手填
            AppLog.d("选目录", "这个位置解析不出真实路径 改手动填写")
            toast(context, t("这个位置拿不到真实路径 手动填一下", "Can't resolve a real path here — type it manually"))
            manualDirText = state.logDir
            showManualDir = true
            return@rememberLauncherForActivityResult
        }
        AppLog.d("选目录", "解析出 $path（来源 ${pick.source}）")
        AppLog.i("日志目录", "设为 $path")
        onSetConf("LOG_DIR", path)
    }

    fun pickLogFolder() {
        val intent = buildFolderPickIntent(context)
        AppLog.d("选目录", "拉起 ${intent.action}")
        runCatching { folderPicker.launch(intent) }
            .onFailure {
                AppLog.e("选目录", "启动选择器失败", it)
                toast(context, t("打不开文件选择器", "Can't open the file picker"))
            }
    }

    val select = rememberLiquidSelectState()
    val scope = rememberCoroutineScope()

    // 拦截提示把用户带到这里时：滚到「日志目录」再点亮
    // large-title(0) + 「运行」标题 + 日志目录卡
    LaunchedEffect(Locate.pending) {
        if (Locate.pending == LocateTarget.LOG_DIR) {
            runCatching { listState.animateScrollToItem(2) }
            Locate.consume()
            Locate.hint(LocateTarget.LOG_DIR)
        }
    }

    ScrollPage(
        title = t("设置", "Settings"),
        showTopBar = showTopBar,
        iosTitle = iosTitle,
        onCollapse = onCollapse,
        listState = listState,
        // 主题入口挪到右上角：与返回键同款玻璃圆钮 图标用 Miuix 的 Theme
        onTopAction = onOpenUiSettings,
        topActionIcon = symbolPainter(MiuixIcons.Symbol.Theme),
        topActionDescription = t("界面与主题", "Interface & theme"),
        // 尺寸与位移走调试页那几项 默认 24dp 居中
        topActionIconSize = TopBarTuning.actionIconSize.dp,
        topActionIconOffset = DpOffset(
            TopBarTuning.actionOffsetX.dp,
            TopBarTuning.actionOffsetY.dp,
        ),
        // 与主页/关于一致：底栏高度（70dp）已由外层 pagePadding 给出 这里只加一点呼吸
        bottomPadding = padding.calculateBottomPadding() + 16.dp,
        overlay = { bd -> LiquidSelectHost(select, bd, bottomInset = padding.calculateBottomPadding()) },
    ) {
        if (iosStyle) {
            // iOS：分组列表 + 菜单行 + 卡外滑杆，动作与 miuix 分支一一对应
            item {
                IosGroup {
                    IosMenuRow(
                        title = t("语言", "Language"),
                        options = listOf(
                            t("跟随系统", "Follow system"),
                            "简体中文",
                            "English",
                        ),
                        selectedIndex = AppLang.pref,
                        onSelectedIndexChange = { AppLang.setPref(it, context) },
                        showTopSeparator = false,
                    )
                }
            }
            item {
                IosSliderRow(
                    title = t("导出包压缩等级", "Export compression level"),
                    value = SnapshotConfig.level.toFloat(),
                    onValueChange = { SnapshotConfig.updateLevel(it.roundToInt()) },
                    onValueChangeFinished = { SnapshotConfig.save(context) },
                    valueRange = SnapshotConfig.MIN_LEVEL.toFloat()..SnapshotConfig.MAX_LEVEL.toFloat(),
                    valueText = "${SnapshotConfig.level}",
                )
            }
            item {
                IosGroup(title = t("运行", "General"), modifier = Modifier.locateHighlight(LocateTarget.LOG_DIR)) {
                    // 长按手填在 iOS 行里没有对应手势，拆成独立可见的一行
                    IosRow(
                        title = t("日志目录", "Log directory"),
                        // 长路径只留最后一级：右侧文本过宽会把左边标题顶掉
                        detail = compactPathLabel(state.logDir, t("未设置", "Not set")),
                        onClick = { pickLogFolder() },
                        showTopSeparator = false,
                    )
                    IosRow(
                        title = t("手动填写路径", "Type path manually"),
                        onClick = {
                            manualDirText = state.logDir
                            showManualDir = true
                        },
                    )
                    IosRow(
                        title = t("缓存大小", "Cache size"),
                        detail = cacheLabel.ifBlank { null },
                        onClick = onOpenCache,
                    )
                }
            }
            item {
                IosGroup(title = t("接口", "API")) {
                    IosRow(
                        title = t("MCP 服务", "MCP service"),
                        onClick = onOpenMcp,
                        showTopSeparator = false,
                    )
                }
            }
            item {
                IosGroup(title = t("关于", "About")) {
                    IosRow(
                        title = t("关于", "About"),
                        onClick = onOpenAbout,
                        showTopSeparator = false,
                    )
                    IosRow(
                        title = if (checkingUpdate) t("检查中…", "Checking…") else t("检查更新", "Check for updates"),
                        onClick = if (checkingUpdate) null else onCheckUpdate,
                    )
                    IosSwitchRow(
                        title = t("自动检查更新", "Auto check"),
                        checked = UiConfigState.autoCheckUpdate,
                        onCheckedChange = {
                            UiConfigState.autoCheckUpdate = it
                            UiConfigState.save(context)
                        },
                    )
                    IosMenuRow(
                        title = t("更新来源", "Update channel"),
                        options = UpdateChannel.entries.map { t(it.label, it.enLabel) },
                        selectedIndex = UiConfigState.updateChannel.ordinal,
                        onSelectedIndexChange = {
                            val channel = UpdateChannel.entries[it]
                            if (channel != UiConfigState.updateChannel) {
                                UiConfigState.updateChannel = channel
                                UiConfigState.save(context)
                            }
                        },
                    )
                }
            }
            item {
                IosGroup(title = t("开发者选项", "Developer options")) {
                    IosRow(
                        title = t("开发者选项", "Developer options"),
                        onClick = onOpenDebug,
                        showTopSeparator = false,
                    )
                }
            }
        } else {
                // 语言切换放整个设置页最上方：中英两份文案全在代码里 跟着这份偏好走
                item {
                    SectionCard {
                        LiquidSelectPreference(
                            title = t("语言", "Language"),
                            items = listOf(
                                t("跟随系统", "Follow system"),
                                "简体中文",
                                "English",
                            ),
                            selectedIndex = AppLang.pref,
                            onSelectedIndexChange = { idx ->
                                // 只管 App 自己。模块文案在安装时按系统语言定死，
                                // 之后不再跟随 App —— 读应用侧语言本来也读不到
                                AppLang.setPref(idx, context)
                            },
                            state = select,
                        )
                    }
                }
                // 导出包压缩等级：1=最快，9=极限压缩最小；默认 1
                // 标题在卡外、滑杆裸放：不再为了一个滑杆摆一整张卡
                item {
                    CardSliderPreference(
                        title = t("导出包压缩等级", "Export compression level"),
                        value = SnapshotConfig.level.toFloat(),
                        defaultValue = SnapshotConfig.DEFAULT_LEVEL.toFloat(),
                        onValueChange = { SnapshotConfig.updateLevel(it.roundToInt()) },
                        onValueChangeFinished = { SnapshotConfig.save(context) },
                        valueRange = SnapshotConfig.MIN_LEVEL.toFloat()..SnapshotConfig.MAX_LEVEL.toFloat(),
                        steps = SnapshotConfig.MAX_LEVEL - SnapshotConfig.MIN_LEVEL - 1,
                        valueText = "${SnapshotConfig.level}",
                        inputUnit = "",
                    )
                }
                item { SmallTitle(t("运行", "General")) }
                item {
                    SectionCard {
                        // 运行模式挪到「界面 → 界面设置」了 这里只留路径与缓存
                        // 日志目录不再跟着运行模式收起：主页测试也往这里写日志
                        // 模式 0（完全禁用）还得能选 否则主页永远开不了测试
                        ArrowPreference(
                            title = t("日志目录", "Log directory"),
                            summary = state.logDir.ifBlank { t("未设置 · 点击选择目录", "Not set · tap to choose") },
                            // 点按跳文件选择器；长按走手填，给选择器解析不出路径时留一条主动入口
                            onClick = null,
                            modifier = Modifier
                                .locateHighlight(LocateTarget.LOG_DIR)
                                .combinedClickable(
                                    onClickLabel = t("选择目录", "Choose folder"),
                                    onLongClickLabel = t("手动输入目录", "Type path manually"),
                                    onClick = { pickLogFolder() },
                                    onLongClick = {
                                        manualDirText = state.logDir
                                        showManualDir = true
                                    },
                                ),
                        )
                        // 缓存跟日志模式无关：关掉日志也能进来清副本
                        ArrowPreference(
                            title = t("缓存大小", "Cache size"),
                            // 占用放右侧（summary 会落到标题下面，不是「右侧显示」）
                            endActions = {
                                if (cacheLabel.isNotBlank()) {
                                    Text(
                                        text = cacheLabel,
                                        style = MiuixTheme.textStyles.subtitle,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            },
                            onClick = onOpenCache,
                        )
                    }
                }

                // 应用日志与 OOBE 都挪进「开发者选项」二级页，设置页不再单开调试组

                // 接口：给 AI 客户端的 MCP 入口 默认关闭
                item { SmallTitle(t("接口", "API")) }
                item {
                    SectionCard {
                        ArrowPreference(
                            title = t("MCP 服务", "MCP service"),
                            onClick = onOpenMcp,
                        )
                    }
                }

                // 关于整页挪成二级页 四行并成一张卡：关于 / 检查更新 / 自动检查更新 / 更新来源
                item { SmallTitle(t("关于", "About")) }
                item {
                    SectionCard {
                        ArrowPreference(
                            title = t("关于", "About"),
                            onClick = onOpenAbout,
                        )
                        // 检查更新：普通基础组件 没有副标题 右边只留箭头
                        ArrowPreference(
                            title = if (checkingUpdate) t("检查中…", "Checking…") else t("检查更新", "Check for updates"),
                            enabled = !checkingUpdate,
                            onClick = onCheckUpdate,
                        )
                        SwitchPreference(
                            checked = UiConfigState.autoCheckUpdate,
                            onCheckedChange = {
                                UiConfigState.autoCheckUpdate = it
                                UiConfigState.save(context)
                            },
                            title = t("自动检查更新", "Auto check"),
                        )
                        // 更新来源正好管着上面那两行查到的是哪条线 挨着放
                        // 换来源会重新查一次（见 App.kt 的 LaunchedEffect）
                        LiquidSelectPreference(
                            title = t("更新来源", "Update channel"),
                            items = UpdateChannel.entries.map { t(it.label, it.enLabel) },
                            selectedIndex = UiConfigState.updateChannel.ordinal,
                            onSelectedIndexChange = {
                                val channel = UpdateChannel.entries[it]
                                if (channel != UiConfigState.updateChannel) {
                                    UiConfigState.updateChannel = channel
                                    UiConfigState.save(context)
                                }
                            },
                            state = select,
                        )
                    }
                }

                // 开发者选项：单独一张卡、放在全页最下方，正式包也保留这个入口
                item {
                    SectionCard {
                        ArrowPreference(
                            title = t("开发者选项", "Developer options"),
                            onClick = onOpenDebug,
                        )
                    }
                }
        }
    }

    // MT 回不来目录路径时的兜底：手动填（默认带上当前配置值）
    AppDialog(
        visible = showManualDir,
        title = t("日志目录", "Log directory"),
        message = t("目录不存在会自动创建 改完对下一次抓取生效", "Missing folders are created automatically; applies from the next capture"),
        onDismissRequest = { showManualDir = false },
        buttons = listOf(
            AppDialogButton(t("取消", "Cancel"), AppDialogRole.Cancel) { showManualDir = false },
            AppDialogButton(t("保存", "Save")) {
                val p = manualDirText.trim()
                showManualDir = false
                if (p.isEmpty()) {
                    toast(context, t("路径不能为空", "Path can't be empty"))
                } else {
                    AppLog.i("日志目录", "手动设为 $p")
                    onSetConf("LOG_DIR", p)
                }
            },
        ),
    ) {
        AppFieldGroup {
            AppTextField(
                value = manualDirText,
                onValueChange = { manualDirText = it },
                label = t("目录路径", "Directory path"),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun toast(context: Context, msg: String) {
    if (msg.isNotBlank()) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
}
