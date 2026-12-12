package com.xkspeed.HyperMount.ui.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.icons.GlasmioIconResolver

/**
 * 把 Glasmio 组件要的 `SfSymbol` 名字指到我们自己的矢量图。
 *
 * 官方的底栏 `GlasmioNavigationBar` 只收 `GlasmioTabItem(symbol = SfSymbol.Xxx)`，
 * 而 `SfIcon` 在拿不到 SF Symbols 资源时会先问宿主提供的 resolver
 * （README：宿主可以通过 `GlasmioIconResolver` 提供自己的矢量图标）。
 *
 * 所以这里只认我们底栏用到的三个名字，其余返回 null：
 * 由库自己退回 Material 兜底图标，不需要打包 72MB 的 `.sfc` 资源。
 */
@Composable
fun rememberHyperMountIconResolver(
    systemUi: ImageVector,
    component: ImageVector,
    settings: ImageVector,
): GlasmioIconResolver = remember(systemUi, component, settings) {
    GlasmioIconResolver { name ->
        when (name) {
            // SfSymbol.SquareStack —— 系统界面（九宫格）
            "square.stack" -> systemUi
            // SfSymbol.Layers —— 组件（立方体）
            "square.3.layers.3d" -> component
            // SfSymbol.Gearshape —— 设置（扳手）
            "gearshape" -> settings
            // 下拉行的上下双箭头：官方 Pop-up Button 用 SF Symbol 的合成字形，
            // .sfc 资源被剥离后不指过来就只剩一个（或退化成 Material 单箭头）
            "chevron.up.chevron.down" -> ChevronUpDown
            else -> null
        }
    }
}

/**
 * `chevron.up.chevron.down` 的矢量版。
 *
 * 画布取 14 × 18：PopUpButton 给图标槽的约束就是
 * `size(width = 14.dp, height = 18.dp)`，Icon 会按内在尺寸等比缩放，
 * 画布和槽一致才是 1:1，不会因为 18 方形画布被压成 14 见方而变细。
 * 内容宽 9.2dp、水平居中，与示例那枚字形一样宽。
 */
private val ChevronUpDown: ImageVector by lazy {
    ImageVector.Builder(
        name = "ChevronUpDown",
        defaultWidth = 14.dp,
        defaultHeight = 18.dp,
        viewportWidth = 14f,
        viewportHeight = 18f,
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.6f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            // 上：顶点 2.6、两条尾端落在 7.2
            moveTo(2.4f, 7.2f)
            lineTo(7f, 2.6f)
            lineTo(11.6f, 7.2f)
            // 下：尾端 10.8、顶点 15.4
            // 上下尾端相距 3.6，减掉两侧各 0.8 的圆头描边，可见缝隙约 2dp ——
            // 贴着画（尾端只差 1.6）会被描边吃掉，看着像一根连着的折线
            moveTo(2.4f, 10.8f)
            lineTo(7f, 15.4f)
            lineTo(11.6f, 10.8f)
        }
    }.build()
}
