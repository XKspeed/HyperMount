package com.xkspeed.HyperMount.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.xkspeed.HyperMount.ui.components.SectionCard
import com.xkspeed.HyperMount.ThemeState
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.component.glass.ScrollPage
import com.xkspeed.HyperMount.ui.ios.IosGroup
import com.xkspeed.HyperMount.ui.ios.IosPage
import com.xkspeed.HyperMount.ui.ios.IosRow
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference

/**
 * 第三方开源依赖清单（二级界面）
 *
 * 从关于页的「第三方许可证」进入 每个库一行 点击跳官网
 * 清单内容对齐 apkeditormiuix 的致谢页写法（框架 → 工具） 并补上本项目实际用到、
 * 但 apkeditor 没有的库：kyant 系列、libsu
 *
 * 移植来源不在这里，单独放在「移植参考」页（见 PortingReferencePage）
 * 说明：玻璃组件（顶栏/底栏液态玻璃）移植自 Sonify，实际源自 NexioSchedule 的 AGPL-3.0 实现
 * 引导页的光晕着色器原文取自 HyperCeiler（AGPL-3.0），故两条都列在末尾
 * 故本应用整体以 AGPL-3.0 发布（见仓库根目录 LICENSE）
 */
private data class OssLibrary(
    val name: String,
    val version: String,
    val license: String,
    val website: String,
)

@Composable
fun ThirdPartyLicensesPage(
    onBack: () -> Unit,
    onOpenPorting: () -> Unit = {},
) {
    val uriHandler = LocalUriHandler.current
    val libraries = listOf(
        OssLibrary(
            name = "Jetpack Compose",
            version = t("1.11.x（由 Miuix 传递）", "1.11.x (via Miuix)"),
            license = "Apache-2.0",
            website = "https://developer.android.com/jetpack/androidx/releases/compose",
        ),
        OssLibrary(
            name = "Kotlin Coroutines",
            version = "1.11.0",
            license = "Apache-2.0",
            website = "https://github.com/Kotlin/kotlinx.coroutines",
        ),
        OssLibrary(
            name = "KotlinX Serialization",
            version = "1.7.3",
            license = "Apache-2.0",
            website = "https://github.com/Kotlin/kotlinx.serialization",
        ),
        OssLibrary(
            name = "AndroidX Activity Compose",
            version = "1.13.0",
            license = "Apache-2.0",
            website = "https://developer.android.com/jetpack/androidx/releases/activity",
        ),
        OssLibrary(
            name = "Navigation Event",
            version = "1.1.2",
            license = "Apache-2.0",
            website = "https://developer.android.com/jetpack/androidx/releases/navigationevent",
        ),
        OssLibrary(
            name = "Miuix",
            version = t("0.9.5-rc04（含内嵌导航）", "0.9.5-rc04 (with embedded navigation)"),
            license = "Apache-2.0",
            website = "https://github.com/compose-miuix-ui/miuix",
        ),
        OssLibrary(
            name = "Glasmio",
            version = t("0.1.6（iOS 风格界面）", "0.1.6 (iOS-style UI)"),
            license = "Apache-2.0",
            website = "https://github.com/neoruaa/Glasmio",
        ),
        OssLibrary(
            name = "kyant backdrop",
            version = "1.0.5",
            license = "Apache-2.0",
            website = "https://github.com/Kyant0/AndroidLiquidGlass",
        ),
        OssLibrary(
            name = "Kyant Shapes",
            version = t("1.2.1（G2 连续曲率圆角）", "1.2.1 (G2 continuous corners)"),
            license = "Apache-2.0",
            website = "https://github.com/Kyant0/Shapes",
        ),
        OssLibrary(
            name = "libsu",
            version = "6.0.0",
            license = "Apache-2.0",
            website = "https://github.com/topjohnwu/libsu",
        ),
        OssLibrary(
            name = "7-Zip JBinding",
            version = t("16.02-2.03（快照 7z 导出）", "16.02-2.03 (7z export)"),
            license = "LGPL-2.1",
            website = "https://github.com/omicronapps/7-Zip-JBinding-4Android",
        ),
        OssLibrary(
            name = "HyperCeiler",
            version = t("2.10.166（引导页着色器）", "2.10.166 (onboarding shader)"),
            license = "AGPL-3.0",
            website = "https://github.com/ReChronoRain/HyperCeiler",
        ),
    )

    if (ThemeState.uiStyle == ThemeState.UI_STYLE_IOS) {
        IosPage(title = t("第三方许可证", "Third-party licenses"), onBack = onBack) {
            item {
                IosGroup(title = t("开源依赖", "Open-source dependencies")) {
                    libraries.forEachIndexed { index, lib ->
                        IosRow(
                            title = lib.name,
                            subtitle = "${lib.version} · ${lib.license}",
                            onClick = {
                                runCatching { uriHandler.openUri(lib.website) }
                            },
                            showTopSeparator = index > 0,
                        )
                    }
                }
            }
            item {
                IosGroup {
                    IosRow(
                        title = t("移植参考", "Porting notes"),
                        onClick = onOpenPorting,
                        showTopSeparator = false,
                    )
                }
            }
        }
        return
    }

    ScrollPage(
        title = t("第三方许可证", "Third-party licenses"),
        onBack = onBack,
        bottomPadding = 16.dp,
    ) {
        item { SmallTitle(t("开源依赖", "Open-source dependencies")) }
        libraries.forEach { lib ->
            item {
                SectionCard {
                    ArrowPreference(
                        title = lib.name,
                        summary = "${lib.version} · ${lib.license}",
                        onClick = {
                            runCatching { uriHandler.openUri(lib.website) }
                        },
                    )
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }

        item {
            SectionCard {
                ArrowPreference(
                    title = t("移植参考", "Porting notes"),
                    onClick = onOpenPorting,
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}
