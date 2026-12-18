package com.xkspeed.HyperMount

import android.app.Application
import com.xkspeed.HyperMount.core.AppLog
import com.xkspeed.HyperMount.core.AppVersion
import com.xkspeed.HyperMount.core.BuildVariant
import com.xkspeed.HyperMount.core.ComponentWatch
import com.xkspeed.HyperMount.core.Logcat
import com.xkspeed.HyperMount.core.Root
import com.xkspeed.HyperMount.core.Update
import com.xkspeed.HyperMount.core.VolumeRescue

/**
 * libsu 的默认 builder 必须在任何 Shell.cmd 之前设置
 * 放在 Application.onCreate 是最早且唯一的时机
 *
 * 崩溃日志也在这里装：装得越早 启动早期的崩溃（ThemeState.load、
 * Root.init、Compose 首次组合）才抓得到
 */
class MountApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // 版本号走 PackageManager 读 先给它 context（界面与更新检查都要用）
        AppVersion.install(this)
        // 签名指纹判定正式版 / 测试包 决定设置里给不给调试入口
        BuildVariant.install(this)
        // 测试流程的脚本 / 日志 / apk 副本都放私有目录 路径要在这里备好
        Logcat.install(this)
        AppLog.install(this)
        // 上次查到的更新结果存本地：断网重启也要能看到 别让提示凭空消失
        Update.install(this)
        Root.init(this)
        // 组件常驻：这里只恢复开关状态，不在这里拉前台服务。
        // Application.onCreate 时进程仍在后台，startForegroundService 会被 Android 12+ 拒绝
        // 直接抛 ForegroundServiceStartNotAllowedException 把启动打挂（踩过）。
        // 真正拉起服务放到 MainActivity.onCreate 的前台时机，由 ComponentWatchService 自己判断。
        ComponentWatch.load(this)
        // 组件音量键救砖开关：配置页和两条组件路径都读这份状态
        VolumeRescue.load(this)
    }
}
