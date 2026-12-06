package com.xkspeed.HyperMount.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 已下载更新包的登记与去重。
 *
 * 更新提示只看清单版本，不看本地是否已经躺着一份下好没装的包 —— 用户下完没刷、
 * 重启又被提示一遍，还找不到之前那份。这里在下载完成时登记「版本标识 + sha256 + 路径」，
 * 检查更新时用它把「已经下过的这一版」挡掉，并把卡片恢复成可安装/可打开态。
 *
 * 判定以 sha256 为准：清单里那一版的摘要和登记摘要一致、且本地文件摘要仍吻合才算数。
 * 真出了新版（摘要变了）照常提示，不会被这层挡住。
 * 文件在 /sdcard/Download，App 自己读不到，摘要一律借 root 算。
 */
object DownloadCache {

    private const val PREFS = "downloaded_packages"
    private const val KEY_APP_SHA = "app_sha256"
    private const val KEY_APP_PATH = "app_path"
    private const val KEY_APP_ID = "app_build"
    private const val KEY_MODULE_SHA = "module_sha256"
    private const val KEY_MODULE_PATH = "module_path"
    private const val KEY_MODULE_ID = "module_build"

    /** 待安装标记：下完哪一端就置 1，真正更新后启动校验再清掉 */
    private const val KEY_APP_FLAG = "update_app"
    private const val KEY_MODULE_FLAG = "update_module"

    /** 一次登记：摘要 + 落盘路径 + 版本标识（buildTime / 版本名，仅用于判断是不是同一版） */
    data class Record(
        val sha256: String,
        val path: String,
        val build: String,
    )

    /** 下载成功后登记。摘要为空（老清单没给）时不记 —— 没摘要就没法可靠去重。 */
    fun recordApp(context: Context, sha256: String, path: String, build: String) =
        put(context, KEY_APP_SHA, KEY_APP_PATH, KEY_APP_ID, KEY_APP_FLAG, sha256, path, build)

    fun recordModule(context: Context, sha256: String, path: String, build: String) =
        put(context, KEY_MODULE_SHA, KEY_MODULE_PATH, KEY_MODULE_ID, KEY_MODULE_FLAG, sha256, path, build)

    private fun put(
        context: Context,
        keySha: String, keyPath: String, keyBuild: String, keyFlag: String,
        sha256: String, path: String, build: String,
    ) {
        if (sha256.isBlank()) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(keySha, sha256.trim())
            .putString(keyPath, path)
            .putString(keyBuild, build)
            .putInt(keyFlag, 1)
            .apply()
    }

    /** 读登记（不管文件还在不在）。没有待安装标记的当没有。 */
    fun appRecord(context: Context): Record? = get(context, KEY_APP_SHA, KEY_APP_PATH, KEY_APP_ID, KEY_APP_FLAG)
    fun moduleRecord(context: Context): Record? = get(context, KEY_MODULE_SHA, KEY_MODULE_PATH, KEY_MODULE_ID, KEY_MODULE_FLAG)

    private fun get(
        context: Context,
        keySha: String, keyPath: String, keyBuild: String, keyFlag: String,
    ): Record? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // 老版本只存了 sha/path：没有标记也算「下过」，别让升级把这张卡弄丢
        if (p.getInt(keyFlag, 1) != 1) return null
        val sha = p.getString(keySha, null)?.trim().orEmpty()
        val path = p.getString(keyPath, null).orEmpty()
        if (sha.isEmpty() || path.isEmpty()) return null
        return Record(sha, path, p.getString(keyBuild, null).orEmpty())
    }

    /**
     * 这份登记是否仍对应清单里的这一版、且本地文件摘要吻合（IO，调用方放后台）。
     *
     * @param remoteSha 当前清单的 sha256；与登记不一致说明是真新版，返回 false
     * @return 核对通过返回登记（带落盘路径），否则 null
     */
    suspend fun verified(context: Context, record: Record?, remoteSha: String): Record? =
        withContext(Dispatchers.IO) {
            if (record == null || remoteSha.isBlank()) return@withContext null
            if (!record.sha256.equals(remoteSha.trim(), ignoreCase = true)) return@withContext null
            if (shaOf(record.path).equals(record.sha256, ignoreCase = true)) record else null
        }

    /** 不看远端：只核对本地这份文件还在、摘要仍是登记的那份（离线恢复「已下载」卡片用） */
    suspend fun verifiedLocal(context: Context, record: Record?): Record? =
        withContext(Dispatchers.IO) {
            if (record == null || record.sha256.isBlank()) return@withContext null
            if (shaOf(record.path).equals(record.sha256, ignoreCase = true)) record else null
        }

    /**
     * 启动校验：应用 / 模块真的更新到（或超过）下载的那一版后，
     * 删掉公共目录里的旧包并清掉待安装标记。
     *
     * 只删登记过的那一份；其余旧包在下载时已经顺手清过。
     */
    suspend fun sweepInstalled(context: Context) = withContext(Dispatchers.IO) {
        // ---- App：手上这份的构建时间不早于下载的那份 = 已经装上了 ----
        appRecord(context)?.let { r ->
            val downloaded = r.build.toLongOrNull() ?: 0L
            val current = Update.currentBuildTime
            if (downloaded > 0L && current > 0L && current >= downloaded) {
                AppLog.d("更新", "已更新到 ${r.build} 删除旧安装包 ${r.path}")
                delete(r.path)
                clearApp(context)
            }
        }
        // ---- 模块：module.prop 的版本不早于下载的那份 = 已经刷上了 ----
        val r = moduleRecord(context)
        if (r != null && r.build.isNotBlank()) {
            val (name, _) = Module.propVersion()
            if (name.isNotBlank() && Update.compareVersion(name, r.build) >= 0) {
                AppLog.d("更新", "模块已到 ${r.build} 删除旧模块包 ${r.path}")
                delete(r.path)
                clearModule(context)
            }
        }
    }

    private fun delete(path: String) {
        if (path.isBlank()) return
        Root.exec("rm -f ${Root.q(path)}")
    }

    /** 借 root 算摘要：App 自己没权限读 /sdcard/Download */
    private fun shaOf(path: String): String {
        val quoted = "'" + path.replace("'", "'\\''") + "'"
        return Root.exec("sha256sum $quoted 2>/dev/null").substringBeforeWhitespace().trim()
    }

    /** 包被刷入/删掉后清掉登记，免得下次开 App 还以为本地有。 */
    fun clearApp(context: Context) = clear(context, KEY_APP_SHA, KEY_APP_PATH, KEY_APP_ID, KEY_APP_FLAG)
    fun clearModule(context: Context) = clear(context, KEY_MODULE_SHA, KEY_MODULE_PATH, KEY_MODULE_ID, KEY_MODULE_FLAG)

    private fun clear(context: Context, keySha: String, keyPath: String, keyBuild: String, keyFlag: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(keySha).remove(keyPath).remove(keyBuild).remove(keyFlag).apply()
    }

    private fun String.substringBeforeWhitespace(): String {
        val i = indexOfFirst { it.isWhitespace() }
        return if (i < 0) this else substring(0, i)
    }
}
