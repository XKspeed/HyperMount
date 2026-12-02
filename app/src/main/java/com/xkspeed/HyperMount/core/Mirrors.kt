package com.xkspeed.HyperMount.core

import com.xkspeed.HyperMount.i18n.AppLang
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.net.HttpURLConnection
import java.net.URL

/**
 * 下载源候选池。
 *
 * 早先用一批 gh-proxy 第三方代理做加速，生命周期短、随时失效，维护成本高。
 * 现在改为两条稳定源：GitHub 直连（谁都能用）+ Gitee 官方镜像（中文界面优先）。
 * 两条都现场探测，谁先回用谁；Gitee 不可用时自动回落到 GitHub，不影响更新。
 */
internal enum class MirrorKind { PREFIX, REPLACE }

internal class Mirror(
    val label: String,
    val base: String,
    val kind: MirrorKind,
) {
    fun wrap(url: String): String? = null
}

internal object Mirrors {

    private const val GH_OWNER = "XKspeed"
    private const val GH = "https://github.com/"
    private const val RAW = "https://raw.githubusercontent.com/"
    private const val GITEE_OWNER = "xzj3212"
    private const val REPO = "HyperMount"
    private const val GITEE = "https://gitee.com/$GITEE_OWNER/$REPO"

    /** 第三方代理已全部移除，池子留空：下载候选只走 GitHub 直连 + Gitee。 */
    val pool: List<Mirror> = emptyList()

    /**
     * GitHub 地址 → Gitee 同构地址；不是本项目地址就返回 null。
     *
     * release 资产：github.com/XKspeed/HyperMount/releases/... → gitee.com/xzj3212/HyperMount/releases/...
     * raw 清单：raw.githubusercontent.com/XKspeed/HyperMount/main/x.json → gitee.com/xzj3212/HyperMount/raw/main/x.json
     */
    private fun gitee(url: String): String? {
        if (url.startsWith(GH)) {
            val parts = url.removePrefix(GH).split("/", limit = 3)
            if (parts.size < 3) return null
            if (!parts[0].equals(GH_OWNER, true) || !parts[1].equals(REPO, true)) return null
            return "$GITEE/${parts[2]}"
        }
        if (url.startsWith(RAW)) {
            val parts = url.removePrefix(RAW).split("/", limit = 3)
            if (parts.size < 3) return null
            if (!parts[0].equals(GH_OWNER, true) || !parts[1].equals(REPO, true)) return null
            return "$GITEE/raw/${parts[2]}"
        }
        return null
    }

    /** 清单候选：GitHub 直连；中文界面再加 Gitee 参与竞速。第三方 CDN/代理已全部移除 */
    fun manifestVariants(raw: String): List<Pair<Mirror?, String>> = buildList {
        add(null to raw)
        if (!AppLang.isEn) gitee(raw)?.let { add(null to it) }
    }

    /** 下载候选：GitHub 直连；中文界面再加 Gitee。谁快用谁、支不支持分段由 Downloader 现场探测 */
    fun fileVariants(raw: String): List<Pair<Mirror?, String>> = buildList {
        add(null to raw)
        if (!AppLang.isEn) gitee(raw)?.let { add(null to it) }
    }

    /**
     * 并发探测并按完成先后排好。
     * 返回的列表里只剩"地址活着"的那些，最快的一条在最前。
     */
    suspend fun rank(
        variants: List<Pair<Mirror?, String>>,
        timeoutMs: Long,
    ): List<Pair<Mirror?, String>> = coroutineScope {
        variants.map { v ->
            async(Dispatchers.IO) {
                val alive = probe(v.second, timeoutMs).ok
                Triple(v, alive, if (alive) System.nanoTime() else Long.MAX_VALUE)
            }
        }.awaitAll()
            .filter { it.second }
            .sortedBy { it.third }
            .map { it.first }
    }

    /**
     * 探一条地址：GET + Range 0-0，只读一个字节。
     * 206 支持分片、200 活着但不支持 Range，两个都算能用。
     */
    fun probe(url: String, timeoutMs: Long): ProbeResult = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs.toInt()
            readTimeout = timeoutMs.toInt()
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=0-0")
            setRequestProperty("Accept", "*/*")
            setRequestProperty("User-Agent", "HyperMount")
            setRequestProperty("Cache-Control", "no-cache")
        }
        try {
            when (val code = conn.responseCode) {
                206 -> ProbeResult(
                    ok = true,
                    supportsRange = true,
                    size = conn.getHeaderField("Content-Range").orEmpty()
                        .substringAfter('/', "0").trim().toLongOrNull() ?: 0L,
                )
                200 -> ProbeResult(true, false, conn.contentLengthLong)
                else -> ProbeResult(false, false, 0L)
            }
        } finally {
            runCatching { conn.disconnect() }
        }
    }.getOrDefault(ProbeResult(false, false, 0L))

    fun reachable(url: String, timeoutMs: Long): Boolean = probe(url, timeoutMs).ok

    fun sizeOf(url: String, timeoutMs: Long): Long = probe(url, timeoutMs).size

    class ProbeResult(
        val ok: Boolean,
        val supportsRange: Boolean,
        val size: Long,
    )
}
