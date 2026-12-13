package com.xkspeed.HyperMount.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import com.kyant.backdrop.Backdrop

/**
 * 页面内容的采样层，供给根层弹层做玻璃。
 *
 * 弹层如果还挂在 Dialog 窗口里，采不到页面这一层（跨窗口图层画不出东西），
 * 所以真正的玻璃弹层必须渲染在页面同一棵树上、并且盖在底栏之上 —— 也就是根层。
 * 这里把 [MainScaffold] 记录的那份 backdrop 往下传，弹层直接拿来 blur。
 *
 * - [LocalPageBackdrop]：kyant 采样层，保留给还没换材质的旧弹层
 * - [LocalGlassBackdrop]：miuix 采样层，喂官方 [Modifier.glass] 材质
 *
 * iOS 弹层读的 Glasmio `LocalBlurBackdrop` 不在这里注入，而是由 App 根布局统一提供
 * 一份被持续录制、track 了位置的 backdrop（官方 navigationBackdrop 模式），弹层
 * 所在子树直接读，不必各自造纯色画布。
 */
val LocalPageBackdrop = compositionLocalOf<Backdrop?> { null }
val LocalGlassBackdrop =
    compositionLocalOf<top.yukonga.miuix.kmp.blur.Backdrop?> { null }

/**
 * 一份根层弹层的内容。
 *
 * [block] 不能直接写成 state：每次重组都是新的 lambda，写进去会无限重组。
 * 用 [version] 显式打版本，宿主只订阅版本号，内容本身按普通字段更新。
 */
class OverlayEntry {
    private var block: @Composable () -> Unit = {}

    private var version by mutableIntStateOf(0)

    /** 宿主读取：订阅版本号，拿到最新一份内容 */
    fun content(): @Composable () -> Unit {
        version
        return block
    }

    /** 内容方每次重组后调用，把最新的组合与闭包交给宿主 */
    fun update(next: @Composable () -> Unit) {
        block = next
        version++
    }
}

/**
 * 根层弹层宿主（单例）
 *
 * 面板 / 对话框各占一个槽位：同一时刻只会有一个面板、一个对话框。
 * 弹层自己负责进出场动画，宿主只负责"画在最上面"。
 */
object OverlayHost {
    var sheet: OverlayEntry? by mutableStateOf(null)
    var dialog: OverlayEntry? by mutableStateOf(null)

    /** 页面内容采样层：由 MainScaffold 每次重组时登记，弹层拿它做玻璃 */
    var backdrop: Backdrop? by mutableStateOf(null)
}

/**
 * 挂在根 Box 最后一位：把当前登记的面板与对话框画在页面、底栏之上。
 *
 * 用 [zIndex] 而不是依赖子节点顺序：根 Box 里还有底栏、提示条，
 * 以后再加层也不至于插到弹层上面。
 */
@Composable
fun OverlayHostLayer(modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalPageBackdrop provides OverlayHost.backdrop) {
        Box(modifier.fillMaxSize().zIndex(20f)) {
            OverlayHost.sheet?.let { entry ->
                val content = entry.content()
                Box(Modifier.fillMaxSize()) { content() }
            }
            OverlayHost.dialog?.let { entry ->
                val content = entry.content()
                Box(Modifier.fillMaxSize()) { content() }
            }
        }
    }
}

/**
 * 把"每次重组刷新一次内容"这件事收成一句，调用方不用自己记 SideEffect。
 *
 * [active] 为 true 时才登记：否则同一个页面里几个弹层会互相抢占槽位。
 */
@Composable
fun RegisterOverlayEntry(
    entry: OverlayEntry,
    active: Boolean,
    dialog: Boolean = false,
    content: @Composable () -> Unit,
) {
    if (active) {
        SideEffect {
            entry.update(content)
            if (dialog) OverlayHost.dialog = entry else OverlayHost.sheet = entry
        }
    }
}
