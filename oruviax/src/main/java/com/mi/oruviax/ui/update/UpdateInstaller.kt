package com.mi.oruviax.ui.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.annotation.MainThread
import androidx.annotation.StringRes
import androidx.annotation.WorkerThread
import androidx.core.content.FileProvider
import com.mi.oruviax.R
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class UpdateFileProvider : FileProvider()

internal class UpdateInstaller(context: Context) {
    private val app = context.applicationContext
    private val directory get() = File(app.cacheDir, "updates")

    @WorkerThread
    fun pruneInstalled() {
        val installedCode = com.mi.oruviax.BuildConfig.VERSION_CODE
        val now = System.currentTimeMillis()
        directory.listFiles()?.forEach { file ->
            val installed = file.name.endsWith(".apk") &&
                (file.name.substringBefore('-').toLongOrNull() ?: Long.MAX_VALUE) <= installedCode
            val abandoned = file.name.endsWith(".part.apk") && now - file.lastModified() > 86_400_000L
            if (file.isFile && (installed || abandoned)) file.delete()
        }
    }

    @WorkerThread
    fun destination(release: UpdateRelease): File {
        val dir = directory
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) {
            fail(R.string.update_storage_unavailable)
        }
        // Never use a server-provided filename or version string as a path.
        return File(dir, "${release.versionCode}-${release.assetId}.apk")
    }

    @WorkerThread
    fun cached(release: UpdateRelease): File? {
        val apk = destination(release)
        if (!apk.isFile) return null
        return try {
            verify(apk, release)
            apk
        } catch (_: IOException) {
            apk.delete()
            null
        }
    }

    @WorkerThread
    fun verify(file: File, release: UpdateRelease) {
        if (!file.isFile || release.size <= 0 || file.length() != release.size) {
            fail(R.string.update_size_mismatch)
        }
        release.sha256?.let { expected ->
            val digest = MessageDigest.getInstance("SHA-256")
            try {
                file.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        digest.update(buffer, 0, count)
                    }
                }
            } catch (e: IOException) {
                fail(R.string.update_invalid_apk, e)
            }
            if (digest.digest().toHexString() != expected.lowercase().removePrefix("sha256:")) {
                fail(R.string.update_digest_mismatch)
            }
        }

        val pm = app.packageManager
        val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        try {
            val apk = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: fail(R.string.update_invalid_apk)
            if (apk.packageName != app.packageName) fail(R.string.update_wrong_package)
            if (apk.versionName != release.version || apk.longVersionCode != release.versionCode) {
                fail(R.string.update_version_mismatch)
            }
            val installed = pm.getPackageInfo(app.packageName, flags)
            if (apk.longVersionCode <= installed.longVersionCode) fail(R.string.update_version_not_newer)

            // Compare all current signers, independent of order. A past signer is not sufficient.
            val current = installed.signingInfo?.apkContentsSigners
            val incoming = apk.signingInfo?.apkContentsSigners
            if (current.isNullOrEmpty() || incoming.isNullOrEmpty() ||
                current.size != incoming.size || current.toSet() != incoming.toSet()
            ) {
                fail(R.string.update_signer_mismatch)
            }
        } catch (e: PackageManager.NameNotFoundException) {
            fail(R.string.update_invalid_apk, e)
        } catch (e: RuntimeException) {
            fail(R.string.update_invalid_apk, e)
        }
    }

    /** Call only after re-verifying the final file on a worker thread. */
    @MainThread
    fun launch(context: Context, file: File): UpdateProblem? {
        if (file.parentFile != directory || file.extension != "apk" || !file.isFile) {
            return UpdateProblem(R.string.update_invalid_apk)
        }
        val pm = app.packageManager
        val taskFlag = if (context is Activity) 0 else Intent.FLAG_ACTIVITY_NEW_TASK
        var error = R.string.update_source_unavailable
        return try {
            if (!pm.canRequestPackageInstalls()) {
                val source = Uri.fromParts("package", app.packageName, null)
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, source).addFlags(taskFlag))
                return UpdateProblem(R.string.update_source_permission)
            }

            error = R.string.update_installer_unavailable
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.updates", file)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(taskFlag or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // Do not grant an arbitrary third-party APK viewer access to the cached file.
            val flags = PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY
            val installer = pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
                .firstOrNull()?.activityInfo ?: return UpdateProblem(error)
            intent.setClassName(installer.packageName, installer.name)
            context.startActivity(intent)
            null
        } catch (_: RuntimeException) {
            UpdateProblem(error)
        }
    }

    private fun fail(@StringRes message: Int, cause: Throwable? = null): Nothing =
        throw UpdateFailure(app, UpdateProblem(message), cause)
}
