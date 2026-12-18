package com.xkspeed.HyperMount.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 组件全局常驻救砖
 *
 * 盯的是装在 /data/app 的 miui.systemui.plugin 被更新这件事。
 * 一旦更新，进入一段最长可配置的守护期（默认 10 分钟），复刻主页「开始测试」安装完的那段：
 * 抓宿主 com.android.systemui 的 crash 日志 + watch_crash 判定 + 回滚/救砖 + 写 LastRun。
 * 时长拉到 10 分钟是为了覆盖「更新后延迟几分钟才崩」的情况——旧版固定 180 秒，
 * 判定窗口在崩溃发生前就关了，日志抓到了却没人判。
 *
 * 只存在 App 本地（SharedPreferences），不写模块 settings.conf：
 * 事件源是 Android 的包替换广播，由 [ComponentWatchService] 在 App 进程里监听。
 */
object ComponentWatch {
    /** 固定在 /data/app 的系统界面组件包 */
    const val PKG = "miui.systemui.plugin"

    /** 最长守护时长：默认 10 分钟，覆盖延迟崩溃 */
    const val DEFAULT_OBSERVE_SECONDS = 600
    const val MIN_OBSERVE_SECONDS = 60
    const val MAX_OBSERVE_SECONDS = 900

    /** 音量键救砖只在守护开头这段时间有效，超时后交给自动判定 */
    const val KEY_WINDOW_SECONDS = 60

    /** 开关（Compose 状态，跨页共享） */
    var enabled by mutableStateOf(false)

    /** 最长守护时长：组件更新后最多抓多久 */
    var observeSeconds by mutableIntStateOf(DEFAULT_OBSERVE_SECONDS)

    private const val PREFS = "component_watch"

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        enabled = p.getBoolean("enabled", false)
        // 换新 key：旧版存的 180 秒读不到，落到新默认 600（10 分钟），
        // 否则 coerceIn 会保留旧值、升级后仍是 3 分钟、盖不住延迟崩溃。
        observeSeconds = p.getInt("max_seconds", DEFAULT_OBSERVE_SECONDS)
            .coerceIn(MIN_OBSERVE_SECONDS, MAX_OBSERVE_SECONDS)
    }

    /** 把当前两个字段落盘 */
    fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", enabled)
            .putInt("max_seconds", observeSeconds)
            .apply()
    }
}
