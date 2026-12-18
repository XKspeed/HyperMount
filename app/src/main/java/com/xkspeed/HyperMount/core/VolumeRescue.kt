package com.xkspeed.HyperMount.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 组件「启用音量键救砖」开关 + 观察期等键逻辑（组件两条路径共用）。
 *
 * 独立于「全局常驻救砖」：这只是一个开关，开着时给组件页手动测试和组件全局
 * 常驻守护**两条路径**都加上音量键快捷救砖——音量+ 立刻救砖、音量− 取消保留。
 * 界面页（HomePage）那套音量键逻辑是模块端 actiond 的，和这里无关，保持原样。
 *
 * 与脚本的自动崩溃判定**并存**：脚本 watch_crash 照常跑，谁先命中谁生效；
 * 脚本先结束（自动判定命中或到时）就不再按键决定，交给脚本结论。
 *
 * 只存在 App 本地 SharedPreferences，不写模块 settings.conf。
 */
object VolumeRescue {
    private const val PREFS = "volume_rescue"

    /** 开关（Compose 状态，跨页共享） */
    var enabled by mutableStateOf(false)

    /**
     * 最近一次观察期是否已由按键决定了结果。手动测试页据此在脚本退出后跳过写 LastRun，
     * 否则主轮询会把脚本收尾写进运行日志的 recovering 占位当成结论，覆盖掉 settle 写的真结果。
     * 在 settle 写 LastRun 之前置位，避免两者之间的竞态窗口。
     */
    @Volatile
    var decided = false

    fun load(context: Context) {
        enabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("enabled", false)
    }

    fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", enabled)
            .apply()
    }

    /**
     * 守护 / 测试期开头持续等音量键，与脚本自动判定并存。
     *
     * - 音量+ → [Module.rescueComponent] 立刻救砖，写结果并同步计数
     * - 音量− → 取消保留，写 kept
     * - 等键窗口超时（[seconds] 秒）→ 按键失效，返回 false，判定交回仍在跑的脚本
     * - 脚本先跑完（自动判定命中 / 到时）→ 不再按键决定，返回 false 交给调用方读脚本结论
     *
     * [seconds] 是等键窗口，不是守护总时长：组件守护只等开头 1 分钟，脚本仍盯满最大时长。
     * 按键写的结果会同步进脚本 RESULT_FILE，避免调用方主轮询再用脚本的 no_crash 覆盖。
     * 返回 true = 按键决定了结果。
     */
    suspend fun watchAndDecide(
        context: Context,
        sessionFile: String,
        seconds: Int,
        rescueApk: String,
    ): Boolean = withContext(kotlinx.coroutines.Dispatchers.IO) {
        decided = false // 每轮开始先清，上一轮的按键决定不影响这一轮
        Module.checkCancel() // 清掉上一轮残留的 check.out / pid
        val started = Module.checkWatch(seconds)
        if (!started.contains("STARTED")) {
            AppLog.i("音量救砖", "等键启动失败 $started")
            return@withContext false
        }
        var keyDecided = false
        try {
            while (true) {
                val key = Module.checkResult().trim()
                when (key) {
                    "UP" -> {
                        AppLog.i("音量救砖", "按音量+ 开始救砖")
                        // 先落 recovering 占位：脚本主循环见 RESULT_FILE 非 no_crash 就停抓退出，
                        // 救砖装回的是已验证组件，这次 killall 引起的 PID 变化不该再重抓 logcat。
                        // 真正结果在装完后由 settle 覆盖。
                        Logcat.writeResult("recovering")
                        val err = Module.rescueComponent(rescueApk)
                        val result = if (err == null) {
                            if (rescueApk.isNotBlank()) "rescued" else "rolled_back"
                        } else "rescue_failed"
                        settle(context, result)
                        keyDecided = true
                    }
                    "DOWN" -> {
                        AppLog.i("音量救砖", "按音量− 取消 保留当前组件")
                        settle(context, "kept")
                        keyDecided = true
                    }
                    // 等键窗口过了：按键失效，判定交回仍在跑的脚本（守护最长盯 10 分钟）。
                    // 不 break 的话这里会每秒空转 checkResult，白耗 su 调用。
                    "TIMEOUT", "CANCELLED" -> {
                        AppLog.i("音量救砖", "等键窗口结束 交回脚本自动判定")
                        break
                    }
                }
                if (keyDecided) break
                // 脚本先跑完（自动判定命中或到时）就别干等键了
                if (!Logcat.poll(sessionFile).running) break
                delay(1000)
            }
        } finally {
            Module.checkCancel() // 无论哪条路结束都掐掉可能还在等的后台进程
        }
        keyDecided
    }

    /** 写 LastRun + 同步计数 + 同步脚本结果，供两条路径复用 */
    private suspend fun settle(context: Context, result: String) {
        decided = true // 先置位，再写 LastRun：主轮询见此就跳过，不会用占位覆盖真结果
        LastRun.save(context, Logcat.DEFAULT_PKG, result)
        if (result == "rescued" || result == "rolled_back") Logcat.syncRescuedCount()
        Logcat.writeResult(result)
    }
}
