package com.xkspeed.HyperMount.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.xkspeed.HyperMount.core.AppLog
import com.xkspeed.HyperMount.core.Root
import com.xkspeed.HyperMount.i18n.t
import java.io.File
import java.net.URLDecoder

/**
 * RESCUE / TARGET 属于「界面」页 直接写进模块
 * MAIN_TARGET 属于「主页」 只存本地 两页互不干扰
 */
enum class PickerTarget { RESCUE, TARGET, MAIN_TARGET }

private const val APK_MIME = "application/vnd.android.package-archive"

/**
 * 下载器把 apk 存成 apk.1 时系统给不出 apk 的 MIME 只会退回这个
 * 一起塞进 EXTRA_MIME_TYPES 才能让这类文件在选择器里露出来
 */
private const val UNKNOWN_MIME = "application/octet-stream"

/** apk.1 这类文件部分管理器按内容嗅探成 zip 也一并放出来 */
private const val ZIP_MIME = "application/zip"
private const val ZIP_MIME2 = "application/x-zip-compressed"

/** 系统界面固定包名 选到别的一律不放行 */
const val SYSTEMUI_PACKAGE = "com.android.systemui"

/** 设备上能直接拉起的第三方文件管理器（MT 一类） */
data class PickSource(val label: String, val component: ComponentName)

/** MT 管理器 与官方共存版 */
private const val MT_PACKAGE = "bin.mt.plus"
private const val MT_CANARY_PACKAGE = "bin.mt.plus.canary"

/** 隐藏应用列表模块：这俩装了就可能把 MT 从包列表里抹掉，导致选文件失败 */
private const val HMA_PACKAGE = "com.tsng.hidemyapplist"
private const val HMA_OSS_PACKAGE = "org.frknkrc44.hma_oss"

/**
 * 设备上是否装了隐藏应用列表模块（HMA / HMA-OSS）
 *
 * 只为选文件失败时给一句更准的提示：不是 MT 没装，而是可能被这类模块藏了。
 * 用 getPackageInfo 探包存在即可 —— Manifest 已声明 QUERY_ALL_PACKAGES，
 * Android 11+ 也能查到。查询失败（没装 / 被藏）都当没有，提示不误导。
 */
fun hasHiddenAppListModule(context: Context): Boolean {
    val pm = context.packageManager
    return listOf(HMA_PACKAGE, HMA_OSS_PACKAGE).any { pkg ->
        runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
    }
}

/**
 * 只认 MT 的两个包名 不再枚举所有能处理 GET_CONTENT 的应用
 *
 * 枚举会把装过的别的管理器 甚至相册一类也拉进来 名单不可控
 * 查询入口用通配类型 启动时再换成具体 apk 类型（见 buildSourcePickIntent）
 */
fun queryMtPickers(context: Context): List<PickSource> {
    val pm = context.packageManager
    val out = mutableListOf<PickSource>()
    listOf(MT_PACKAGE, MT_CANARY_PACKAGE).forEach { pkg ->
        val probe = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            setPackage(pkg)
        }
        val info = runCatching { pm.queryIntentActivities(probe, 0).firstOrNull() }
            .getOrNull() ?: return@forEach
        val raw = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
        val label = when {
            raw.isBlank() && pkg == MT_CANARY_PACKAGE -> t("MT管理器 共存版", "MT Manager (coexist)")
            raw.isBlank() -> t("MT管理器", "MT Manager")
            pkg == MT_CANARY_PACKAGE -> t("$raw 共存版", "$raw (coexist)")
            else -> raw
        }
        out += PickSource(label, ComponentName(pkg, info.activityInfo.name))
    }
    // 排查用：这里返回 0 多半是被包可见性挡了 不是设备上真没装
    AppLog.d("选文件", "MT 来源 ${out.size} 个 " + out.joinToString(" ") { it.label })
    return out
}

/**
 * 用指定组件拉起第三方文件管理器
 *
 * 这里不能给通配类型
 * MT 收到通配类型会当成"任意内容" 直接进到选文件夹模式 底部只剩选择当前文件夹
 * 给具体类型它才按"选文件"处理 列表里只留安装包
 *
 * EXTRA_MIME_TYPES 额外带上未知类型 部分管理器会把它并进过滤条件
 * apk.1 这种没有标准 MIME 的文件才有机会显示出来
 */
fun buildSourcePickIntent(component: ComponentName): Intent =
    Intent(Intent.ACTION_GET_CONTENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = APK_MIME
        putExtra(
            Intent.EXTRA_MIME_TYPES,
            arrayOf(APK_MIME, UNKNOWN_MIME, ZIP_MIME, ZIP_MIME2),
        )
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        this.component = component
    }

/**
 * 拉起系统 SAF 目录选择器（DocumentsUI）
 *
 * 不再借 MT：MT 对外的 activity 只声明了 GET_CONTENT，显式发 TREE 进去会立刻
 * setResult 空 Intent 弹回来（实测 resultCode=-1 但 data=null），拿不到任何路径。
 *
 * 这里不指定 component，交给系统解析 —— HyperOS 上一般落到系统文件选择器的
 * 「使用此文件夹」界面，返回 tree uri（primary:xxx），能还原成 /storage/emulated/0/xxx。
 * 缺点和 SAF 一致：root 专属目录（/data/adb 这类）看不到，需要的话用手动填写兜底。
 */
fun buildFolderPickIntent(context: Context): Intent {
    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
    }
    // 从内部存储根开始翻 省得每次从「最近」一层层点下去
    runCatching {
        intent.putExtra(
            DocumentsContract.EXTRA_INITIAL_URI,
            DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_PROVIDER, "primary:"),
        )
    }
    return intent
}

/** 系统外置存储的 DocumentsProvider 包名 */
private const val EXTERNAL_STORAGE_PROVIDER = "com.android.externalstorage.documents"

/** 选择器返回了什么、我们从中解析出了什么 */
data class FolderPick(val path: String?, val source: String, val dump: String)

/**
 * 从选择器返回的 Intent 里捞目录路径
 *
 * MT 的「选择文件夹」界面点确定时会回 RESULT_OK，但 data 上不一定挂 uri
 * （实测有的版本回的是空 Intent，路径可能放在 extras 或 ClipData 里）。
 * 所以这里按常见携带位置逐层找：data → clipData → dataString → extras。
 * 全都没有就返回 null，由调用方决定降级方案；dump 原样带出去 方便看它到底给了什么。
 */
fun resolveFolderResult(context: Context, data: Intent?): FolderPick {
    if (data == null) return FolderPick(null, "无返回 Intent", "")
    val dump = buildString {
        append("action=${data.action} type=${data.type} data=${data.data} dataString=${data.dataString}")
        data.clipData?.let { cd ->
            append(" clip=[").append((0 until cd.itemCount).joinToString(", ") { cd.getItemAt(it)?.uri?.toString().orEmpty() }).append(']')
        }
        data.extras?.let { b ->
            append(" extras={")
            b.keySet().forEach { k -> append(k).append('=').append(b.getCharSequence(k)).append(' ') }
            append('}')
        }
    }
    data.data?.let { uri -> folderPathOf(context, uri)?.let { return FolderPick(it, "data.uri", dump) } }
    data.clipData?.let { cd ->
        for (i in 0 until cd.itemCount) {
            cd.getItemAt(i)?.uri?.let { u ->
                folderPathOf(context, u)?.let { return FolderPick(it, "clipData[$i]", dump) }
            }
        }
    }
    pathFromText(context, data.dataString)?.let { return FolderPick(it, "dataString", dump) }
    data.extras?.let { b ->
        for (k in b.keySet()) {
            val v = runCatching { b.getString(k) }.getOrNull() ?: continue
            pathFromText(context, v)?.let { return FolderPick(it, "extra.$k", dump) }
        }
    }
    return FolderPick(null, "未携带路径", dump)
}

/** 字符串形式的结果：绝对路径直接用，uri 形式交给 folderPathOf */
private fun pathFromText(context: Context, raw: String?): String? {
    val s = raw?.trim().orEmpty()
    if (s.isEmpty()) return null
    if (s.startsWith("/")) return s
    if (s.startsWith("content://") || s.startsWith("file://")) {
        return runCatching { folderPathOf(context, Uri.parse(s)) }.getOrNull()
    }
    return null
}

/**
 * 把选中的目录还原成 shell 能用的真实路径
 *
 * MT 在 root 模式下一般直接给 file:// 或 /storage/... 的 path；
 * 系统文档树给的是 primary:Download/xxx 这种 document id 需要手动拼。
 * 拼不出来就返回 null —— 别猜一个路径写进配置 抓日志时会发现根本没写到那。
 */
fun folderPathOf(context: Context, uri: Uri): String? {
    // 诊断：把 MT 返回的 uri 完整形态打出来，真机对不上时能直接从日志定位（调试档才看）
    AppLog.d("选文件", "folderPathOf uri=$uri scheme=${uri.scheme} path=${uri.path} auth=${uri.authority}")

    if (uri.scheme.equals("file", true)) return uri.path?.takeIf { it.startsWith("/") }
    // 有的 provider 直接把真实路径塞在 path 里
    uri.path?.let { p ->
        if (p.startsWith("/storage/") || p.startsWith("/data/") || p.startsWith("/mnt/")) return p
        // MT 这类 provider 会在前面挂自己的根（/root/storage/...） 从第一个真挂载点截断
        listOf("/storage/", "/mnt/", "/data/").forEach { seg ->
            val i = p.indexOf(seg)
            if (i > 0) return p.substring(i)
        }
    }
    val docId = runCatching {
        if (DocumentsContract.isTreeUri(uri)) DocumentsContract.getTreeDocumentId(uri)
        else DocumentsContract.getDocumentId(uri)
    }.getOrNull()
    AppLog.d("选文件", "folderPathOf docId=$docId")
    docId?.let { externalStoragePath(it) }?.let { return it }
    // 最后一招：provider 自己可能认 _data 列
    val viaData = runCatching {
        context.contentResolver.query(uri, arrayOf("_data"), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.startsWith("/") }
    if (viaData != null) return viaData

    // MT 部分形态把真实路径整个编进 uri 字符串（含 URL 编码），解码再按挂载点截
    val decoded = runCatching { URLDecoder.decode(uri.toString(), "UTF-8") }.getOrDefault(uri.toString())
    AppLog.d("选文件", "folderPathOf decoded=$decoded")
    listOf("/storage/", "/mnt/", "/data/").forEach { seg ->
        val i = decoded.indexOf(seg)
        if (i >= 0) return decoded.substring(i)
    }
    AppLog.d("选文件", "folderPathOf 解析失败 无真实路径")
    return null
}

/** document id → 挂载路径：primary:Download/x → /storage/emulated/0/Download/x */
private fun externalStoragePath(docId: String): String? {
    // 下载/媒体一类的 provider 直接给 raw:/storage/... 去掉前缀就是真实路径
    if (docId.startsWith("raw:")) {
        return docId.removePrefix("raw:").takeIf { it.startsWith("/") }
    }
    val idx = docId.indexOf(':')
    if (idx <= 0) return null
    val volume = docId.substring(0, idx)
    val rel = docId.substring(idx + 1).trim('/')
    val root = when {
        volume.equals("primary", true) -> "/storage/emulated/0"
        // home 是「文档」入口 对应 Documents 目录
        volume.equals("home", true) -> "/storage/emulated/0/Documents"
        // 外置存储用卷 ID（XXXX-XXXX）
        volume.length >= 4 -> "/storage/$volume"
        else -> return null
    }
    return if (rel.isEmpty()) root else "$root/$rel"
}

/**
 * content:// 脚本读不了 先落成真实文件
 *
 * 放在 App 的外部私有目录 root 同样可读 比 cacheDir 稳
 * 文件名里的空格与路径分隔符一律换成下划线 否则配置里那行会被截断
 * 下载器给 apk.1 这类名字在这里统一还原成 apk 后面就不用再判一次后缀
 */
fun copyPickedFile(context: Context, uri: Uri): File? = runCatching {
    val base = context.getExternalFilesDir(null) ?: context.filesDir
    val dir = File(base, "picked").apply { mkdirs() }
    val raw = queryDisplayName(context, uri) ?: "picked.apk"
    val name = normalizeName(raw)
    val out = File(dir, name)
    AppLog.d("选文件", "copyPickedFile uri=$uri name=$name")

    val input = context.contentResolver.openInputStream(uri)
    if (input != null) {
        input.use { src -> out.outputStream().use { src.copyTo(it) } }
        AppLog.d("选文件", "copyPickedFile 流复制成功 size=${out.length()}")
        return@runCatching out
    }

    // content:// 流打不开（MT 给的地址 App 进程读不了）：用真实路径走 root 复制兜底
    AppLog.d("选文件", "copyPickedFile openInputStream 为 null 试 root 兜底")
    val real = folderPathOf(context, uri)
    if (!real.isNullOrBlank()) {
        // 目标目录是 App 私有目录 root 可读可写；cp 成功且非空才算数
        val r = Root.exec("cp ${Root.q(real)} ${Root.q(out.absolutePath)}")
        if (out.exists() && out.length() > 0) {
            AppLog.d("选文件", "copyPickedFile root 复制成功 path=$real size=${out.length()} r=$r")
            return@runCatching out
        }
        AppLog.d("选文件", "copyPickedFile root 复制失败 path=$real r=$r")
    }
    null
}.onFailure { t ->
    AppLog.e("选文件", "copyPickedFile 异常 ${t.javaClass.simpleName}: ${t.message}", t)
}.getOrNull()

/**
 * 只读一次包名，不留下任何副本
 *
 * 应用没申请存储权限，/storage 下的原文件自己打不开；先试直读，
 * 不行就用选择器给的 uri 流落一份到缓存里解析，解析完立刻删。
 */
fun packageOfUri(context: Context, uri: Uri, realPath: String?): String? = runCatching {
    // 先试 App 直读（普通 /storage 路径），拿得到最省事
    val direct = realPath?.let { File(it) }?.takeIf { it.canRead() && it.isFile }
    if (direct != null) return@runCatching packageNameOf(context, direct)

    val tmp = File(context.cacheDir, "verify.apk")
    tmp.delete()
    // 再试 uri 流落地
    var ok = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            tmp.outputStream().use { input.copyTo(it) }
        } != null
    }.getOrDefault(false)
    // 都拿不到且知道真实路径：用 root 复制到 cache 再解析（root 专属路径这步才过）
    if (!ok && !realPath.isNullOrBlank()) {
        AppLog.d("选文件", "packageOfUri 流失败 试 root 复制 path=$realPath")
        Root.exec("cp ${Root.q(realPath)} ${Root.q(tmp.absolutePath)}")
        ok = tmp.exists() && tmp.length() > 0L
    }
    val pkg = if (ok && tmp.length() > 0L) packageNameOf(context, tmp) else null
    AppLog.d("选文件", "packageOfUri pkg=$pkg real=$realPath ok=$ok")
    tmp.delete()
    pkg
}.onFailure { t ->
    AppLog.e("选文件", "packageOfUri 异常 ${t.javaClass.simpleName}: ${t.message}", t)
}.getOrNull()

/** 空格与分隔符换下划线 apk.1 / apk.2 这类尾巴去掉 只留 .apk */
private fun normalizeName(raw: String): String {
    val cleaned = raw.replace('/', '_').replace('\\', '_').replace(' ', '_')
    val tail = Regex("""\.apk\.\d+$""", RegexOption.IGNORE_CASE)
    return if (tail.containsMatchIn(cleaned)) tail.replace(cleaned, ".apk") else cleaned
}

/** 落地之后文件必须还是安装包 */
fun File.looksLikeApk(): Boolean = name.endsWith(".apk", ignoreCase = true)

/**
 * 读安装包清单里的包名
 *
 * 只解析清单不去安装 拿不到就说明这个文件根本不是合法 apk
 */
fun packageNameOf(context: Context, file: File): String? = runCatching {
    context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)?.packageName
}.getOrNull()

private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
}.getOrNull()
