package com.xkspeed.HyperMount.ui.util

/**
 * 路径标签：只留最后一级文件夹，前面的用「…」省略。
 *
 * 设置页的「日志目录」放在行右侧，路径一长就会把左边的标题挤掉；
 * 这里折成 `…/logs` 这种形式，宽度稳定在最后一级的名字上。
 *
 * 例：`/storage/emulated/0/Android/data/x/logs/` → `…/logs`
 */
fun compactPathLabel(path: String, blank: String): String {
    if (path.isBlank()) return blank
    val trimmed = path.trimEnd('/')
    val name = trimmed.substringAfterLast('/')
    // 只有一级（相对目录 / 根目录）时原样返回，不硬加省略号
    if (name.isEmpty() || trimmed == name) return path
    return "…/$name"
}
