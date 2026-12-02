package com.xkspeed.HyperMount.core

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.xkspeed.HyperMount.i18n.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 把已安装的「日志版」模块重打成给新用户用的「挂载界面」包并分享。
 *
 * 产物结构和打 zip 全在模块根目录的 repack.sh 里（它照搬用户提供的 KSU
 * 挂载包模板：完整 update-binary + 极简 customize.sh + META-INF，用内置
 * zip），这里只负责以 root 跑脚本、再把产物交给系统分享。
 * module.prop 的 5 个字段 + system.prop 开关由表单传入，作为位置参数交给脚本。
 */
object ModuleExport {

    data class Fields(
        val name: String,
        val version: String,
        val versionCode: String,
        val author: String,
        val description: String,
        val includeSysProp: Boolean = false,
    )

    /**
     * shell 单引号包裹：字段里的 $ ` " \ 都不会被展开或截断。
     * 用单引号时唯一要处理的是字段自带的单引号，用 '\'' 断开重进。
     */
    private fun shq(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    /** @return null 成功；否则一句能直接显示的原因 */
    suspend fun export(context: Context, fields: Fields): String? = withContext(Dispatchers.IO) {
        val repack = "${Root.MODULE_DIR}/repack.sh"
        if (Root.exec("[ -f ${Root.q(repack)} ] && echo 1 || echo 0").trim() != "1") {
            return@withContext t("模块里没有 repack.sh，先更新模块", "repack.sh missing — update the module first")
        }

        val shareDir = File(context.cacheDir, "share").apply { mkdirs() }
        val zip = File(shareDir, "SystemUI_mount_挂载界面.zip")
        val args = listOf(
            Root.q(zip.absolutePath),
            shq(fields.name),
            shq(fields.version),
            shq(fields.versionCode),
            shq(fields.author),
            shq(fields.description),
            if (fields.includeSysProp) "1" else "0",
        ).joinToString(" ")
        val out = Root.exec("sh ${Root.q(repack)} ${args}")

        if (!zip.isFile || zip.length() <= 0L) {
            val first = out.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            return@withContext t("导出失败：$first", "Export failed: $first")
        }

        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                zip,
            )
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, zip.name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(send, t("导出挂载模块", "Export mount module"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.getOrElse {
            zip.delete()
            return@withContext t("没有能接收 zip 的应用", "No app can receive the zip file")
        }
        null
    }
}
