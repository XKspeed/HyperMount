package com.xkspeed.HyperMount.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import com.xkspeed.HyperMount.i18n.t

/**
 * 更新包下载。
 *
 * 更新检查已经把来源定下来了（Gitee 或 GitHub），这里直接按候选顺序单流下：
 * 主地址失败才换另一个域名，不探测、不做多源分段。
 * 下完按清单里的 sha256 校验 —— 镜像不可信，能验就一定要验。
 */
object Downloader {

    private const val BUF = 64 * 1024

    /** 进度回调的节流间隔：每 64KB 回一次会把 UI 刷爆 */
    private const val PROGRESS_MS = 200L

    /**
     * 按顺序把 [candidates] 里的地址下到 [dest]，第一条成功即止。
     *
     * @param sha256 清单里给的摘要，空串表示这次不校验
     * @param onProbe 兼容旧调用：单源下载没有探测阶段，这里只回调一次
     * @throws IOException 所有地址都失败 / 校验不通过
     */
    suspend fun fetch(
        candidates: List<String>,
        dest: File,
        sha256: String = "",
        onProbe: (Int, Int) -> Unit = { _, _ -> },
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): File = withContext(Dispatchers.IO) {
        val list = candidates.distinct()
        if (list.isEmpty()) throw IOException(t("没有可用的下载地址", "No download address"))
        // 不再探测：主源失败就直接换下一条，这里报一次让卡片离开「准备」态
        onProbe(1, 1)

        dest.parentFile?.mkdirs()
        dest.delete()
        single(list, dest, onProgress)

        // 校验：有摘要比摘要
        if (sha256.isNotBlank()) {
            val actual = sha256Of(dest)
            if (!actual.equals(sha256.trim(), ignoreCase = true)) {
                dest.delete()
                throw IOException(
                    t(
                        "校验失败 期望 ${sha256.take(12)}… 实际 ${actual.take(12)}…",
                        "Checksum mismatch — expected ${sha256.take(12)}… got ${actual.take(12)}…",
                    )
                )
            }
        }
        dest
    }

    // ---------------- 单流 ----------------

    private fun single(
        urls: List<String>,
        dest: File,
        onProgress: (Long, Long) -> Unit,
    ) {
        var last: Exception? = null
        for (url in urls) {
            try {
                val conn = open(url)
                try {
                    if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
                    val total = conn.contentLengthLong.takeIf { it > 0 } ?: 0L
                    var done = 0L
                    var lastEmit = 0L
                    dest.outputStream().use { out ->
                        conn.inputStream.use { input ->
                            val buf = ByteArray(BUF)
                            while (true) {
                                val r = input.read(buf)
                                if (r < 0) break
                                out.write(buf, 0, r)
                                done += r
                                // 节流：大包每 64KB 回一次太密
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= PROGRESS_MS) {
                                    lastEmit = now
                                    onProgress(done, total)
                                }
                            }
                        }
                    }
                    onProgress(done, total)
                    return
                } finally {
                    runCatching { conn.disconnect() }
                }
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IOException(t("下载失败", "Download failed"))
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 15_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "HyperMount")
            setRequestProperty("Accept", "*/*")
            // 别让镜像/CDN 回一份旧文件
            setRequestProperty("Cache-Control", "no-cache")
        }

    /** 文件摘要：下完拿它跟清单里的 sha256 比 */
    fun sha256Of(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(BUF)
            while (true) {
                val r = input.read(buf)
                if (r < 0) break
                md.update(buf, 0, r)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
