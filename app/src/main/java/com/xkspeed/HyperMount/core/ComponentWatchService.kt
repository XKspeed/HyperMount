package com.xkspeed.HyperMount.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import com.xkspeed.HyperMount.MainActivity
import com.xkspeed.HyperMount.i18n.t
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 组件常驻前台服务：保活 + 监听 miui.systemui.plugin 被更新
 *
 * 界面页那套全局常驻守护是模块端的 watchd（盯 SystemUI 进程重启），
 * 本服务是 App 端的另一套：动态注册 ACTION_PACKAGE_REPLACED，只认组件包。
 * 两者互斥（见 InterfaceSettingsPage / ConfigPage），不会同时在跑。
 *
 * 命中组件更新后进入观察期：targetApk 传空不重装，抓宿主 com.android.systemui 的
 * crash 日志，脚本自动崩溃判定照常跑（与日志目录设置一致）。
 * 「启用音量键救砖」开关打开时，额外用模块端 `check watch` 持续等音量键——
 * 音量+ 立刻救砖（装回救砖组件 / 回滚预装版），音量− 取消保留，超时交给自动判定。
 * 两路并存、谁先命中谁生效，结束写 LastRun。
 */
class ComponentWatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var receiverRegistered = false

    /** 观察期正在跑时又来一次组件更新：杀掉旧的重新计，避免两轮日志互相踩 */
    private var observeJob: kotlinx.coroutines.Job? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!ComponentWatch.enabled) return
            if (intent.action != Intent.ACTION_PACKAGE_REPLACED) return
            // 广播 data 形如 package:miui.systemui.plugin，只认固定组件包
            val replaced = intent.data?.schemeSpecificPart ?: return
            if (replaced != ComponentWatch.PKG) return
            AppLog.i("组件守护", "检测到组件 $replaced 更新 进入观察期")
            observeJob?.cancel()
            observeJob = scope.launch { observe() }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIFY_ID, buildNotification())
        val filter = IntentFilter(Intent.ACTION_PACKAGE_REPLACED).apply { addDataScheme("package") }
        // targetSdk 37：动态注册必须显式声明导出标记；包替换是系统广播，用 EXPORTED
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
        receiverRegistered = true
        AppLog.i("组件守护", "已启动 监听 ${ComponentWatch.PKG} 更新")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * 组件更新后的观察期：不重装，抓宿主日志 + 脚本自动崩溃判定（并存）。
     *
     * - 脚本 watch_crash 照常判定：命中崩溃就自动救砖 / 回滚，和主页测试一致
     * - 「启用音量键救砖」开关打开时，额外起 [VolumeRescue] 等键：
     *   音量+ 立刻救砖、音量− 取消保留、超时交回脚本
     * - 两路并存，谁先命中谁生效；按键结果同步进脚本 RESULT_FILE，不会互相覆盖
     *
     * 抓日志仍走 Logcat 脚本，targetApk 传空跳过安装（组件已更新生效，不重装）。
     */
    private suspend fun observe() {
        // 服务可能被单独拉起（进程重启恢复），本地偏好未必已加载，先读一次
        LogConfig.load(this)
        ComponentWatch.load(this)
        VolumeRescue.load(this)
        if (!ComponentWatch.enabled) return
        // 读一次模块状态：日志目录 + fatal 阈值都在这里
        val st = runCatching { Module.readState() }.getOrDefault(ModuleState())
        if (st.logDir.isBlank()) {
            AppLog.i("组件守护", "未设置日志目录 跳过观察")
            return
        }
        // 救砖包预检：配了却读不到就别白跑一趟（真按音量+ 时 rescueComponent 会再兜底回滚）
        val rescue = LogConfig.componentRescue
        if (rescue.isNotBlank() && !Logcat.exists(rescue)) {
            AppLog.i("组件守护", "救砖包读不到 跳过观察 $rescue")
            return
        }
        val seconds = ComponentWatch.observeSeconds
        val r = Logcat.start(
            pkg = Logcat.DEFAULT_PKG,
            seconds = seconds,
            sizeLimitKb = LogConfig.sizeLimitKb,
            targetApk = "", // 撤销重装：不装刚更新的组件
            autoRollback = true, // 自动崩溃判定恢复：与音量键并存
            rescueApk = rescue,
            pluginMode = true, // 组件更新盯宿主 SystemUI 的崩溃次数 / 日志疯长 / 堆栈占比
            fatalThreshold = st.fatalThreshold.toIntOrNull() ?: 3,
            dir = st.logDir,
        )
        when (r) {
            is Logcat.StartResult.Fail -> AppLog.i("组件守护", "观察启动失败 ${r.reason}")
            is Logcat.StartResult.Ok -> {
                val file = r.session.file
                if (VolumeRescue.enabled) {
                    AppLog.i("组件守护", "最长守护 ${seconds}s 抓日志 自动判定+音量键并存")
                    // 等键只在开头 1 分钟有效，超时后交回脚本自动判定盯满全程；
                    // 按键决定了结果就直接收尾，否则读脚本结论。
                    val decided = VolumeRescue.watchAndDecide(
                        this, file, ComponentWatch.KEY_WINDOW_SECONDS, rescue,
                    )
                    if (decided) return
                } else {
                    AppLog.i("组件守护", "最长守护 ${seconds}s 抓日志 仅自动判定")
                }
                // 没开音量键、或开了但没按键决定：读脚本自己的结论兜底
                pollUntilEnd(file)
            }
        }
    }

    /** 读脚本自己的收尾结论写 LastRun（没按键决定时的兜底） */
    private suspend fun pollUntilEnd(file: String) {
        var first = true
        while (true) {
            val p = Logcat.poll(file)
            if (!p.running) {
                if (first) {
                    val result = p.text.lineSequence()
                        .lastOrNull { it.contains("结果:") }
                        ?.substringAfter("结果:")?.trim().orEmpty()
                    if (result.isNotBlank()) saveResult(result)
                    AppLog.i("组件守护", "观察结束 $result")
                }
                break
            }
            first = false
            delay(1500)
        }
    }

    /** 写 LastRun 并同步救砖计数 */
    private suspend fun saveResult(result: String) {
        LastRun.save(this, Logcat.DEFAULT_PKG, result)
        if (result == "rescued" || result == "rolled_back") Logcat.syncRescuedCount()
    }

    override fun onDestroy() {
        if (receiverRegistered) runCatching { unregisterReceiver(receiver) }
        observeJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val ch = NotificationChannel(
            CHANNEL_ID,
            t("组件守护", "Component watch"),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = t("监听组件更新并自动抓日志救砖", "Watches component updates and auto-rescues")
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(t("组件守护中", "Watching components"))
            .setContentText(t("界面组件更新后自动抓日志救砖", "Auto-capture & rescue on component update"))
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(open)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "component_watch"
        private const val NOTIFY_ID = 1002

        fun start(context: Context) {
            val i = Intent(context, ComponentWatchService::class.java)
            // 后台启动前台服务会被 Android 12+ 拒绝并抛异常；吞掉，等下次 Activity 到前台再拉。
            // MainActivity 每次冷启动都会调到这里，所以暂时失败不会让常驻永久失效。
            runCatching { context.startForegroundService(i) }
                .onFailure { AppLog.i("组件守护", "拉起服务失败（多为后台启动被拒）${it.javaClass.simpleName}") }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ComponentWatchService::class.java))
        }
    }
}
