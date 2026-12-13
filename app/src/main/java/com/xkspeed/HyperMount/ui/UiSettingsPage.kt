package com.xkspeed.HyperMount.ui

import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.xkspeed.HyperMount.KeyColors
import com.xkspeed.HyperMount.ThemeState
import com.xkspeed.HyperMount.core.AppLog
import com.xkspeed.HyperMount.core.UpdateChannel
import com.xkspeed.HyperMount.core.SystemVersion
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.component.GlassSheet
import com.xkspeed.HyperMount.ui.component.glass.GlassEffectState
import com.xkspeed.HyperMount.ui.component.glass.ScrollPage
import com.xkspeed.HyperMount.ui.components.CardSliderPreference
import top.yukonga.miuix.kmp.basic.ColorPalette
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import io.github.neoruaa.glasmio.ui.GlasmioBottomSheet
import io.github.neoruaa.glasmio.ui.GlasmioSheetToolbarButton
import io.github.neoruaa.glasmio.ui.GlasmioSheetTopToolbar
import io.github.neoruaa.glasmio.ui.LocalGlasmioSheetContentPadding
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import com.xkspeed.HyperMount.ui.components.BackIcon
import com.xkspeed.HyperMount.ui.components.SectionCard
import com.xkspeed.HyperMount.ui.ios.IosGroup
import com.xkspeed.HyperMount.ui.ios.IosMenuRow
import com.xkspeed.HyperMount.ui.ios.IosPage
import com.xkspeed.HyperMount.ui.ios.IosRow
import com.xkspeed.HyperMount.ui.ios.IosSliderRow
import com.xkspeed.HyperMount.ui.ios.IosSwitchRow
import com.xkspeed.HyperMount.ui.components.SliderInputPreference
import com.xkspeed.HyperMount.ui.util.pageContentPadding
import com.xkspeed.HyperMount.ui.util.pageScrollModifiers
import com.xkspeed.HyperMount.ui.util.rememberBlurBackdrop
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import com.xkspeed.HyperMount.ui.components.LiquidSelectHost
import com.xkspeed.HyperMount.ui.components.LiquidSelectPreference
import com.xkspeed.HyperMount.ui.components.rememberLiquidSelectState
import kotlin.math.roundToInt
import com.xkspeed.HyperMount.ui.util.stableNavigationBarHeight

/**
 * 界面偏好（和主题分开存 重启都能恢复）
 */
object UiConfigState {
    var enableBlur by mutableStateOf(true)

    /**
     * 底栏形态：true = 液态玻璃悬浮条（iOS 样式，旧版默认）；false = Miuix 标准贴底底栏
     *
     * 默认 false：标准底栏是这一版引入的新形态。标准底栏有自己的模糊实现，
     * 不读 [enableBlur]——切到标准时「底栏折射」开关会整行隐藏。
     */
    var iosBottomBar by mutableStateOf(false)

    /** 预测性返回预览：打开时手势拖动页面跟着走 关闭时手指拖动页面不动 松手才播放返回动画 */
    var predictiveBack by mutableStateOf(true)

    /** 启动时自动查一次更新 关掉就只在关于页手动查 */
    var autoCheckUpdate by mutableStateOf(true)

    /**
     * 更新来源：正式版读 update.json 内测版读 update-internal.json。
     *
     * 内测包只在稳定后发 版本号跟正式版一样（装完还能装回正式版），
     * 所以内测通道判断有没有新版本看的是构建号 不是版本号。
     */
    var updateChannel by mutableStateOf(UpdateChannel.RELEASE)

    /** 首次启动引导是否走完（走完或跳过都算） */
    var onboarded by mutableStateOf(false)

    /**
     * 走完引导时的引导版本（[ONBOARD_VERSION]）
     *
     * 只看 [onboarded] 的话老用户永远进不去新引导页。引导页每改一次就把
     * ONBOARD_VERSION +1，这里对不上就重新走一遍；0 = 老版本没记过 同样重走。
     */
    var onboardVersion by mutableStateOf(0)

    /** 引导页点过「去开启」自启动。系统那边的真实开关读不准，这里只记这一笔拿来显示状态 */
    var autostartPrompted by mutableStateOf(false)

    /** 引导页点过「去开启」获取应用列表。MIUI/HyperOS 的真实开关读不准，只记这一笔用于显示 */
    var appListPrompted by mutableStateOf(false)

    /**
     * 上次校验音量键时的系统版本（见 [SystemVersion]：ROM 的 OTA 版本串，如 4.0.24.0.WOCCNXM）
     *
     * 系统升级后 /dev/input/eventN 与按键能力位都可能变 旧的校验结果不能再用，
     * 启动时发现版本对不上就作废模块里的 VOLUME_CHECK_ASSESS 并重新拉起校验面板。
     * 空串 = 没记录过（老用户升级上来）不打扰。
     */
    var volCheckedVersion by mutableStateOf("")

    /**
     * 安全模式：连续崩溃过（多半是液态玻璃这块的绘制炸了）
     * 此时关掉所有玻璃效果 让 App 至少能打开 能进设置
     */
    var safeMode by mutableStateOf(false)

    /**
     * 上次停留的一级页（0 系统界面 / 1 应用 / 2 设置）
     *
     * 冷启动从这里恢复。只记一级页：二级页仍然从一级页进去，
     * 免得异常退出后重进直接落在深层页面里找不着北。
     * 返回键的落点不受影响 仍固定回「应用」。
     */
    var lastTab by mutableStateOf(1)

    fun load(context: Context) {
        val p = context.getSharedPreferences("ui_config", Context.MODE_PRIVATE)
        enableBlur = p.getBoolean("enable_blur", true)
        // 老用户升级上来默认给标准底栏：这是新形态的默认，不认旧版留下的任何痕迹
        iosBottomBar = p.getBoolean("ios_bottom_bar", false)
        predictiveBack = p.getBoolean("predictive_back", true)
        autoCheckUpdate = p.getBoolean("auto_check_update", true)
        updateChannel = UpdateChannel.entries
            .getOrElse(p.getInt("update_channel", 0)) { UpdateChannel.RELEASE }
        // 老用户升级上来时 ui_config 里已经有键 不再弹一次引导
        // 全新安装时 prefs 是空的 才会走引导
        onboarded = p.getBoolean("onboarded", p.contains("auto_check_update"))
        onboardVersion = p.getInt("onboard_version", 0)
        autostartPrompted = p.getBoolean("autostart_prompted", false)
        appListPrompted = p.getBoolean("app_list_prompted", false)
        volCheckedVersion = p.getString("vol_checked_version", "").orEmpty()
        // 上一版只记了 SDK + Android 版本：能对上就按当前 ROM 版本认账，
        // 对不上就拿旧值当指纹（必然 != 当前）-> 升级上来照常触发一次重验
        if (volCheckedVersion.isBlank()) {
            val oldSdk = p.getInt("vol_checked_sdk", -1)
            if (oldSdk >= 0) {
                val sameAndroid = oldSdk == Build.VERSION.SDK_INT &&
                    p.getString("vol_checked_release", "").orEmpty() == Build.VERSION.RELEASE
                volCheckedVersion = if (sameAndroid) {
                    SystemVersion.fingerprint
                } else {
                    "android-$oldSdk"
                }
            }
        }
        safeMode = AppLog.safeMode()
        // 越界值（以后加页删页）一律退回「应用」
        lastTab = p.getInt("last_tab", 1).coerceIn(0, 2)
        GlassEffectState.load(context)
    }

    fun save(context: Context) {
        context.getSharedPreferences("ui_config", Context.MODE_PRIVATE).edit().apply {
            putBoolean("enable_blur", enableBlur)
            putBoolean("ios_bottom_bar", iosBottomBar)
            putBoolean("predictive_back", predictiveBack)
            putBoolean("auto_check_update", autoCheckUpdate)
            putInt("update_channel", updateChannel.ordinal)
            putBoolean("onboarded", onboarded)
            putInt("onboard_version", onboardVersion)
            putBoolean("autostart_prompted", autostartPrompted)
            putBoolean("app_list_prompted", appListPrompted)
            putString("vol_checked_version", volCheckedVersion)
            putInt("last_tab", lastTab)
        }.apply()
    }

    /** 系统版本（ROM 的 OTA 版本串）与上次校验时不一致：按键设备号可能全变了 需要重新校验 */
    fun needsVolumeRecheck(): Boolean {
        if (volCheckedVersion.isBlank()) return false
        return volCheckedVersion != SystemVersion.fingerprint
    }

    /** 记下这次校验用的系统版本 之后不再重复弹 */
    fun markVolumeChecked(context: Context) {
        volCheckedVersion = SystemVersion.fingerprint
        save(context)
    }
}

/** 主题弹窗里的第一组：明暗三档（现取现译 语言一换立即跟着换） */
private fun themeBrightnessItems(): List<String> = listOf(
    t("跟随系统", "Follow system"),
    t("浅色模式", "Light"),
    t("深色模式", "Dark"),
)

/**
 * 调色风格 / 色彩规范：与 miuix 示例 App 的 ThemePaletteStyle / ThemeColorSpec 一一对应
 * 顺序必须与枚举声明顺序相同（靠下标索引切换）
 */
private val PALETTE_STYLES = listOf(
    "TonalSpot", "Neutral", "Vibrant", "Expressive", "Rainbow",
    "FruitSalad", "Monochrome", "Fidelity", "Content",
)
private fun paletteStyleSummaries(): List<String> = listOf(
    t("经典色调（默认）", "Tonal spot (default)"),
    t("低饱和中性", "Low-saturation neutral"),
    t("高饱和鲜艳", "High-saturation vivid"),
    t("夸张表达", "Expressive"),
    t("彩虹渐变", "Rainbow"),
    t("水果拼盘", "Fruit salad"),
    t("单色", "Monochrome"),
    t("忠于原色", "Fidelity"),
    t("跟随内容取色", "Content-based"),
)

private val COLOR_SPECS = listOf("Spec2021", "Spec2025")
private fun colorSpecSummaries(): List<String> = listOf(
    "Material You 2021",
    t("Material You 2025（部分风格支持）", "Material You 2025 (some styles)"),
)

/** 与 Glasmio 官方 IosColorPicker 同一套色块（官方那份是 private，这里复制一份） */
private val ACCENT_SWATCH_GRID = listOf(
    listOf(0xFFFEFFFE, 0xFFEBEBEB, 0xFFD6D6D6, 0xFFC2C2C2, 0xFFADADAD, 0xFF999999, 0xFF858585, 0xFF707070, 0xFF5C5C5C, 0xFF474747, 0xFF333333, 0xFF000000),
    listOf(0xFF00374A, 0xFF011D57, 0xFF11053B, 0xFF2E063D, 0xFF3C071B, 0xFF5C0701, 0xFF5A1C00, 0xFF583300, 0xFF563D00, 0xFF666100, 0xFF4F5504, 0xFF263E0F),
    listOf(0xFF004D65, 0xFF012F7B, 0xFF1A0A52, 0xFF450D59, 0xFF551029, 0xFF831100, 0xFF7B2900, 0xFF7A4A00, 0xFF785800, 0xFF8D8602, 0xFF6F760A, 0xFF38571A),
    listOf(0xFF016E8F, 0xFF0042A9, 0xFF2C0977, 0xFF61187C, 0xFF791A3D, 0xFFB51A00, 0xFFAD3E00, 0xFFA96800, 0xFFA67B01, 0xFFC4BC00, 0xFF9BA50E, 0xFF4E7A27),
    listOf(0xFF008CB4, 0xFF0056D6, 0xFF371A94, 0xFF7A219E, 0xFF99244F, 0xFFE22400, 0xFFDA5100, 0xFFD38301, 0xFFD19D01, 0xFFF5EC00, 0xFFC3D117, 0xFF669D34),
    listOf(0xFF00A1D8, 0xFF0061FD, 0xFF4D22B2, 0xFF982ABC, 0xFFB92D5D, 0xFFFF4015, 0xFFFF6A00, 0xFFFFAB01, 0xFFFCC700, 0xFFFEFB41, 0xFFD9EC37, 0xFF76BB40),
    listOf(0xFF01C7FC, 0xFF3A87FD, 0xFF5E30EB, 0xFFBE38F3, 0xFFE63B7A, 0xFFFE6250, 0xFFFE8648, 0xFFFEB43F, 0xFFFECB3E, 0xFFFFF76B, 0xFFE4EF65, 0xFF96D35F),
    listOf(0xFF52D6FC, 0xFF74A7FF, 0xFF864FFD, 0xFFD357FE, 0xFFEE719E, 0xFFFF8C82, 0xFFFEA57D, 0xFFFEC777, 0xFFFED977, 0xFFFFF994, 0xFFEAF28F, 0xFFB1DD8B),
    listOf(0xFF93E3FC, 0xFFA7C6FF, 0xFFB18CFE, 0xFFE292FE, 0xFFF4A4C0, 0xFFFFB5AF, 0xFFFFC5AB, 0xFFFED9A8, 0xFFFDE4A8, 0xFFFFFBB9, 0xFFF1F7B7, 0xFFCDE8B5),
    listOf(0xFFCBF0FF, 0xFFD2E2FE, 0xFFD8C9FE, 0xFFEFCafe, 0xFFF9D3E0, 0xFFFFDAD8, 0xFFFFE2D6, 0xFFFEecd4, 0xFFFEF1D5, 0xFFFDFBDD, 0xFFF6FADB, 0xFFDEEED4),
).map { row -> row.map(::Color) }

/**
 * iOS 主题色面板：只要色块 grid，去掉官方 picker 的色带 / 滑杆两态。
 * 采样源读 App 根部统一注入的 [LocalBlurBackdrop]（页面 backdrop，可跨窗口采样）。
 */
@Composable
private fun AccentColorSheet(
    visible: Boolean,
    selectedColor: Color,
    onColorSelected: (Color) -> Unit,
    onDismiss: () -> Unit,
    title: String,
) {
    GlasmioBottomSheet(
        onDismissRequest = onDismiss,
        visible = visible,
        fitContent = true,
        title = title,
        backdrop = LocalBlurBackdrop.current,
        topBar = {
            GlasmioSheetTopToolbar(
                title = title,
                navigation = {
                    GlasmioSheetToolbarButton(onClick = onDismiss) {
                        SfIcon("xmark", t("关闭", "Close"))
                    }
                },
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(LocalGlasmioSheetContentPadding.current)
                .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            Column(Modifier.fillMaxWidth().height(296.dp).clip(RoundedCornerShape(16.dp))) {
                ACCENT_SWATCH_GRID.forEach { row ->
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        row.forEach { swatch ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                                    .background(swatch)
                                    .clickable { onColorSelected(swatch) },
                            ) {
                                if (swatch.toArgb() == selectedColor.toArgb()) {
                                    Box(Modifier.fillMaxSize().border(3.dp, Color.White))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UiSettingsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()

    val backdrop = rememberBlurBackdrop()

    // 不 remember：种子色名字现取现译 语言一换立即跟着换
    val seedItems = listOf(t("跟随壁纸", "Wallpaper")) + KeyColors.map { t(it.zh, it.en) }
    val mode = ThemeState.mode
    val monet = mode >= ThemeState.MODE_MONET_SYSTEM
    val brightnessIndex = mode % 3

    fun saveMode(value: Int) {
        ThemeState.mode = value
        ThemeState.save(context)
    }

    val select = rememberLiquidSelectState()
    val iosStyle = ThemeState.uiStyle == ThemeState.UI_STYLE_IOS

    // 自定义强调色调色盘开关（仅非莫奈模式可开）
    var showAccentPicker by remember { mutableStateOf(false) }

    if (iosStyle) {
        // iOS：主题页改用折叠大标题 + 分组列表，选项全部走菜单行
        IosPage(
            title = t("主题", "Theme"),
            onBack = onBack,
        ) {
            item {
                IosGroup {
                    IosMenuRow(
                        title = t("UI 风格", "UI style"),
                        options = listOf("HyperOS", "iOS"),
                        selectedIndex = ThemeState.uiStyle.coerceIn(0, 1),
                        onSelectedIndexChange = {
                            ThemeState.uiStyle = it
                            ThemeState.save(context)
                        },
                        showTopSeparator = false,
                    )
                    IosMenuRow(
                        title = t("主题模式", "Theme mode"),
                        options = themeBrightnessItems(),
                        selectedIndex = brightnessIndex,
                        onSelectedIndexChange = {
                            saveMode(if (monet) ThemeState.MODE_MONET_SYSTEM + it else it)
                        },
                    )
                    // 主题色：非莫奈模式才显示，点开调色盘选强调色
                    AnimatedVisibility(
                        visible = !monet,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        IosRow(
                            title = t("主题色", "Accent color"),
                            onClick = { showAccentPicker = true },
                            showTopSeparator = false,
                            trailing = {
                                Box(
                                    Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(ThemeState.accentColor)
                                        .border(1.dp, LocalGlassColors.current.separator, CircleShape),
                                )
                            },
                        )
                    }
                    IosSwitchRow(
                        title = t("莫奈取色", "Monet color"),
                        checked = monet,
                        onCheckedChange = { on ->
                            saveMode(if (on) ThemeState.MODE_MONET_SYSTEM + brightnessIndex else brightnessIndex)
                        },
                    )
                    AnimatedVisibility(
                        visible = monet,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        Column {
                            IosMenuRow(
                                title = t("种子色", "Seed color"),
                                options = seedItems,
                                selectedIndex = ThemeState.seedIndex.coerceIn(0, seedItems.size - 1),
                                onSelectedIndexChange = {
                                    ThemeState.seedIndex = it
                                    ThemeState.save(context)
                                },
                            )
                            AnimatedVisibility(
                                visible = ThemeState.seedIndex > 0,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically(),
                            ) {
                                Column {
                                    IosMenuRow(
                                        title = t("调色风格", "Palette style"),
                                        subtitle = paletteStyleSummaries()[
                                            ThemeState.paletteStyle.coerceIn(0, PALETTE_STYLES.size - 1)
                                        ],
                                        options = PALETTE_STYLES,
                                        selectedIndex = ThemeState.paletteStyle.coerceIn(0, PALETTE_STYLES.size - 1),
                                        onSelectedIndexChange = {
                                            ThemeState.paletteStyle = it
                                            ThemeState.save(context)
                                        },
                                    )
                                    IosMenuRow(
                                        title = t("色彩规范", "Color spec"),
                                        subtitle = colorSpecSummaries()[
                                            ThemeState.colorSpec.coerceIn(0, COLOR_SPECS.size - 1)
                                        ],
                                        options = COLOR_SPECS,
                                        selectedIndex = ThemeState.colorSpec.coerceIn(0, COLOR_SPECS.size - 1),
                                        onSelectedIndexChange = {
                                            ThemeState.colorSpec = it
                                            ThemeState.save(context)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                // iOS 风格的顶栏 / 底栏都固定是 Glasmio 那套，「模糊强度」只作用于
                // HyperOS 的玻璃；留在这里拉了没反应，整行不显示（miuix 分支仍保留）
                GlassDiffusionControl(
                    value = GlassEffectState.diffusion,
                    onValueChange = {
                        GlassEffectState.diffusion = it
                        GlassEffectState.save(context)
                    },
                )
            }
            item {
                IosGroup(title = t("交互", "Interaction")) {
                    IosSwitchRow(
                        title = t("预测性返回手势", "Predictive back"),
                        checked = UiConfigState.predictiveBack,
                        onCheckedChange = {
                            UiConfigState.predictiveBack = it
                            UiConfigState.save(context)
                        },
                        showTopSeparator = false,
                    )
                }
            }
        }
        // 独立调色盘：读 App 根部统一注入的 LocalBlurBackdrop，采当前页真实背景
        AccentColorSheet(
            visible = showAccentPicker,
            selectedColor = ThemeState.accentColor,
            onColorSelected = { ThemeState.setAccent(it) },
            onDismiss = {
                showAccentPicker = false
                ThemeState.save(context)
            },
            title = t("主题色", "Accent color"),
        )
        return
    }

    ScrollPage(
        title = t("主题", "Theme"),
        onBack = onBack,
        bottomPadding = stableNavigationBarHeight() + 24.dp,
        overlay = { bd -> LiquidSelectHost(select, bd) },
    ) {
                // 四样都在一张卡里：UI 风格 / 明暗三档 / 莫奈取色 / 种子色
                item {
                    SectionCard {
                        // UI 框架风格：排在最上面，和主题模式一样点开选
                        LiquidSelectPreference(
                            title = t("UI 风格", "UI style"),
                            items = listOf("HyperOS", "iOS"),
                            selectedIndex = ThemeState.uiStyle.coerceIn(0, 1),
                            onSelectedIndexChange = {
                                ThemeState.uiStyle = it
                                ThemeState.save(context)
                            },
                            state = select,
                        )
                        // 一：明暗三档
                        LiquidSelectPreference(
                            title = t("主题模式", "Theme mode"),
                            items = themeBrightnessItems(),
                            selectedIndex = brightnessIndex,
                            onSelectedIndexChange = {
                                saveMode(
                                    if (monet) ThemeState.MODE_MONET_SYSTEM + it else it,
                                )
                            },
                            state = select,
                        )
                        // 主题色：非莫奈模式才显示，点开调色盘选强调色
                        AnimatedVisibility(
                            visible = !monet,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically(),
                        ) {
                            ArrowPreference(
                                title = t("主题色", "Accent color"),
                                onClick = { showAccentPicker = true },
                                endActions = {
                                    Box(
                                        Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(ThemeState.accentColor)
                                            .border(1.dp, Color(0x33000000), CircleShape),
                                    )
                                },
                            )
                        }
                        // 二：莫奈取色
                        SwitchPreference(
                            title = t("莫奈取色", "Monet color"),
                            checked = monet,
                            onCheckedChange = { on ->
                                saveMode(
                                    if (on) ThemeState.MODE_MONET_SYSTEM + brightnessIndex
                                    else brightnessIndex,
                                )
                            },
                        )
                        // 三：种子色 跟调色风格 / 色彩规范同一张卡 莫奈关掉就一起收起
                        AnimatedVisibility(
                            visible = monet,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically(),
                        ) {
                            Column {
                                LiquidSelectPreference(
                                    title = t("种子色", "Seed color"),
                                    items = seedItems,
                                    selectedIndex = ThemeState.seedIndex
                                        .coerceIn(0, seedItems.size - 1),
                                    onSelectedIndexChange = {
                                        ThemeState.seedIndex = it
                                        ThemeState.save(context)
                                    },
                                    state = select,
                                )
                                // 调色风格 / 色彩规范只在固定取色时才有意义
                                AnimatedVisibility(
                                    visible = ThemeState.seedIndex > 0,
                                    enter = fadeIn() + expandVertically(),
                                    exit = fadeOut() + shrinkVertically(),
                                ) {
                                    Column {
                                        LiquidSelectPreference(
                                            title = t("调色风格", "Palette style"),
                                            summary = paletteStyleSummaries()[
                                                ThemeState.paletteStyle.coerceIn(
                                                    0,
                                                    PALETTE_STYLES.size - 1,
                                                )
                                            ],
                                            items = PALETTE_STYLES,
                                            selectedIndex = ThemeState.paletteStyle.coerceIn(
                                                0,
                                                PALETTE_STYLES.size - 1,
                                            ),
                                            onSelectedIndexChange = {
                                                ThemeState.paletteStyle = it
                                                ThemeState.save(context)
                                            },
                                            state = select,
                                        )
                                        LiquidSelectPreference(
                                            title = t("色彩规范", "Color spec"),
                                            summary = colorSpecSummaries()[
                                                ThemeState.colorSpec.coerceIn(
                                                    0,
                                                    COLOR_SPECS.size - 1,
                                                )
                                            ],
                                            items = COLOR_SPECS,
                                            selectedIndex = ThemeState.colorSpec.coerceIn(
                                                0,
                                                COLOR_SPECS.size - 1,
                                            ),
                                            onSelectedIndexChange = {
                                                ThemeState.colorSpec = it
                                                ThemeState.save(context)
                                            },
                                            state = select,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 底栏紧跟主题：都是外观总开关 排在玻璃效果前面
                item { SmallTitle(t("底栏", "Bottom bar")) }
                item {
                    SectionCard {
                        SwitchPreference(
                            title = t("iOS 底栏", "iOS bottom bar"),
                            checked = UiConfigState.iosBottomBar,
                            onCheckedChange = {
                                UiConfigState.iosBottomBar = it
                                UiConfigState.save(context)
                            },
                        )
                        // 折射只对液态玻璃条有意义：标准底栏有自己的模糊实现 切过去就整行收起
                        // 出现/消失与主题页种子色同款：淡入 + 垂直展开，不做瞬变
                        AnimatedVisibility(
                            visible = UiConfigState.iosBottomBar,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically(),
                        ) {
                            Column {
                                SwitchPreference(
                                    title = t("底栏折射", "Bottom bar refraction"),
                                    checked = UiConfigState.enableBlur,
                                    onCheckedChange = {
                                        UiConfigState.enableBlur = it
                                        UiConfigState.save(context)
                                    },
                                )
                            }
                        }
                    }
                }

                item { SmallTitle(t("玻璃效果", "Glass effects")) }
                item {
                    Column {
                        // 标题在卡外、滑杆裸放：原来整块塞一张卡，一行字 + 一条滑杆就把卡撑得很高
                        CardSliderPreference(
                            title = t("模糊强度", "Blur strength"),
                            value = GlassEffectState.blurScale,
                            // 出厂就是 1.0 倍
                            defaultValue = 1f,
                            onValueChange = {
                                GlassEffectState.blurScale = it
                                GlassEffectState.save(context)
                            },
                            valueRange = 0f..2f,
                            valueText = "${(GlassEffectState.blurScale * 100f).roundToInt()}%",
                            inputRange = 0f..200f,
                            toInput = { it * 100f },
                            fromInput = { it / 100f },
                            inputUnit = "%",
                        )
                    }
                }

                item { SmallTitle(t("交互", "Interaction")) }
                item {
                    SectionCard {
                        SwitchPreference(
                            title = t("预测性返回手势", "Predictive back"),
                            checked = UiConfigState.predictiveBack,
                            onCheckedChange = {
                                UiConfigState.predictiveBack = it
                                UiConfigState.save(context)
                            },
                        )
                    }
                }
            }

        // miuix 调色盘：官方 ColorPalette（色块图），放在统一玻璃底部面板里
        GlassSheet(
            show = showAccentPicker,
            onDismissRequest = {
                showAccentPicker = false
                ThemeState.save(context)
            },
            title = t("主题色", "Accent color"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        ) {
            ColorPalette(
                color = ThemeState.accentColor,
                onColorChanged = { ThemeState.setAccent(it) },
            )
        }
}

/**
 * 玻璃浓度：卡内一行标题 + 滑杆，滑杆两端各一个「透明 / 着色」图示。
 *
 * 滑杆直接放进 [IosGroup]，采样源由分组自带的 `IosGlassScope` 提供 ——
 * 与 Glasmio 官方 demo 同一形态。别再给滑杆单独套 `GlasmioBackdropHost`：
 * 那个宿主会在自己的范围里铺一层不透明底色，卡片上会多出一块颜色不一样的矩形。
 */
@Composable
private fun GlassDiffusionControl(
    value: Float,
    onValueChange: (Float) -> Unit,
) {
    val colors = LocalGlassColors.current
    IosGroup {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                text = t("玻璃浓度", "Glass diffusion"),
                style = IosTypography.body,
                color = colors.content,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassGlyph(filled = false, color = colors.secondaryContent)
                Spacer(Modifier.width(12.dp))
                GlasmioSlider(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp),
                )
                Spacer(Modifier.width(12.dp))
                GlassGlyph(filled = true, color = colors.secondaryContent)
            }
        }
    }
}

/** 滑杆两端的小图示：空心 = 透明，实心 = 着色 */
@Composable
private fun GlassGlyph(filled: Boolean, color: Color) {
    Canvas(Modifier.size(18.dp)) {
        val stroke = size.minDimension * 0.10f
        val radius = CornerRadius(size.minDimension * 0.26f)
        if (filled) {
            drawRoundRect(color = color, cornerRadius = radius)
        } else {
            val inset = stroke / 2f
            drawRoundRect(
                color = color,
                topLeft = Offset(inset, inset),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = radius,
                style = Stroke(width = stroke),
            )
        }
    }
}
