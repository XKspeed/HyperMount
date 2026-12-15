package com.xkspeed.HyperMount.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kyant.backdrop.Backdrop
import com.kyant.shapes.Capsule
import com.xkspeed.HyperMount.ui.Locate
import com.xkspeed.HyperMount.ui.LocateTarget
import com.xkspeed.HyperMount.ui.UiConfigState
import com.xkspeed.HyperMount.ui.ios.AppDialogButton
import com.xkspeed.HyperMount.ui.ios.AppDialogRole
import com.xkspeed.HyperMount.ThemeState
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.component.glass.bottomBarTopOffset
import com.xkspeed.HyperMount.ui.component.glass.frostedCapsule
import com.xkspeed.HyperMount.ui.component.glass.glassCapsule
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.xkspeed.HyperMount.ui.util.g2RectPath
import com.xkspeed.HyperMount.ui.util.g2Shape
import com.xkspeed.HyperMount.ui.util.g2Capsule
import top.yukonga.miuix.kmp.icon.symbol.Back
import com.xkspeed.HyperMount.ui.util.symbolPainter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.graphicsLayer
import com.xkspeed.HyperMount.ui.component.LocalGlassBackdrop
import com.xkspeed.HyperMount.ui.ios.KyantBackdropAdapter
import com.xkspeed.HyperMount.ui.component.LocalPageBackdrop
import com.xkspeed.HyperMount.ui.component.OverlayEntry
import com.xkspeed.HyperMount.ui.component.OverlayHost
import com.xkspeed.HyperMount.ui.component.glass.ScrimBackdrop
import com.xkspeed.HyperMount.ui.component.glass.glassBlurScale
import com.xkspeed.HyperMount.ui.util.isInDarkTheme
import top.yukonga.miuix.kmp.blur.Backdrop as MiuixBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialogDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassShape

/**
 * 分组卡片
 *
 * 里面直接放 Miuix 的 Preference 组件：它们自带 insideMargin
 * 这里再补水平内边距会变成双重缩进
 * 自定义内容（InfoRow 之类）自己负责留白
 *
 * 定位高亮优先加在具体那一行上（[locateHighlight]）；整卡描边只留给「卡里就一行」的场合。
 */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    /** 大于 0 时闪一次主色描边：卡里只有一行内容时用它，2 秒渐隐 */
    highlight: Int = 0,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glow = remember { Animatable(0f) }
    LaunchedEffect(highlight) {
        if (highlight > 0) {
            glow.snapTo(1f)
            glow.animateTo(0f, tween(durationMillis = 2000, easing = LinearEasing))
        }
    }
    val accent = MiuixTheme.colorScheme.primary
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .drawWithContent {
                drawContent()
                if (glow.value > 0f) {
                    val stroke = 2.dp.toPx()
                    val path = g2RectPath(
                        size = Size(size.width - stroke, size.height - stroke),
                        radius = 16.dp,
                        layoutDirection = layoutDirection,
                        density = this,
                    )
                    path.translate(Offset(stroke / 2f, stroke / 2f))
                    drawPath(
                        path = path,
                        color = accent.copy(alpha = glow.value),
                        style = Stroke(width = stroke),
                    )
                }
            },
    ) {
        content()
    }
}

/**
 * 定位高亮：给**某一行**铺一层主色底（2 秒渐隐）
 *
 * 拦截提示说「先选待测界面」时，只亮那一行，不把整张卡圈起来——
 * 一张卡里往往并排放着救砖 / 待测好几行，整卡高亮看不出到底该点哪个。
 * 只在 [Locate.flashTarget] 指向自己时才闪；同一个目标再点一次（[Locate.flash] 变化）会重放。
 */
@Composable
fun Modifier.locateHighlight(target: LocateTarget): Modifier {
    val glow = remember { Animatable(0f) }
    val active = Locate.flashTarget == target
    LaunchedEffect(Locate.flash, active) {
        if (!active) {
            glow.snapTo(0f)
            return@LaunchedEffect
        }
        glow.snapTo(1f)
        glow.animateTo(0f, tween(durationMillis = 2000, easing = LinearEasing))
        // 播完就摘掉目标：页面重组（切页回来、列表重绘）时不再重放
        Locate.clear(target)
    }
    val accent = MiuixTheme.colorScheme.primary
    return drawBehind {
        val alpha = glow.value
        if (alpha > 0.001f) {
            drawPath(
                path = g2RectPath(size, 14.dp, layoutDirection, this),
                color = accent.copy(alpha = 0.16f * alpha),
            )
        }
    }
}

/** 通用列表行（文件选择器用）：标题 + 副标题 + 尾部 */
@Composable
fun ListRow(
    title: String,
    subtitle: String = "",
    trailing: String = "",
    onClick: (() -> Unit)? = null,
) {
    val modifier = Modifier
        .fillMaxWidth()
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(horizontal = 16.dp, vertical = 13.dp)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MiuixTheme.textStyles.main, maxLines = 1)
            if (subtitle.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.subtitle,
                    maxLines = 1,
                )
            }
        }
        if (trailing.isNotEmpty()) {
            Spacer(Modifier.width(12.dp))
            Text(
                trailing,
                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                style = MiuixTheme.textStyles.subtitle,
            )
        }
    }
}

/** 信息行：左标签右值 */
@Composable
fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp)) {
        Text(
            label,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.subtitle,
            modifier = Modifier.width(84.dp),
        )
        Text(value, style = MiuixTheme.textStyles.main)
    }
}

/**
 * 步进器：标题 + 当前值 + 减/加
 * Miuix 没有现成的 Stepper 这里用两个圆钮拼 视觉和 Preference 行一致
 */
@Composable
fun StepperRow(
    title: String,
    value: Int,
    unit: String,
    range: IntRange,
    step: Int = 1,
    summary: String? = null,
    onChange: (Int) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MiuixTheme.textStyles.main)
            if (!summary.isNullOrEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    summary,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.subtitle,
                )
            }
        }
        StepButton("−", enabled = value - step >= range.first) { onChange(value - step) }
        Box(Modifier.width(62.dp), contentAlignment = Alignment.Center) {
            Text("$value $unit", style = MiuixTheme.textStyles.main)
        }
        StepButton("+", enabled = value + step <= range.last) { onChange(value + step) }
    }
}

@Composable
private fun StepButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(g2Capsule())
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MiuixTheme.textStyles.main,
            color = if (enabled) MiuixTheme.colorScheme.onSurface
            else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

/** 状态圆点 */
@Composable
fun StatusDot(color: androidx.compose.ui.graphics.Color, size: Int = 9) {
    Box(
        Modifier
            .size(size.dp)
            .clip(g2Capsule())
            .background(color)
    )
}

/**
 * Miuix 风格对话框（根层玻璃）
 *
 * 和 [com.xkspeed.HyperMount.ui.component.GlassSheet] 一样走 [OverlayHost]：只有回到页面根层，
 * 才能采到页面 backdrop、做出与 miuix GlassDialog 同一套的玻璃
 * （60dp 模糊 + 0.72 表面 + bloom 描边）。
 */
@Composable
fun MiuixDialog(
    title: String,
    onDismiss: () -> Unit,
    visible: Boolean = true,
    message: String? = null,
    buttons: List<AppDialogButton> = emptyList(),
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val entry = remember { OverlayEntry() }
    // 页面里调用时用页面的采样层；App 根层调用（无 root 提示）退回最近登记的那份
    val pageBackdrop = LocalPageBackdrop.current ?: OverlayHost.backdrop
    // 对话框材质改走 miuix 官方 glass，用页面级 miuix 采样层
    val glassBackdrop = LocalGlassBackdrop.current

    DisposableEffect(Unit) {
        onDispose { if (OverlayHost.dialog === entry) OverlayHost.dialog = null }
    }

    SideEffect {
        if (visible) {
            OverlayHost.dialog = entry
            entry.update {
                DialogWindow(
                    title = title,
                    message = message,
                    buttons = buttons,
                    backdrop = pageBackdrop,
                    glassBackdrop = glassBackdrop,
                    dismissOnBackPress = dismissOnBackPress,
                    dismissOnClickOutside = dismissOnClickOutside,
                    onDismiss = onDismiss,
                    content = content,
                )
            }
        } else if (OverlayHost.dialog === entry) {
            OverlayHost.dialog = null
        }
    }
}

@Composable
private fun DialogWindow(
    title: String,
    message: String?,
    buttons: List<AppDialogButton>,
    backdrop: Backdrop?,
    glassBackdrop: MiuixBackdrop?,
    dismissOnBackPress: Boolean,
    dismissOnClickOutside: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(enabled = dismissOnBackPress) { onDismiss() }

    val isLight = !isInDarkTheme()
    val shape = remember { g2Shape(28.dp) }
    val surfaceColor =
        if (isLight) Color.White.copy(alpha = 0.72f) else Color(0xFF1C1C1E).copy(alpha = 0.72f)

    // 官方玻璃材质：与真 GlassDialog 同一套 material/stroke/shape
    val glassShape = remember { GlassShape(28.dp) }
    val dialogMaterial = GlassDialogDefaults.material().let {
        it.copy(blurRadius = (it.blurRadius.value * glassBlurScale).dp)
    }
    val dialogStroke = GlassDialogDefaults.stroke()
    val dialogFallback = remember(surfaceColor) {
        Modifier.clip(glassShape).background(surfaceColor)
    }
    // 与官方 glassDialogSurface 一致：采样前先叠一层窗口遮罩色再模糊，
    // 透出来的底色才和外面那层 20% 黑一致（不叠的话玻璃偏亮、像没采样）
    val effectiveBackdrop = remember(glassBackdrop) {
        glassBackdrop?.let { ScrimBackdrop(it, Color(0x33000000)) }
    }

    // 底部弹窗：从屏幕下方滑入淡入，跟 miuix GlassBottomSheet 观感一致
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(220)) }
    val density = LocalDensity.current
    val slidePx = with(density) { 48.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = appear.value }
            .background(Color.Black.copy(alpha = 0.2f))
            .clickable(
                enabled = dismissOnClickOutside,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        // 贴底：澎湃 OS 的对话框从底部弹出，不是居中的卡片
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // 左右留边距、底部避让手势条；贴底后按钮不会被导航条挡住
                .padding(start = 16.dp, end = 16.dp, bottom = 20.dp)
                .navigationBarsPadding()
                .graphicsLayer {
                    translationY = (1f - appear.value) * slidePx
                }
                // 官方玻璃材质：与真 GlassDialog 同一套；glassPanel 自带阴影与实色 fallback
                .then(
                    Modifier.glassPanel(
                        backdrop = effectiveBackdrop,
                        shape = glassShape,
                        material = dialogMaterial,
                        stroke = dialogStroke,
                        shading = false,
                        fallback = dialogFallback,
                    )
                )
                .clip(shape)
                // 吃掉点击，别穿透到遮罩
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            Column {
                Text(title, style = MiuixTheme.textStyles.title2, fontWeight = FontWeight.SemiBold)
                if (message != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        message,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.subtitle,
                    )
                }
                Spacer(Modifier.height(14.dp))
                content()
                if (buttons.isNotEmpty()) {
                    Spacer(Modifier.height(20.dp))
                    Row(Modifier.fillMaxWidth()) {
                        buttons.forEachIndexed { index, button ->
                            if (index > 0) Spacer(Modifier.width(12.dp))
                            TextButton(
                                text = button.label,
                                onClick = button.onClick,
                                enabled = button.enabled,
                                modifier = Modifier.weight(1f),
                                // miuix 习惯：只有「取消」用次级色，其余（含删除）都是主色按钮
                                colors = if (button.role == AppDialogRole.Cancel) {
                                    ButtonDefaults.textButtonColors()
                                } else {
                                    ButtonDefaults.textButtonColorsPrimary()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DialogActions(
    confirmText: String = t("确定", "OK"),
    onConfirm: () -> Unit,
    cancelText: String = t("取消", "Cancel"),
    onCancel: () -> Unit,
) {
    Spacer(Modifier.height(18.dp))
    HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine)
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Button(onClick = onCancel) { Text(cancelText) }
        Spacer(Modifier.width(8.dp))
        Button(onClick = onConfirm) { Text(confirmText) }
    }
}

/** 顶栏返回按钮：用 Miuix 自带的返回箭头 RTL 下会自动镜像 */
@Composable
fun BackIcon(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(modifier = modifier, onClick = onClick) {
        Icon(
            painter = symbolPainter(MiuixIcons.Symbol.Back),
            contentDescription = t("返回", "Back"),
            tint = MiuixTheme.colorScheme.onBackground,
        )
    }
}

/**
 * 页面底部的操作条：一条悬浮胶囊
 *
 * 只有一张卡，按状态换文案与点击行为：空闲是「开始测试」，真正跑起来之后同一条卡变成「停止」。
 * 启动中的过渡态显示「启动中…」并禁用，避免连点两次。
 * 「停止」只是文字换成 error 色，卡片材质与普通卡片完全一样。
 *
 * 空闲时不是常驻：待测文件没选之前整条不出现（[ready]），选了才从底栏后面滑上来。
 * 运行中 / 启动中一定要留着 —— 否则开跑之后按钮消失，就没地方点「停止」了。
 *
 * 浮动在列表之上、底栏之上，不跟着列表滚：
 * - 位置相对**实测的底栏顶边**（[bottomBarTopOffset]）：标准条贴底、悬浮条还多一层 inset，
 *   写死 64/70 一换样式就错位
 * - 材质跟当前底栏走：标准底栏用实心 surfaceContainer（就是应用里其它卡片的颜色，
 *   背景是 surface，压上去才看得出是张卡）；液态胶囊底栏走 [glassCapsule] / [frostedCapsule]
 *   与底栏同一块料（玻璃开着是玻璃，关掉是磨砂）
 * - 拿不到 backdrop（安全模式 / 页面没给）时退回实心 surface 卡片
 *
 * 高度变化（按钮文案换行之类）不影响布局：列表的底部间距由调用方单独给。
 * Snackbar 定位要用 [BottomActionCardHeight] / [BottomActionBarGap] 算，别另写数字。
 */
@Composable
fun BoxScope.BottomActions(
    backdrop: Backdrop?,
    running: Boolean,
    busy: Boolean,
    ready: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val glass = backdrop != null && !UiConfigState.safeMode

    AnimatedVisibility(
        visible = running || busy || ready,
        modifier = Modifier.align(Alignment.BottomCenter),
        // 从底栏后面升起来，曲线与缓存页删除条同一组阻尼
        enter = slideInVertically(animationSpec = ActionSlideSpring) { it } +
            fadeIn(tween(140)),
        exit = slideOutVertically(animationSpec = ActionSlideSpring) { it } +
            fadeOut(tween(120)),
    ) {
        // 模糊渐显：出现时先糊后清，退场再糊回去
        val blurRadius by transition.animateDp(
            transitionSpec = { ActionBlurSpring },
            label = "actionBlur",
        ) { state -> if (state == EnterExitState.Visible) 0.dp else ActionBlurRadius }

        Row(
            modifier = Modifier
                // 宽度与底栏一致（93%） 左右边缘对齐
                .fillMaxWidth(0.93f)
                // 底栏顶边已含系统导航条，这里只需再让开底栏本身
                .padding(bottom = bottomBarTopOffset() + BottomActionBarGap)
                .blur(blurRadius, BlurredEdgeTreatment.Unbounded),
        ) {
            ActionCard(
                backdrop = if (glass) backdrop else null,
                label = when {
                    busy -> t("启动中…", "Starting…")
                    running -> t("停止", "Stop")
                    else -> t("开始测试", "Start test")
                },
                enabled = !busy,
                tone = if (running) ActionTone.Danger else ActionTone.Accent,
                onClick = if (running) onStop else onStart,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * 操作条进出的阻尼：与缓存页删除条 / 上限滑条同一组（0.86 / 380）
 *
 * 位移动画要 IntOffset、模糊要 Dp，类型不同没法共用一个对象，所以各留一份，
 * 改的时候两条一起改。
 */
private val ActionSlideSpring = spring<IntOffset>(dampingRatio = 0.86f, stiffness = 380f)
private val ActionBlurSpring = spring<Dp>(dampingRatio = 0.86f, stiffness = 380f)

/** 入场起手的模糊半径：够糊、又不至于糊成一团认不出是张卡 */
private val ActionBlurRadius = 18.dp

/** 操作卡高度：调用方（Snackbar 定位）也算这份值，别各写各的 */
val BottomActionCardHeight = 52.dp
/** 卡片与底栏之间留的空 */
val BottomActionBarGap = 10.dp
private val ActionCardShape = Capsule()

/** 操作卡文字配色：主操作走主题色，停止只把文字换成红色，卡片材质不变 */
private enum class ActionTone { Accent, Danger }

/**
 * 单张操作卡：材质跟着当前底栏走，看着才是同一套
 *
 * - 液态胶囊底栏：玻璃开着走 [glassCapsule]（blur 4dp + 折射透镜 + 内阴影，与底栏容器同参数）；
 *   玻璃关掉走 [frostedCapsule]（磨砂 12dp）。两者都带黑色环绕描边 + 白提亮高光
 * - 标准底栏：底栏是一条平面磨砂条，卡片就用应用里其它卡片的 surfaceContainer 实心
 *   （页面底层是 surface，这里实心提一层才看得出是张卡；不能跟着底栏做半透明，
 *   深色下会和纯黑背景糊成一片，只剩文字悬空）
 */
@Composable
private fun ActionCard(
    backdrop: Backdrop?,
    label: String,
    enabled: Boolean,
    tone: ActionTone,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // iOS 风格：和底栏同一块料 —— Glasmio 玻璃胶囊 + 强调色文字。
    // miuix 那套 glassCapsule 是 kyant 采样的材质，与 iOS 底栏（GlasmioNavigationBar）不是同一套，
    // 摆在一起会一块更实、一块更透。
    if (ThemeState.uiStyle == ThemeState.UI_STYLE_IOS) {
        val colors = LocalGlassColors.current
        // 采样源用页面传下来的那份（ScrollPage 的列表层）：玻璃才会真模糊、
        // 跟「玻璃浓度」一起变。之前用纯色画布兜底，模糊一块纯色等于没糊，
        // 看起来就是一块实心胶囊。操作条画在录制层之外，不会自采样。
        val pageBackdrop = remember(backdrop) {
            backdrop?.let { KyantBackdropAdapter(it) }
        }
        val fallback = rememberCanvasBackdrop(colors.groupedBackground)
        GlasmioButton(
            onClick = onClick,
            modifier = modifier,
            backdrop = pageBackdrop ?: fallback,
            enabled = enabled,
            size = GlasmioButtonSize.Large,
        ) {
            // GlasmioButton 的内容默认左对齐（Row 只有内边距），这里撑满后居中
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = label,
                    color = if (tone == ActionTone.Danger) colors.destructive else colors.accent,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        return
    }

    val content = when (tone) {
        ActionTone.Accent -> MiuixTheme.colorScheme.primary
        ActionTone.Danger -> MiuixTheme.colorScheme.error
    }
    val solid = MiuixTheme.colorScheme.surfaceContainer
    Box(
        modifier = modifier
            .height(BottomActionCardHeight)
            .then(
                when {
                    backdrop == null -> Modifier.background(solid, ActionCardShape)
                    // 液态胶囊底栏：卡片用同一块料 —— 玻璃开着走玻璃（折射 + 同一套描边高光），
                    // 关掉才退回磨砂
                    UiConfigState.iosBottomBar ->
                        if (UiConfigState.enableBlur) Modifier.glassCapsule(backdrop, ActionCardShape)
                        else Modifier.frostedCapsule(backdrop, ActionCardShape)
                    // 标准底栏：实心卡片，不带描边与投影
                    else -> Modifier.background(solid, ActionCardShape)
                }
            ),
    ) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.fillMaxSize(),
            cornerRadius = 26.dp,
            colors = ButtonDefaults.buttonColors(
                color = Color.Transparent,
                disabledColor = Color.Transparent,
                contentColor = content,
                disabledContentColor = content.copy(alpha = 0.38f),
            ),
            insideMargin = PaddingValues(horizontal = 8.dp),
        ) {
            Text(label)
        }
    }
}
