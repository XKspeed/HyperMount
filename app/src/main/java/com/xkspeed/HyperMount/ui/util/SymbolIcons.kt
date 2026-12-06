package com.xkspeed.HyperMount.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

/**
 * 新图标库 miuix-icons-symbol 的入口：`MiuixIcons.Symbol.X` 是可变字重矢量，
 * 不能直接当 ImageVector 用，统一在这里转成 Painter。
 */
@Composable
fun symbolPainter(
    symbol: VariableSymbol,
    weight: Float = SymbolWeights.Normal,
): Painter = rememberSymbolPainter(symbol, weight)
