package com.xkspeed.HyperMount.core

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.xkspeed.HyperMount.i18n.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.sf.sevenzipjbinding.IOutCreateArchive7z
import net.sf.sevenzipjbinding.IOutCreateCallback
import net.sf.sevenzipjbinding.IOutItem7z
import net.sf.sevenzipjbinding.ISequentialInStream
import net.sf.sevenzipjbinding.SevenZip
import net.sf.sevenzipjbinding.impl.InputStreamSequentialInStream
import net.sf.sevenzipjbinding.impl.OutItemFactory
import net.sf.sevenzipjbinding.impl.RandomAccessFileOutStream
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 一份界面 / 组件快照
 *
 * 文件本体放在 App 私有目录 snapshots/，不随外部清理、存储权限变化而丢失；
 * 这里只记元数据。要拷走就走分享 / 7z 导出，用户照样拿得到。
 */
data class Snapshot(
    val id: String,
    /** 显示名 可改；改的时候文件名也跟着改 */
    val name: String,
    /** [Snapshots.KIND_SYSTEMUI] / [Snapshots.KIND_PLUGIN] */
    val kind: String,
    val pkg: String,
    val version: String,
    val size: Long,
    val time: Long,
    val path: String,
    /** 下载目录里找不到这份文件（用户自己删了 / 换了存储） */
    val missing: Boolean = false,
) {
    val exists: Boolean get() = !missing
    val kindLabel: String
        get() = if (kind == Snapshots.KIND_PLUGIN) t("组件", "Component") else t("界面", "Interface")
    val timeLabel: String
        get() = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(time))
    val sizeLabel: String
        get() = when {
            size >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", size / 1024f / 1024f)
            size > 0L -> "${size / 1024} KB"
            else -> "—"
        }
}

/**
 * 快照仓库
 *
 * 抓取：`pm path` 找到设备上正在生效的那份 apk，root 直接复制到下载目录。
 * 界面是模块挂载点（被模板替换过就是替换后的内容），组件是 /data 更新层或预装版，
 * 抓哪份完全由 pm 自己决定，不用我们猜路径。
 */
object Snapshots {

    const val KIND_SYSTEMUI = "systemui"
    const val KIND_PLUGIN = "plugin"

    /** 老版本放快照的下载目录，升级时把里面的文件一次性搬进私有目录 */
    private const val LEGACY_DIR = "/storage/emulated/0/Download/HyperMount快照"

    /** 快照本体落在 App 私有目录：外部清不到、不用存储权限，从根上解决"时不时就丢" */
    private fun dir(context: Context): File = File(context.filesDir, "snapshots").apply { mkdirs() }

    /** 组件救砖包目录：只放当前这一份，文件名沿用快照原名 */
    private fun pluginRescueDir(context: Context): File =
        File(context.filesDir, "rescue-plugin").apply { mkdirs() }

    /** 旧版加固副本目录（界面、组件混放），升级后由 migrateLegacyRescue 收口 */
    private const val LEGACY_RESCUE_DIR = "snapshots_rescue"

    private const val META = "snapshots.json"

    /** 列表状态：两个入口（界面 / 组件）共用一个仓库，各按 kind 过滤 */
    var items by mutableStateOf<List<Snapshot>>(emptyList())
        private set

    private fun metaFile(context: Context) = File(context.filesDir, META)

    /**
     * 一次性把老版本下载目录里的快照搬进私有目录。
     *
     * 逐个校验复制后的大小，成功才删源文件并改写元数据里的 path；
     * 任一步失败就保留原件，下次 load 再试，绝不在没搬成功时先删。
     */
    private fun migrateLegacy(context: Context) = runCatching {
        val uid = android.os.Process.myUid()
        val names = Root.exec("ls -1 ${Root.q(LEGACY_DIR)} 2>/dev/null")
            .lineSequence()
            .map { it.trim() }
            .filter { it.endsWith(".apk", ignoreCase = true) }
            .toList()
        if (names.isEmpty()) return@runCatching
        val target = dir(context)
        val moved = mutableMapOf<String, String>()
        names.forEach { name ->
            val src = "$LEGACY_DIR/$name"
            val dst = File(target, name).absolutePath
            val srcSize = Root.exec("stat -c%s ${Root.q(src)} 2>/dev/null").trim().toLongOrNull() ?: 0L
            if (srcSize <= 0L) return@forEach
            val dstSize = Root.exec("stat -c%s ${Root.q(dst)} 2>/dev/null").trim().toLongOrNull() ?: 0L
            if (dstSize != srcSize) {
                val out = Root.exec(
                    "cp -f ${Root.q(src)} ${Root.q(dst)} 2>&1; " +
                        "chown $uid:$uid ${Root.q(dst)} && chmod 600 ${Root.q(dst)} 2>/dev/null; " +
                        "stat -c%s ${Root.q(dst)} 2>/dev/null",
                )
                val copied = out.lineSequence().map { it.trim() }
                    .lastOrNull { it.toLongOrNull() != null }?.toLongOrNull() ?: 0L
                if (copied != srcSize) return@forEach
            }
            moved[src] = dst
            Root.exec("rm -f ${Root.q(src)}")
        }
        if (moved.isEmpty()) return@runCatching
        val f = metaFile(context)
        if (!f.isFile) return@runCatching
        val arr = JSONArray(f.readText())
        var changed = false
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val np = moved[o.optString("path")]
            if (np != null) {
                o.put("path", np)
                changed = true
            }
        }
        if (changed) f.writeText(arr.toString())
    }.getOrNull()

    /**
     * 旧版界面 / 组件共用 snapshots_rescue/。升级后把配置里那份组件救砖包搬进
     * rescue-plugin/，再删旧目录。
     *
     * 直接读 SharedPreferences 而不是 LogConfig：load 的调用时机不保证 LogConfig 已初始化。
     * 搬不成功（文件读不了）就先把旧目录留着，下次启动再试，不弄丢唯一一份救砖包。
     */
    private fun migrateLegacyRescue(context: Context) {
        val old = File(context.filesDir, LEGACY_RESCUE_DIR)
        if (!old.isDirectory) return
        val prefs = context.getSharedPreferences("log_config", Context.MODE_PRIVATE)
        val cfg = prefs.getString("component_rescue", "").orEmpty()
        val dir = pluginRescueDir(context)

        var keepOld = false
        if (cfg.isNotBlank()) {
            val src = File(cfg)
            if (src.isFile && src.length() > 0L) {
                val target = File(dir, src.name)
                val tmp = File(dir, "${src.name}.part")
                tmp.delete()

                fun tryCopy(): Boolean = runCatching {
                    src.inputStream().use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                    tmp.isFile && tmp.length() > 0L
                }.getOrDefault(false)

                var ok = tryCopy()
                if (!ok) {
                    Root.exec("chmod 644 ${Root.q(src.absolutePath)} 2>/dev/null")
                    ok = tryCopy()
                }
                if (ok) {
                    // 只留当前这一份；tmp 不能一起删掉
                    dir.listFiles()?.forEach { if (it.isFile && it != tmp && it != target) it.delete() }
                    if (target.exists()) target.delete()
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                    prefs.edit().putString("component_rescue", target.absolutePath).apply()
                    LogConfig.componentRescue = target.absolutePath
                } else {
                    tmp.delete()
                    keepOld = true
                }
            } else {
                // 配置指向的文件已经没了，顺手清掉，别让主页显示一个空名字
                prefs.edit().remove("component_rescue").apply()
                LogConfig.componentRescue = ""
            }
        }
        if (!keepOld) old.deleteRecursively()
    }

    suspend fun load(context: Context) = withContext(Dispatchers.IO) {
        // 老快照先搬进私有目录（含元数据 path 重写）
        migrateLegacy(context)
        // 旧版的 snapshots_rescue 收口到 rescue-plugin
        migrateLegacyRescue(context)
        // 私有目录 App 自己就能读，不再绕存储权限 / root
        // 目录都读不出来（null）才当作「状态未知」；空目录说明文件确实被清了
        val present = dir(context).listFiles()
            ?.filter { it.isFile }
            ?.map { it.absolutePath }
            ?.toSet()

        items = runCatching {
            val f = metaFile(context)
            if (!f.isFile) return@runCatching emptyList()
            val arr = JSONArray(f.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                Snapshot(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    kind = o.optString("kind", KIND_SYSTEMUI),
                    pkg = o.optString("pkg"),
                    version = o.optString("version"),
                    size = o.optLong("size"),
                    time = o.optLong("time"),
                    path = o.optString("path"),
                )
            }.filter { it.id.isNotBlank() && it.path.isNotBlank() }
        }.getOrDefault(emptyList())
            // 列不出来才保留原判定；列得出来就按实际标记，删掉的快照不该再给「设为救砖」
            .map { if (present == null) it else it.copy(missing = it.path !in present) }
            .sortedByDescending { it.time }
    }

    private fun persist(context: Context) {
        runCatching {
            val arr = JSONArray()
            items.forEach { s ->
                arr.put(JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("kind", s.kind)
                    put("pkg", s.pkg)
                    put("version", s.version)
                    put("size", s.size)
                    put("time", s.time)
                    put("path", s.path)
                })
            }
            metaFile(context).writeText(arr.toString())
        }
    }

    /** 某个来源的快照 新的在上 */
    fun of(kind: String): List<Snapshot> = items.filter { it.kind == kind }

    /**
     * 记录设备上正在生效的那份
     *
     * @return null 成功，否则是一句能直接显示的原因
     */
    suspend fun capture(context: Context, kind: String): String? = withContext(Dispatchers.IO) {
        val pkg = if (kind == KIND_PLUGIN) Logcat.PLUGIN_PKG else Logcat.DEFAULT_PKG
        val prefix = if (kind == KIND_PLUGIN) "组件" else "界面"

        // pm path 给的是当前真正被加载的那条路径：模块挂载生效时就是挂载点
        val src = Root.exec("pm path $pkg")
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("package:") }
            ?.removePrefix("package:")
            ?.takeIf { it.isNotBlank() }
            ?: return@withContext t("设备上没有安装 $pkg", "$pkg is not installed")

        val version = Root.exec("dumpsys package $pkg 2>/dev/null | grep -m1 versionName")
            .substringAfter("versionName=", "")
            .trim()
            .ifBlank { "unknown" }
        val safeVer = version.replace(Regex("[^0-9A-Za-z._-]"), "_")

        val ts = Root.exec("date +%Y%m%d-%H%M%S")
            .trim()
            .ifBlank { System.currentTimeMillis().toString() }
        val fileName = "$prefix-$safeVer-$ts.apk"
        val dst = File(dir(context), fileName).absolutePath

        // 目标在 App 私有目录，dir() 已建好；root 复制过来后文件属主是 root，
        // 改回 App 的 uid 并给读写权限，否则从私有目录再读/再复制会失败
        val uid = android.os.Process.myUid()
        val out = Root.exec(
            "cp -f ${Root.q(src)} ${Root.q(dst)} 2>&1; " +
                "chown $uid:$uid ${Root.q(dst)} && chmod 600 ${Root.q(dst)} 2>/dev/null; " +
                "stat -c%s ${Root.q(dst)} 2>/dev/null",
        )
        val size = out.lineSequence()
            .map { it.trim() }
            .lastOrNull { it.toLongOrNull() != null }
            ?.toLongOrNull() ?: 0L
        if (size <= 0L) {
            return@withContext t("复制失败 检查存储空间", "Copy failed — check free space")
        }

        val now = System.currentTimeMillis()
        val snap = Snapshot(
            id = "$now-${(1000..9999).random()}",
            name = "$prefix $version",
            kind = kind,
            pkg = pkg,
            version = version,
            size = size,
            time = now,
            path = dst,
        )
        items = (listOf(snap) + items).sortedByDescending { it.time }
        persist(context)
        AppLog.i("快照", "已记录 $prefix $version")
        null
    }

    /** 重命名：显示名和文件名一起改 重名自动加序号 */
    suspend fun rename(context: Context, snap: Snapshot, raw: String): String? = withContext(Dispatchers.IO) {
        val name = raw.trim().replace('/', '_').replace('\\', '_').trim()
        if (name.isBlank()) return@withContext t("名字不能为空", "Name can't be empty")

        var candidate = name
        var dst = File(dir(context), "$candidate.apk").absolutePath
        var n = 2
        // 文件可能被用户删掉 用 root 探一下再决定要不要加序号
        while (dst != snap.path && exists(dst)) {
            candidate = "$name ($n)"
            dst = File(dir(context), "$candidate.apk").absolutePath
            n++
        }
        Root.exec("mv -f ${Root.q(snap.path)} ${Root.q(dst)} 2>&1")
        if (!exists(dst)) return@withContext t("改名失败 文件不在了", "Rename failed — file is gone")

        val edited = snap.copy(name = candidate, path = dst, missing = false)
        items = items.map { if (it.id == snap.id) edited else it }
        persist(context)
        null
    }

    suspend fun remove(context: Context, snap: Snapshot): String? = withContext(Dispatchers.IO) {
        Root.exec("rm -f ${Root.q(snap.path)}")
        items = items.filterNot { it.id == snap.id }
        persist(context)
        null
    }

    /**
     * 公开入口：主页「救砖组件」选择器用，把选中的组件快照落到组件救砖目录。
     * 避免它直接把 componentRescue 指向可能被删的快照本体。
     */
    suspend fun rescueCopyPath(context: Context, snap: Snapshot): String? = pinCopy(context, snap)

    /** 清掉组件救砖副本：用户改回「回滚系统预装版」时，没必要再留一份上百兆的包 */
    suspend fun clearRescueCopy(context: Context) = withContext(Dispatchers.IO) {
        pluginRescueDir(context).listFiles()?.forEach { if (it.isFile) it.delete() }
    }

    /**
     * 组件救砖副本：落到 rescue-plugin/，只保留当前这一份。
     *
     * 之前反过来（root cp 进 App 私有目录），magisk 域写 app data 常被 SELinux 拒，
     * 失败后回退的 Java 复制又读不了 root:root 600 的源，最后只能报「加固副本失败」。
     * 现在先按 App 自己的权限读写；源文件确实读不了才放开权限 / 借 root。
     */
    private suspend fun pinCopy(context: Context, snap: Snapshot): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = pluginRescueDir(context)
                if (!dir.isDirectory && !dir.mkdirs()) {
                    AppLog.w("快照", "组件救砖目录创建失败 ${dir.absolutePath}")
                    return@runCatching null
                }
                val name = File(snap.path).name.ifBlank { "component.apk" }
                val dst = File(dir, name)
                val tmp = File(dir, "$name.part")
                tmp.delete()

                fun appCopy(): Boolean = runCatching {
                    File(snap.path).inputStream().use { input ->
                        tmp.outputStream().use { output -> input.copyTo(output) }
                    }
                    tmp.isFile && tmp.length() > 0L
                }.getOrDefault(false)

                if (!appCopy()) {
                    // 源文件可能是 root:root 600：放开读权限再让 App 读一次
                    tmp.delete()
                    Root.exec("chmod 644 ${Root.q(snap.path)} 2>/dev/null")
                    if (!appCopy()) {
                        // 最后才借 root 写：部分设备这个方向会被 SELinux 拦
                        tmp.delete()
                        val uid = android.os.Process.myUid()
                        Root.exec(
                            "cp -f ${Root.q(snap.path)} ${Root.q(tmp.absolutePath)} 2>&1; " +
                                "chown $uid:$uid ${Root.q(tmp.absolutePath)} && " +
                                "chmod 600 ${Root.q(tmp.absolutePath)} 2>/dev/null",
                        )
                    }
                }
                if (!tmp.isFile || tmp.length() <= 0L) {
                    tmp.delete()
                    return@runCatching null
                }
                // 只留当前这一份。注意跳过 tmp：上一版就是在这里把刚写好的临时文件删了，
                // 后面 rename 失败再读 tmp，才报 FileNotFoundException ...apk.part ENOENT
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && f != tmp && f.absolutePath != dst.absolutePath) f.delete()
                }
                if (dst.exists()) dst.delete()
                if (!tmp.renameTo(dst)) {
                    tmp.copyTo(dst, overwrite = true)
                    tmp.delete()
                }
                if (dst.isFile && dst.length() > 0L) dst.absolutePath else null
            }.onFailure {
                AppLog.w("快照", "组件救砖副本失败 ${snap.name}: ${it.javaClass.simpleName} ${it.message}")
            }.getOrNull()
        }

    /**
     * 设为救砖包
     *
     * 界面：直接复制到模块根 MiuiSystemUI.apk（守护和 action.sh 只认这个名字），
     *       模块根本身就是稳定位置，不再另留加固副本。
     * 组件：落到 rescue-plugin/，只留当前一份；崩溃时脚本优先装它，
     *       同时把自动恢复打开。
     */
    suspend fun setAsRescue(context: Context, snap: Snapshot): String? = withContext(Dispatchers.IO) {
        if (!exists(snap.path)) return@withContext t("文件已不在原位置", "The file is no longer there")
        if (snap.kind == KIND_PLUGIN) {
            val pin = pinCopy(context, snap)
                ?: return@withContext t("组件救砖包保存失败", "Failed to save the rescue package")
            LogConfig.componentRescue = pin
            LogConfig.save(context)
            null
        } else {
            val out = Module.prepare(snap.path)
            if (out.lineSequence().any { it.trim() == "OK" }) {
                AppLog.i("快照", "已设为界面救砖 ${File(snap.path).name}")
                // 界面页要重新读一次模块根的救援文件大小
                ConfigBus.bump()
                null
            } else {
                t("复制到模块失败：$out", "Copy to module failed: $out")
            }
        }
    }

    /** 走系统分享面板导出：用户自己挑发到哪、存到哪 */
    suspend fun share(context: Context, snap: Snapshot): String? = withContext(Dispatchers.IO) {
        if (!exists(snap.path)) return@withContext t("文件已不在原位置", "The file is no longer there")

        // 有所有文件权限就直接分享原件；没有才在私有缓存里放一份
        val tmp = if (storageOk()) {
            File(snap.path)
        } else {
            val dir = File(context.cacheDir, "share").apply { mkdirs() }
            File(dir, File(snap.path).name).also { out ->
                out.delete()
                Root.exec(
                    "cp -f ${Root.q(snap.path)} ${Root.q(out.absolutePath)} && " +
                        "chmod 666 ${Root.q(out.absolutePath)} 2>/dev/null",
                )
            }
        }
        if (!tmp.isFile || tmp.length() <= 0L) {
            return@withContext t("导出失败 复制不出来", "Export failed — could not copy")
        }
        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                tmp,
            )
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, snap.name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(send, t("导出快照", "Export snapshot"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.getOrElse {
            return@withContext t("没有能接收安装包的应用", "No app can receive the apk")
        }
        null
    }

    // ------------------------------------------------------------------
    //  批量操作：多选底栏用，传进来的顺序就是用户打勾的先后
    // ------------------------------------------------------------------

    /**
     * 批量重命名：统一新名 + 序号，按勾选顺序编号（base-1、base-2…）。
     * @param ordered 已按勾选顺序排好
     * @return null 成功；否则一句能直接显示的原因
     */
    suspend fun renameMany(context: Context, ordered: List<Snapshot>, baseRaw: String): String? =
        withContext(Dispatchers.IO) {
            val base = baseRaw.trim().replace('/', '_').replace('\\', '_').trim()
            if (base.isBlank()) return@withContext t("名字不能为空", "Name can't be empty")
            if (ordered.isEmpty()) return@withContext null

            var failed: String? = null
            ordered.forEachIndexed { i, snap ->
                val err = rename(context, snap, "$base-${i + 1}")
                if (err != null && failed == null) failed = err
            }
            failed
        }

    /** 批量删除：逐个删，汇总第一个失败原因 */
    suspend fun removeMany(context: Context, snaps: List<Snapshot>): String? = withContext(Dispatchers.IO) {
        var failed: String? = null
        snaps.forEach { snap ->
            val err = remove(context, snap)
            if (err != null && failed == null) failed = err
        }
        failed
    }

    /**
     * 批量导出：把选中的 apk 打成一个 .7z，返回包文件交给调用方分享。
     *
     * 7-Zip JBinding 的 native 库在 Android 上由它自己 System.loadLibrary 加载
     * （见 SevenZip.loadNativeLibraries 对 "The Android Project" 的分支），无需手动 init。
     * 每份快照按传入顺序以原名进包；读不到原文件（用户删了/换了存储）就跳过并计数。
     *
     * [isCancelled] 在复制阶段与 JBinding 压缩回调里都被检查：返回 true 立即真中断，
     * 删掉半成品包并返回 [PackResult.cancelled]。分享不在这里做，由调用方决定前台直弹
     * 还是后台完成后用底部提示点开（见 [shareArchive]）。
     */
    suspend fun pack7z(
        context: Context,
        ordered: List<Snapshot>,
        isCancelled: () -> Boolean = { false },
    ): PackResult = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        // 没所有文件权限时，JNI 这份 FileInputStream 读不到 Download，得先 root 拷进私有缓存
        val tmpDir = File(dir, "pack").apply { mkdirs() }

        // 先按存在性 / 大小粗筛，再逐个用 FileInputStream 真开一次才算数：
        // File.isFile、root stat 在文件已删 / 换存储等场景会误判，之前就是失效路径
        // 混进 JBinding，createArchive 整体抛 ENOENT 导致整包失败。
        // 这里打不开的当场剔除并计数，只把真能读的交给 JBinding。
        val usable = ordered.filter { exists(it.path) && sizeOf(it.path) > 0L }
        var skipped = ordered.size - usable.size
        val sources = mutableListOf<File>()
        for (snap in usable) {
            // 取消检查（复制阶段）
            if (isCancelled()) return@withContext PackResult(cancelled = true)
            val candidate = if (storageOk()) {
                File(snap.path)
            } else {
                val out = File(tmpDir, File(snap.path).name)
                out.delete()
                Root.exec(
                    "cp -f ${Root.q(snap.path)} ${Root.q(out.absolutePath)} && " +
                        "chmod 666 ${Root.q(out.absolutePath)} 2>/dev/null",
                )
                out
            }
            val readable = runCatching { FileInputStream(candidate).use { it.read() >= 0 } }
                .getOrDefault(false)
            if (readable && candidate.length() > 0L) sources += candidate else skipped++
        }
        if (sources.isEmpty()) {
            return@withContext PackResult(error = t("选中的快照文件都不在原位置", "None of the selected files are in place"))
        }

        val ts = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.getDefault()).format(Date())
        val archive = File(dir, "HyperMount快照-$ts.7z")
        archive.delete()

        val out = RandomAccessFile(archive, "rw")
        val outStream = RandomAccessFileOutStream(out)
        // 压缩过程中的取消：JBinding 的 setCompleted/setStream 回调在 native 里被调，
        // 抛出去的异常由下面的 catch 接住。用一个专用异常跟真正的打包失败区分开。
        val cancelled = object : RuntimeException("cancelled") {}
        try {
            // Android 上 JBinding 自己 System.loadLibrary 加载 native，失败就当组件不可用
            val lib = runCatching { SevenZip.openOutArchive7z() }
                .getOrElse { return@withContext PackResult(error = t("7z 组件不可用", "7z component unavailable")) }
            lib.setLevel(SnapshotConfig.level)
            lib.createArchive(outStream, sources.size, object : IOutCreateCallback<IOutItem7z> {
                override fun setOperationResult(operationResultOk: Boolean) {}
                override fun setTotal(total: Long) {}
                override fun setCompleted(complete: Long) {
                    if (isCancelled()) throw cancelled
                }

                override fun getItemInformation(index: Int, factory: OutItemFactory<IOutItem7z>): IOutItem7z {
                    val item = factory.createOutItem()
                    val src = sources[index]
                    item.setPropertyPath(src.name)
                    item.setDataSize(src.length())
                    return item
                }

                override fun getStream(index: Int): ISequentialInStream {
                    if (isCancelled()) throw cancelled
                    return InputStreamSequentialInStream(FileInputStream(sources[index]))
                }
            })
        } catch (e: Throwable) {
            // 取消：回调抛的专用异常、外部 cancelRequested、或 job 被 cancel 的 CancellationException
            if (e === cancelled || isCancelled() || e is kotlinx.coroutines.CancellationException) {
                archive.delete()
                return@withContext PackResult(cancelled = true)
            }
            AppLog.e("快照", "7z 打包失败：${e.message}")
            archive.delete()
            return@withContext PackResult(error = t("打包 7z 失败", "Failed to build the 7z archive"))
        } finally {
            runCatching { outStream.close() }
            tmpDir.deleteRecursively()
        }

        if (!archive.isFile || archive.length() <= 0L) {
            archive.delete()
            return@withContext PackResult(error = t("打包 7z 失败", "Failed to build the 7z archive"))
        }
        // 打包成功：把包交回调用方，由它决定直弹分享还是后台完成后提示
        return@withContext PackResult(archive = archive, skipped = skipped)
    }

    /**
     * 把一个打好的 .7z 交给系统分享。前台导出直接调；后台导出在提示的 action 里调。
     *
     * @return null 成功；否则一句能直接显示的原因
     */
    fun shareArchive(context: Context, archive: File): String? = runCatching {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            archive,
        )
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/x-7z-compressed"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, archive.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(send, t("导出快照", "Export snapshots"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        null
    }.getOrElse {
        archive.delete()
        t("没有能接收 7z 的应用", "No app can receive the 7z file")
    }

    /** 文件大小：没存储权限时 File.length() 读不到，退回 root */
    private fun sizeOf(path: String): Long =
        if (storageOk()) File(path).length()
        else Root.exec("stat -c%s ${Root.q(path)} 2>/dev/null").trim().toLongOrNull() ?: 0L
    /** 有「所有文件访问」就不用再为一条存在性判断开一次 root */
    fun storageOk(): Boolean = runCatching {
        android.os.Environment.isExternalStorageManager()
    }.getOrDefault(false)

    private fun exists(path: String): Boolean =
        if (storageOk()) File(path).isFile
        else Root.exec("[ -f ${Root.q(path)} ] && echo 1 || echo 0").trim() == "1"
}

/**
 * 一次 7z 导出的结果
 *
 * [archive] 非空 = 打包成功（交调用方分享）；[cancelled] = 用户中途取消；
 * [error] 非空 = 失败原因；[skipped] = 被剔除的失效快照数。
 */
data class PackResult(
    val archive: File? = null,
    val skipped: Int = 0,
    val cancelled: Boolean = false,
    val error: String? = null,
)

/**
 * 快照导出包（7z）的压缩等级
 *
 * 1 = 最快压缩，9 = 极限压缩（最慢、体积最小）。
 * 同类 APK 固实压缩收益大，默认 1。设置页那根滑块直接改这里。
 */
object SnapshotConfig {
    const val MIN_LEVEL = 1
    const val MAX_LEVEL = 9
    const val DEFAULT_LEVEL = 1

    var level by mutableStateOf(DEFAULT_LEVEL)
        private set

    private const val PREFS = "snapshot_config"
    private const val KEY_LEVEL = "zip_level"

    fun load(context: Context) {
        level = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_LEVEL, DEFAULT_LEVEL)
            .coerceIn(MIN_LEVEL, MAX_LEVEL)
    }

    /** 拖动中实时改内存值；落盘单独调 [save]，跟 ConfigPage 的滑块一个节奏 */
    fun updateLevel(value: Int) {
        level = value.coerceIn(MIN_LEVEL, MAX_LEVEL)
    }

    fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_LEVEL, level).apply()
    }
}
