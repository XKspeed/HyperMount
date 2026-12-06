package com.xkspeed.HyperMount.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.xkspeed.HyperMount.core.AppLog
import com.xkspeed.HyperMount.core.Module
import com.xkspeed.HyperMount.i18n.t
import com.xkspeed.HyperMount.ui.util.pageBackgroundColor
import com.xkspeed.HyperMount.ui.util.stableNavigationBarsPadding
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 音量校验的四个阶段。Failed 归到「未校验」那一档显示，卡片回到「开始校验」可重试。 */
private enum class VolPhase {
    Idle, WaitingUp, WaitingDown, Passed, Failed,
}

/**
 * 音量键校验（设置页进入 + OOBE 共用）
 *
 * 版式照引导页其他步骤页（[StepScaffold]）：玻璃返回键 + 居中图示 + 32sp 状态标题，
 * 底部一颗和引导页同规格的胶囊按钮。图标长宽比引导页的 70dp 放大一倍（140dp）。
 *
 * 图标动画（全程 primary 蓝，喇叭 / 三弧 / 符号 / 勾都画在同一个 viewport 坐标系）：
 * - 未校验：喇叭 + 三条声波弧
 * - 开始校验：三条弧向喇叭头收缩、消失，+ 号从喇叭口位置放大出现
 * - 识别到音量+：+ 的竖线收成 −
 * - 校验通过：一个圆环从上方绕旋落到中央，接着一个勾从左到右画出，位置不变
 *
 * @param onPassed 校验通过且配置写好后的回调：设置页刷新状态，OOBE 进下一步
 * @param onSkip OOBE 专用的「跳过校验」文字入口；设置页传 null 不显示
 * @param alreadyPassed 之前已经校验过（系统版本没变）：直接显示「已校验完成」，点继续即可；强制重验时传 false
 * @param stale 校验过、但系统版本已经变了：标题先显示「校验已过时」，要求重新校验
 */
@Composable
fun VolumeTest(
    onBack: () -> Unit,
    onPassed: () -> Unit,
    modifier: Modifier = Modifier,
    onSkip: (() -> Unit)? = null,
    alreadyPassed: Boolean = false,
    stale: Boolean = false,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf(if (alreadyPassed) VolPhase.Passed else VolPhase.Idle) }
    // 过时提示只在还没重新校验时显示；一点「开始校验」就回到正常的未校验文案
    var wasStale by remember { mutableStateOf(stale) }
    var job by remember { mutableStateOf<Job?>(null) }
    // 取消动作单独记一笔：快速「取消 → 开始」时要等它落地，否则 cancel 命令会
    // 排到新的 probe 后面，把刚起来的探测进程杀掉
    var cancelJob by remember { mutableStateOf<Job?>(null) }
    // 世代令牌：取消/重开会 +1，旧协程从阻塞的 Root.exec 返回后据此丢弃结果，不再覆盖新状态
    var generation by remember { mutableIntStateOf(0) }

    // 图标动画的四段进度：
    // arcCollapse 1=三条弧展开、0=收缩进喇叭头；signAppear 0→1=+ 号放大出现
    // minusProgress 0=+、1=−；circleSpin 0→1=成功圆环从上方绕旋落下；checkDraw 0→1=勾从左到右画出
    val arcCollapse = remember { Animatable(1f) }
    val signAppear = remember { Animatable(0f) }
    val minusProgress = remember { Animatable(0f) }
    val circleSpin = remember { Animatable(0f) }
    val checkDraw = remember { Animatable(0f) }

    val running = phase == VolPhase.WaitingUp || phase == VolPhase.WaitingDown

    // 每轮开始把动画状态硬复位到「未校验」，避免上一轮残留的减号/勾闪出来
    suspend fun resetGlyph() {
        arcCollapse.snapTo(1f)
        signAppear.snapTo(0f)
        minusProgress.snapTo(0f)
        circleSpin.snapTo(0f)
        checkDraw.snapTo(0f)
    }

    LaunchedEffect(phase) {
        when (phase) {
            VolPhase.Idle, VolPhase.Failed -> launch {
                signAppear.animateTo(0f, tween(150))
                minusProgress.snapTo(0f)
                circleSpin.snapTo(0f)
                checkDraw.snapTo(0f)
                arcCollapse.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
            }
            VolPhase.WaitingUp -> launch {
                // 强制从头开始：三弧先展开再收缩，加号一定从 + 态出现
                resetGlyph()
                arcCollapse.animateTo(0f, tween(300, easing = FastOutSlowInEasing))
                signAppear.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
            }
            VolPhase.WaitingDown -> launch {
                minusProgress.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
            }
            VolPhase.Passed -> launch {
                // 圆环从上方绕旋落下，再画勾
                circleSpin.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
                checkDraw.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
            }
        }
    }

    fun cancel() {
        generation++
        job?.cancel()
        job = null
        phase = VolPhase.Idle
        // 只取消协程不够：后台探测进程还在等键，下一次「开始」按的第一下会被它接走。
        // 这里必须真的把进程杀掉。
        cancelJob = scope.launch { runCatching { Module.checkCancel() } }
    }

    /**
     * 启动一次按键探测并等结果。
     *
     * 新模块走异步 probe + 轮询：命令立即返回，不占 libsu 的共享 shell，取消时能
     * 真正杀到后台进程。旧模块没有 probe 子命令，退回原来的同步调用。
     * 返回 null = 本轮已作废（取消 / 离开页面 / 超时兜底）。
     */
    suspend fun waitKey(which: String, myGen: Int): String? {
        val probe = runCatching { Module.checkProbe(which) }.getOrDefault("")
        if (myGen != generation) return null
        if (!probe.contains("STARTED")) {
            // 旧模块没有 probe：同步调用会阻塞到按键或超时，返回后必须再核一次世代
            val sync = runCatching { Module.check(which) }.getOrDefault("")
            return if (myGen != generation) null else sync
        }
        // ctl 自己 10 秒超时，这里留 3 秒余量兜底，避免它意外死掉时一直轮询
        val deadline = System.currentTimeMillis() + 13_000L
        while (System.currentTimeMillis() < deadline) {
            delay(120)
            if (myGen != generation) return null
            val r = runCatching { Module.checkResult() }.getOrDefault("")
            if (myGen != generation) return null
            val line = r.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            if (line.isEmpty() || line == "WAIT") continue
            return r
        }
        return null
    }

    fun start() {
        if (running) return
        wasStale = false
        val myGen = ++generation
        phase = VolPhase.WaitingUp
        job = scope.launch {
            // 上一次的「取消」必须真正执行完再发 probe，否则可能反过来杀掉新进程
            cancelJob?.join()
            cancelJob = null
            val up = waitKey("up", myGen) ?: return@launch
            if (myGen != generation) return@launch
            val upLine = up.lineSequence().firstOrNull { it.startsWith("OK") }
            if (upLine == null) {
                AppLog.i("校验", "音量键校验失败 音量加没读到")
                phase = VolPhase.Failed
                return@launch
            }
            phase = VolPhase.WaitingDown
            val down = waitKey("down", myGen) ?: return@launch
            if (myGen != generation) return@launch
            val downLine = down.lineSequence().firstOrNull { it.startsWith("OK") }
            if (downLine == null) {
                AppLog.i("校验", "音量键校验失败 音量减没读到")
                phase = VolPhase.Failed
                return@launch
            }
            val saved = runCatching {
                Module.saveVolumeCheck(
                    upLine.removePrefix("OK").trim(),
                    downLine.removePrefix("OK").trim(),
                )
            }.getOrDefault("")
            if (myGen != generation) return@launch
            if (saved.contains("OK")) {
                AppLog.i("校验", "音量键校验通过")
                UiConfigState.markVolumeChecked(context)
                phase = VolPhase.Passed
                // 让成功动画走完再交棒，OOBE 里能看全「圆绕旋 + 勾」
                delay(720)
                if (myGen == generation) onPassed()
            } else {
                AppLog.i("校验", "音量键校验失败 配置没写入")
                phase = VolPhase.Failed
            }
        }
    }

    // 之前已校验过：亮一下「已校验完成」再自动进下一步，和校验通过走同一条路
    LaunchedEffect(alreadyPassed) {
        if (alreadyPassed) {
            delay(1000)
            // 这 1 秒里用户可能已经点了「开始校验」重验，别把他带走
            if (phase == VolPhase.Passed) onPassed()
        }
    }

    // 离开页面停掉轮询。后台探测进程不在这里杀：它最多 10 秒自然退出，
    // 而跨页面异步发 cancel 有几率排到下一个页面的 probe 之后、把新进程杀掉，
    // 下一次「开始校验」的 probe 内部会先清理旧进程。
    DisposableEffect(Unit) {
        onDispose {
            generation++
            job?.cancel()
        }
    }

    val pageColor = pageBackgroundColor()
    val bold = SpanStyle(fontWeight = FontWeight.Bold)
    val statusTitle: AnnotatedString = when (phase) {
        VolPhase.Idle, VolPhase.Failed -> AnnotatedString(
            if (wasStale) t("校验已过时", "Check outdated") else t("未校验", "Not verified")
        )
        VolPhase.WaitingUp -> buildAnnotatedString {
            append(t("请按一次\"", "Press "))
            withStyle(bold) { append(t("音量+", "Volume +")) }
            append(t("\"", " once"))
        }
        VolPhase.WaitingDown -> buildAnnotatedString {
            append(t("请按一次\"", "Press "))
            withStyle(bold) { append(t("音量−", "Volume −")) }
            append(t("\"", " once"))
        }
        VolPhase.Passed -> AnnotatedString(t("已校验完成", "Verified"))
    }

    Box(modifier.fillMaxSize().background(pageColor)) {
        // 版式照引导页其它步骤页：玻璃返回键 + 居中图示（翻倍到 140dp）+ 32sp 状态标题
        StepScaffold(
            title = "",
            annotatedTitle = statusTitle,
            onBack = onBack,
            iconSize = 140.dp,
            iconTitleSpace = 20.dp,
            animateTitle = true,
            customIcon = {
                VolumeGlyph(
                    phase = phase,
                    arcCollapse = arcCollapse.value,
                    signAppear = signAppear.value,
                    minusProgress = minusProgress.value,
                    circleSpin = circleSpin.value,
                    checkDraw = checkDraw.value,
                )
            },
            // 图标中心钉到「距屏幕顶部 40%」，标题钉到「距屏幕底部 35%」（= 距顶 65%）
            iconTopFraction = 0.40f,
            titleTopFraction = 0.65f,
            bottomSpace = 150.dp,
        ) { }

        // 底部胶囊：位置和规格跟引导页那颗一致（距底 44 / 左右 20 / 高 50 / 蓝底白字）
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .stableNavigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 44.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // OOBE 的跳过入口：贴在胶囊上方，校验通过就不再给
                if (onSkip != null && !running && phase != VolPhase.Passed) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.clickable(onClick = onSkip),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        top.yukonga.miuix.kmp.basic.Text(
                            t("跳过校验", "Skip check"),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            style = MiuixTheme.textStyles.subtitle,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
                NextPillButton(
                    label = if (running) t("取消", "Cancel") else t("开始校验", "Start check"),
                    enabled = true,
                    onClick = { if (running) cancel() else start() },
                )
            }
        }
    }
}

// ---------------- 图标 ----------------

/**
 * 喇叭本体：Miuix VolumeUp（Regular，viewport 1192.8）pathData 的前两段。
 * 喇叭的体在左、口朝右上（顶端在 x≈785）；声波弧在右侧 x≈900~1092。
 */
private val hornNodes = listOf(
    PathNode.MoveTo(216.4f, 400.9f),
    PathNode.QuadTo(201.4f, 408.9f, 191.4f, 424.9f),
    PathNode.QuadTo(187.4f, 433.9f, 186.4f, 448.9f),
    PathNode.QuadTo(185.4f, 463.9f, 185.4f, 484.9f),
    PathNode.VerticalTo(705.9f),
    PathNode.QuadTo(185.4f, 726.9f, 186.4f, 742.4f),
    PathNode.QuadTo(187.4f, 757.9f, 191.4f, 765.9f),
    PathNode.QuadTo(198.4f, 780.9f, 216.4f, 790.9f),
    PathNode.QuadTo(224.4f, 794.9f, 239.9f, 795.9f),
    PathNode.QuadTo(255.4f, 796.9f, 276.4f, 796.9f),
    PathNode.HorizontalTo(410.4f),
    PathNode.QuadTo(430.4f, 796.9f, 444.9f, 797.4f),
    PathNode.QuadTo(459.4f, 797.9f, 469.4f, 799.9f),
    PathNode.QuadTo(489.4f, 804.9f, 506.4f, 812.9f),
    PathNode.QuadTo(518.4f, 818.9f, 554.4f, 847.9f),
    PathNode.LineTo(699.4f, 964.9f),
    PathNode.VerticalTo(226.9f),
    PathNode.LineTo(555.4f, 343.9f),
    PathNode.QuadTo(545.4f, 352.9f, 539.4f, 355.9f),
    PathNode.QuadTo(517.4f, 373.9f, 508.4f, 378.9f),
    PathNode.QuadTo(490.4f, 387.9f, 471.4f, 390.9f),
    PathNode.QuadTo(457.4f, 393.9f, 412.4f, 393.9f),
    PathNode.HorizontalTo(276.4f),
    PathNode.QuadTo(248.4f, 393.9f, 236.4f, 394.9f),
    PathNode.QuadTo(224.4f, 395.9f, 216.4f, 400.9f),
    PathNode.Close,
    PathNode.MoveTo(494.4f, 282.9f),
    PathNode.LineTo(661.4f, 147.9f),
    PathNode.LineTo(674.4f, 137.9f),
    PathNode.QuadTo(700.4f, 116.9f, 713.9f, 108.4f),
    PathNode.QuadTo(727.4f, 99.9f, 737.4f, 99.9f),
    PathNode.QuadTo(748.4f, 99.9f, 757.9f, 104.9f),
    PathNode.QuadTo(767.4f, 109.9f, 774.4f, 117.9f),
    PathNode.QuadTo(782.4f, 126.9f, 783.9f, 144.4f),
    PathNode.QuadTo(785.4f, 161.9f, 785.4f, 206.9f),
    PathNode.VerticalTo(984.9f),
    PathNode.QuadTo(785.4f, 1029.9f, 783.9f, 1047.9f),
    PathNode.QuadTo(782.4f, 1065.9f, 774.4f, 1074.9f),
    PathNode.QuadTo(767.4f, 1083.9f, 757.9f, 1088.4f),
    PathNode.QuadTo(748.4f, 1092.9f, 737.4f, 1091.9f),
    PathNode.QuadTo(725.4f, 1091.9f, 711.4f, 1082.4f),
    PathNode.QuadTo(697.4f, 1072.9f, 661.4f, 1043.9f),
    PathNode.LineTo(483.4f, 900.9f),
    PathNode.QuadTo(470.4f, 890.9f, 456.9f, 886.9f),
    PathNode.QuadTo(443.4f, 882.9f, 420.4f, 882.9f),
    PathNode.HorizontalTo(327.4f),
    PathNode.QuadTo(257.4f, 882.9f, 227.9f, 880.4f),
    PathNode.QuadTo(198.4f, 877.9f, 177.4f, 866.9f),
    PathNode.QuadTo(135.4f, 844.9f, 115.4f, 804.9f),
    PathNode.QuadTo(104.4f, 783.9f, 101.9f, 753.9f),
    PathNode.QuadTo(99.4f, 723.9f, 99.4f, 653.9f),
    PathNode.LineTo(100.4f, 536.9f),
    PathNode.QuadTo(100.4f, 466.9f, 102.9f, 437.4f),
    PathNode.QuadTo(105.4f, 407.9f, 115.4f, 386.9f),
    PathNode.QuadTo(137.4f, 345.9f, 178.4f, 323.9f),
    PathNode.QuadTo(199.4f, 313.9f, 228.9f, 311.4f),
    PathNode.QuadTo(258.4f, 308.9f, 327.4f, 308.9f),
    PathNode.HorizontalTo(426.4f),
    PathNode.QuadTo(446.4f, 308.9f, 460.9f, 303.4f),
    PathNode.QuadTo(475.4f, 297.9f, 494.4f, 282.9f),
    PathNode.Close,
)

// 图标统一画在 1400×1400 的设计坐标系里（y 向上），整体缩放铺满图标方框。
// 「喇叭 + 右侧状态」当成一整组：组内右侧状态左缘距筒右侧 15dp，
// 整组包围盒的中心落在画布中心 —— 也就是屏幕水平中心。成功圆圆心同为中心。
private const val DESIGN = 1400f
private const val CENTER = DESIGN / 2f              // 700：画布中心 = 整组中心 = 成功圆心
private const val DP = 10f                          // 140dp 画布 → 1400 单位，1dp = 10 单位
private const val HORN_LEFT_X = 99.4f               // 喇叭 path 最左边
private const val HORN_RIGHT_X = 785.4f             // 喇叭 path 最右竖边（筒右侧）
private const val HORN_PATH_CY = 596.4f             // 喇叭 path 垂直中心
private const val HORN_W = HORN_RIGHT_X - HORN_LEFT_X
private const val GAP = 15f * DP                    // 筒右侧到右侧状态：15dp
private const val SIGN_HALF = 150f                  // +/− 横线半长
private const val WAVE_R0 = 150f                    // 最内弧半径
private const val WAVE_R1 = WAVE_R0 + 76f
private const val WAVE_R2 = WAVE_R0 + 152f          // 最外弧半径
private const val WAVE_L_TRIM = WAVE_R0 * 0.53f     // 弧从 -58° 起，左端内缩 r*cos58°
// 整组右界取「最外弧的右端」，不把 + 号算进去：
// 未校验 / 已校验完成两个常驻状态靠它居中，+ 号比弧宽，算进去会让这两个状态偏左
private const val GROUP_W = HORN_W + GAP + (WAVE_R2 - WAVE_L_TRIM)
private const val HORN_SHIFT_X = CENTER - GROUP_W / 2f - HORN_LEFT_X
private const val HORN_SHIFT_Y = CENTER - HORN_PATH_CY
private const val HORN_RIGHT_SHIFTED = HORN_RIGHT_X + HORN_SHIFT_X
private const val RIGHT_LEFT = HORN_RIGHT_SHIFTED + GAP    // 右侧状态左缘
private const val WAVE_CX = RIGHT_LEFT - WAVE_L_TRIM       // 最内弧左端正好落在 RIGHT_LEFT
private const val SIGN_CX = RIGHT_LEFT + SIGN_HALF  // +/− 圆心
private const val STROKE = 46f                      // 弧 / 加减号 / 成功环 / 勾共用描边与圆头
private val hornPath = PathParser().addPathNodes(hornNodes).toPath()

@Composable
private fun VolumeGlyph(
    phase: VolPhase,
    arcCollapse: Float,
    signAppear: Float,
    minusProgress: Float,
    circleSpin: Float,
    checkDraw: Float,
    modifier: Modifier = Modifier,
) {
    val color = MiuixTheme.colorScheme.primary
    Canvas(modifier.fillMaxSize()) {
        val s = size.minDimension / DESIGN
        // 喇叭 / 三弧 / 符号 / 勾全部画在同一套 y 向上设计坐标系里，相对位置才对得上。
        // 注意 pivot 必须是左上角：Compose 的 scale 默认以画布中心为支点，
        // 用默认值会把整个图形缩到中间并右移半个画布（表现就是"怎么调都不居中"）。
        withTransform({
            scale(s, -s, pivot = Offset.Zero)
            translate(0f, -DESIGN)
        }) {
            if (phase == VolPhase.Passed) {
                drawSuccess(color, circleSpin, checkDraw)
                return@withTransform
            }
            // 喇叭平移后，「喇叭 + 右侧状态」这一整组的包围盒中心正好落在画布中心
            withTransform({ translate(HORN_SHIFT_X, HORN_SHIFT_Y) }) {
                drawPath(hornPath, color)
            }
            if (arcCollapse > 0.001f) drawWaves(color, arcCollapse)
            if (signAppear > 0.001f) drawSign(color, signAppear, minusProgress)
        }
    }
}

/**
 * 三条同心声波弧（"）"形，凸向右、开口朝左），圆心在 WAVE_CX。
 * [collapse] 1=展开、0=收缩进喇叭头：半径随 collapse 缩到 0、圆心同时向左靠，
 * 视觉上就是三条弧往左边音量头中间收。最内弧左端对齐「筒右侧 + 15dp」。
 */
private fun DrawScope.drawWaves(color: Color, collapse: Float) {
    val cx = WAVE_CX - (1f - collapse) * 120f
    val cy = CENTER
    for (radius in listOf(WAVE_R0, WAVE_R1, WAVE_R2)) {
        val r = radius * collapse
        if (r <= 1f) continue
        drawArc(
            color = color.copy(alpha = collapse),
            startAngle = -58f,
            sweepAngle = 116f,
            useCenter = false,
            topLeft = Offset(cx - r, cy - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = STROKE, cap = StrokeCap.Round),
        )
    }
}

/** 在 SIGN_CX 画 +/−：横线左端对齐「筒右侧 + 15dp」，竖线半长随 (1−minusProgress) 收缩 */
private fun DrawScope.drawSign(color: Color, appear: Float, minusProgress: Float) {
    val cx = SIGN_CX
    val cy = CENTER
    val half = 150f * appear
    val stroke = STROKE
    if (half <= 1f) return
    drawLine(
        color = color,
        start = Offset(cx - half, cy),
        end = Offset(cx + half, cy),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
    )
    val vh = half * (1f - minusProgress)
    if (vh > 0.5f) {
        drawLine(
            color = color,
            start = Offset(cx, cy - vh),
            end = Offset(cx, cy + vh),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/**
 * 成功态：完整圆环从上方落到中央，接着一个勾从左到右画出。圆心固定在锚点 CENTER。
 * 注意这里所有坐标都在 y 向上的设计坐标系里：y 越大屏幕越靠上——勾的拐点必须 y 更小
 * 才落在屏幕下方，否则勾会上下颠倒。[spin] 控制圆环落下+淡入，[draw] 控制勾两段画出。
 */
private fun DrawScope.drawSuccess(color: Color, spin: Float, draw: Float) {
    val cx = CENTER
    val cy = CENTER
    // 成功态整体放大 1.5 倍（圆半径 / 描边 / 勾的落点同比放大）
    val scale = 1.5f
    val r = 300f * scale
    val stroke = STROKE * scale

    if (spin > 0.001f) {
        // 从上方（y 更大）落到中央，整圆绕旋角度随进度归位，淡入
        val cyNow = cy + (1f - spin) * 300f * scale
        val rot = (1f - spin) * -300f
        drawArc(
            color = color.copy(alpha = spin),
            startAngle = rot,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(cx - r, cyNow - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }

    if (draw > 0.001f) {
        // y 向上坐标：拐点 pm 的 y 最小 → 屏幕最下方，勾才是正的「✓」
        val p1 = Offset(cx - 116f * scale, cy - 8f * scale)
        val pm = Offset(cx - 36f * scale, cy - 88f * scale)
        val p2 = Offset(cx + 128f * scale, cy + 80f * scale)
        if (draw <= 0.42f) {
            val t = draw / 0.42f
            drawLine(
                color = color,
                start = p1,
                end = Offset(p1.x + (pm.x - p1.x) * t, p1.y + (pm.y - p1.y) * t),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        } else {
            drawLine(color = color, start = p1, end = pm, strokeWidth = stroke, cap = StrokeCap.Round)
            val t = ((draw - 0.42f) / 0.58f).coerceAtMost(1f)
            drawLine(
                color = color,
                start = pm,
                end = Offset(pm.x + (p2.x - pm.x) * t, pm.y + (p2.y - pm.y) * t),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}
