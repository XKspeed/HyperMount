package com.xkspeed.HyperMount.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.StrictMode
import com.xkspeed.HyperMount.i18n.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 更新包落地与安装。
 *
 * 下载先落在 App 自己的目录（写它不需要任何权限），下完用 root 搬到
 * [/sdcard/Download]：系统下载目录，安装器拿真实路径就能直接读。
 *
 * 装包一律交给系统安装器：`pm install` 在部分机型上装不上（签名校验 / 权限），
 * 用户还得再点一次 不如下完直接拉起安装器。
 */
object Installer {

    /** 系统下载目录：安装器只认这种真实路径 */
    const val PUBLIC_DIR = "/sdcard/Download"

    /** 下载暂存目录（App 专属，写它不需要权限） */
    fun stagingDir(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "update").apply { mkdirs() }

    /**
     * 把下好的包从暂存目录搬到公共目录。
     *
     * App 进程写不了 /sdcard/Download（Android 11 起），只能借 root 搬；
     * chmod 644 是给没 root 的安装器留一条读的路。
     *
     * @param oldPath 上一次下载落的那份，搬到新文件后顺手删掉，免得用户手动选到旧包
     * @param prune 同类旧包的 find -name 匹配式（如 `HyperMount*.apk`）：
     *   只保留这次新下载的这份，内测与正式版的旧包一起清
     * @return 公共路径；失败返回 null
     */
    suspend fun publish(
        src: File,
        name: String,
        oldPath: String? = null,
        prune: List<String> = emptyList(),
    ): String? =
        withContext(Dispatchers.IO) {
            val dest = "$PUBLIC_DIR/$name"
            // 先落新包，成功后再清旧包：复制失败时旧包还在，不至于两头空
            val copied = Root.exec(
                "mkdir -p \"$PUBLIC_DIR\" && rm -f \"$dest\" && " +
                    "cp -f \"${src.absolutePath}\" \"$dest\" && chmod 644 \"$dest\" " +
                    "&& echo HYPERMOUNT_CP_OK",
            )
            if (copied.lineSequence().none { it.trim() == "HYPERMOUNT_CP_OK" }) return@withContext null

            val clean = buildString {
                if (!oldPath.isNullOrBlank() && oldPath != dest) {
                    append("rm -f \"$oldPath\" 2>/dev/null; ")
                }
                if (prune.isNotEmpty()) {
                    append("find \"$PUBLIC_DIR\" -maxdepth 1 -type f \\( ")
                    prune.forEachIndexed { i, pattern ->
                        if (i > 0) append(" -o ")
                        append("-name '").append(pattern.replace("'", "'\\''")).append("'")
                    }
                    append(" \\) ! -name '").append(name.replace("'", "'\\''"))
                        .append("' -delete 2>/dev/null; ")
                }
            }
            if (clean.isNotBlank()) Root.exec(clean)
            dest
        }

    /**
     * 用真实路径（file://）拉起系统安装器。
     *
     * Android 7 起直接传 file:// 会抛 FileUriExposedException，
     * 先把 StrictMode 的这条检查关掉 —— 安装器只认这种路径。
     */
    fun openInstaller(context: Context, path: String): Boolean {
        // 不能拿 File.exists() 判：App 没有存储权限，/sdcard/Download 下 root 拷进去的包
        // 在它眼里根本不存在，一判就直接返回了。读文件的是安装器 不是我们。
        disableFileUriCheck()
        return runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(
                        Uri.fromFile(File(path)),
                        "application/vnd.android.package-archive",
                    )
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
            true
        }.getOrDefault(false)
    }

    /**
     * 用其他应用打开下载好的模块 zip（弹「打开方式」chooser）。
     *
     * 包在 /sdcard/Download，App 自己没存储权限读，但 MT 管理器这类有权限的
     * 第三方应用能读真实路径 —— 沿用 [openInstaller] 的 file:// + 关 StrictMode
     * 做法，套一层 chooser 让用户自己挑用谁打开。
     *
     * @return 是否成功拉起 chooser
     */
    fun openWith(context: Context, path: String): Boolean {
        disableFileUriCheck()
        return runCatching {
            val view = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.fromFile(File(path)), "application/zip")
            }
            context.startActivity(
                Intent.createChooser(view, t("打开模块包", "Open module zip"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            true
        }.getOrDefault(false)
    }

    /**
     * 能接收 zip 并直接进「安装模块」确认的 root 管理器。
     *
     * Magisk 系（含 Alpha / Kitsune）的应用清单里没有 zip 的 VIEW 过滤，
     * 拉起来只会打开首页，不会装包，所以不列进来。
     * KernelSU 及其分支只认 content:// + application/zip。
     */
    private val KSU_MANAGERS = listOf(
        "me.weishu.kernelsu",
        "com.rifsxd.ksunext",
        "com.sukisu.ultra",
        "shirkneko.zako.sukisu",
        "com.resukisu.resukisu",
    )

    /** 设备上装了哪个 KSU 系管理器；都没装返回 null */
    fun ksuManager(context: Context): String? = KSU_MANAGERS.firstOrNull { pkg ->
        runCatching {
            context.packageManager.getPackageInfo(pkg, android.content.pm.PackageManager.PackageInfoFlags.of(0L))
        }.isSuccess
    }

    /**
     * 把模块 zip 直接交给 KSU 系管理器安装。
     *
     * 传的是 /sdcard/Download 里的真实路径（file://）：KSU 自己以 root 读文件，
     * 不需要我们开 FileProvider。之前走 content:// 时 KSU 会弹
     * 「no content provider」，改回告诉它文件路径即可。
     */
    fun openKsuInstaller(context: Context, path: String): Boolean = runCatching {
        val pkg = ksuManager(context) ?: return false
        // file:// 会触发 StrictMode 的 FileUriExposedException，安装器只认这个路径
        disableFileUriCheck()
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.fromFile(File(path)), "application/zip")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                setPackage(pkg)
            },
        )
        true
    }.getOrDefault(false)

    private fun disableFileUriCheck() {
        // 隐藏方法 反射拿不到（或哪天真被删了）就把 VM policy 换成只记日志的 一样不会崩
        val closed = runCatching {
            val m = StrictMode::class.java.getDeclaredMethod("disableDeathOnFileUriExposure")
            m.isAccessible = true
            m.invoke(null)
            true
        }.getOrDefault(false)
        if (!closed) {
            runCatching {
                StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().penaltyLog().build())
            }
        }
    }
}
