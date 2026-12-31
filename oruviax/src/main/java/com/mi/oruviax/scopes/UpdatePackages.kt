package com.mi.oruviax.scopes

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.os.CancellationSignal
import android.text.format.Formatter
import com.mi.oruviax.R

private val packageColumns = arrayOf("package_name", "version_name", "type", "size", "md5", "url", "active_url")

internal fun queryPackages(app: Context, cancel: CancellationSignal): List<UpdatePackage> {
    val uri = Uri.parse("content://com.oplus.ota/pkgList?no_notify=1")
    fun read(columns: Array<String>): List<UpdatePackage> {
        cancel.throwIfCanceled()
        val cursor = app.contentResolver.query(uri, columns, null, null, "_id ASC", cancel)
        return checkNotNull(cursor).use { readPackageRows(it, cancel) }
    }
    return try {
        read(packageColumns)
    } catch (e: RuntimeException) {
        // Older OTA providers can fail on the projection or on the first cursor fill.
        if (e !is IllegalArgumentException && e !is SQLiteException) throw e
        read(packageColumns.dropLast(1).toTypedArray())
    }
}

internal fun readPackageRows(row: Cursor, cancel: CancellationSignal): List<UpdatePackage> {
    val name = row.getColumnIndexOrThrow("package_name")
    val version = row.getColumnIndexOrThrow("version_name")
    val type = row.getColumnIndexOrThrow("type")
    val bytes = row.getColumnIndexOrThrow("size")
    val checksum = row.getColumnIndexOrThrow("md5")
    val active = row.getColumnIndex("active_url")
    val original = row.getColumnIndexOrThrow("url")
    return buildList {
        while (this.size < 128 && row.moveToNext()) {
            cancel.throwIfCanceled()
            val sources = listOfNotNull(
                if (active >= 0) cachedPackageLink(row.getString(active)) else null,
                cachedPackageLink(row.getString(original))
            ).distinct()
            add(UpdatePackage(row.getString(name).orEmpty(), row.getString(version).orEmpty(), row.getInt(type),
                row.getLong(bytes).coerceAtLeast(0), row.getString(checksum).orEmpty(), sources))
        }
    }
}

internal fun browserDownload(link: String): Intent {
    require(link == cachedPackageLink(link))
    return Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE)
}

internal data class PackageDescription(val summary: String, val details: String, val links: List<String>)

internal fun UpdatePackage.describe(app: Context, labels: HostLabels, result: PackageLinks): PackageDescription {
    val locale = app.resources.configuration.locales[0]
    val summary = buildString {
        appendLine(labels[R.string.ota_details_name, "包名 %s", "Package %s"].format(locale, name))
        appendLine(labels[R.string.ota_details_version, "版本 %s", "Version %s"].format(locale, version))
        appendLine(labels[R.string.ota_details_type, "类型 %d", "Type %d"].format(locale, type))
        appendLine(labels[R.string.ota_details_size, "大小 %s", "Size %s"].format(locale,
            Formatter.formatFileSize(app, bytes)))
        append(labels[R.string.ota_details_checksum, "MD5 %s", "MD5 %s"].format(locale, checksum))
        val reason = when (result.error) {
            LinkProblem.Authorization -> labels[R.string.ota_link_authorization, "链接需要设备认证或已过期，请在软件更新中重新检查",
                "Device authorization required or link expired. Check for updates again."]
            LinkProblem.Expired -> labels[R.string.ota_link_expired, "链接已失效，请重新检查更新",
                "Link expired. Check for updates again."]
            LinkProblem.Network -> labels[R.string.ota_link_network, "无法连接下载服务器，请稍后重试",
                "Could not reach the download server. Try again later."]
            LinkProblem.Timeout -> labels[R.string.ota_link_timeout, "链接解析超时，请重试",
                "Link resolution timed out. Try again."]
            LinkProblem.Invalid -> labels[R.string.ota_link_invalid, "没有可用直链，或文件格式、大小与记录不符",
                "No usable link or the file format or size did not match."]
            LinkProblem.Server -> labels[R.string.ota_link_server, "下载服务器返回错误", "Download server error"]
            null -> null
        }
        if (reason != null) {
            appendLine()
            append(reason)
            result.status?.let { append(" (HTTP $it)") }
        }
    }
    val details = buildString {
        append(summary)
        if (result.urls.isNotEmpty()) {
            appendLine()
            append(labels[R.string.ota_details_links, "下载链接\n%s", "Download links\n%s"]
                .format(locale, result.urls.joinToString("\n")))
        }
        val original = sources.filterNot { it in result.urls }
        if (original.isNotEmpty()) {
            appendLine()
            append(labels[R.string.ota_details_source_links, "原始链接\n%s", "Original links\n%s"]
                .format(locale, original.joinToString("\n")))
        }
    }
    return PackageDescription(summary, details, result.urls)
}
