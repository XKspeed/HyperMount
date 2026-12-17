package com.xkspeed.HyperMount.ui.component.glass

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 底栏条目：标准底栏也用它承载 label 与图标。
 *
 * 原「iOS 风格液态玻璃底栏」（GlassBottomNav 组合函数）已随完整 iOS 主题上线而移除；
 * 这里只保留两个底栏共用的数据类。
 */
data class GlassNavItem(val label: String, val icon: ImageVector)
