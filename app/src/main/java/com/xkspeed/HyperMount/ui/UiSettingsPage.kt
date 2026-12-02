package com.xkspeed.HyperMount.ui

import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import com.xkspeed.HyperMount.ui.component.glass.GlassEffectState
import com.xkspeed.HyperMount.ui.component.glass.ScrollPage
import com.xkspeed.HyperMount.ui.components.BackIcon
import com.xkspeed.HyperMount.ui.components.SectionCard
import com.xkspeed.HyperMount.ui.components.SliderInputPreference
import com.xkspeed.HyperMount.ui.util.pageContentPadding
import com.xkspeed.HyperMount.ui.util.pageScrollModifiers
import com.xkspeed.HyperMount.ui.util.rememberBlurBackdrop
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.SwitchPreference
import com.xkspeed.HyperMount.ui.components.LiquidSelectHost
import com.xkspeed.HyperMount.ui.components.LiquidSelectPreference
import com.xkspeed.HyperMount.ui.components.rememberLiquidSelectState
import top.yukonga.miuix.kmp.theme.MiuixTheme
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

    ScrollPage(
        title = t("主题", "Theme"),
        onBack = onBack,
        bottomPadding = stableNavigationBarHeight() + 24.dp,
        overlay = { bd -> LiquidSelectHost(select, bd) },
    ) {
                // 三样都在一张卡里：明暗三档 / 莫奈取色 / 种子色
                item {
                    SectionCard {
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
                    SectionCard {
                        SliderInputPreference(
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
                        BasicComponent(
                            title = t("重置", "Reset"),
                            onClick = {
                                GlassEffectState.blurScale = 1f
                                GlassEffectState.save(context)
                            },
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

}
