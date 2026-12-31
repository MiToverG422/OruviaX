package com.mi.oruviax

import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.ui.update.UpdateChannel
import com.mi.oruviax.ui.update.UpdateInstaller
import com.mi.oruviax.ui.update.UpdateRelease
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class UpdateInstallerTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val installer = UpdateInstaller(app)
    private val installed = app.packageManager.getPackageInfo(app.packageName, PackageManager.PackageInfoFlags.of(0L))
    private val apk = File(app.applicationInfo.sourceDir)
    private val release = UpdateRelease(
        version = requireNotNull(installed.versionName),
        versionCode = installed.longVersionCode,
        channel = UpdateChannel.Release,
        notes = "",
        size = apk.length(),
        assetId = Long.MAX_VALUE,
        url = "https://example.invalid/update.apk",
    )

    @Test fun rejectsCurrentApkAndMismatchedReleaseMetadata() {
        fun rejects(offer: UpdateRelease, message: Int) {
            val error = assertThrows(IOException::class.java) { installer.verify(apk, offer) }
            assertEquals(app.getString(message), error.message)
        }
        rejects(release, R.string.update_version_not_newer)
        rejects(release.copy(versionCode = release.versionCode + 1), R.string.update_version_mismatch)
        rejects(release.copy(version = "other"), R.string.update_version_mismatch)
        rejects(release.copy(size = release.size + 1), R.string.update_size_mismatch)
        rejects(release.copy(sha256 = "0".repeat(64)), R.string.update_digest_mismatch)
    }

    @Test fun rejectsAnotherPackageEvenWhenSignedWithTheSameDebugKey() {
        val testApp = InstrumentationRegistry.getInstrumentation().context
        assertEquals("com.mi.oruviax.test", testApp.packageName)
        val testApk = File(testApp.applicationInfo.sourceDir)
        val error = assertThrows(IOException::class.java) {
            installer.verify(testApk, release.copy(size = testApk.length()))
        }
        assertEquals(app.getString(R.string.update_wrong_package), error.message)
    }

    @Test fun onlyThePrivateUpdateCacheIsShareable() {
        val file = installer.destination(release.copy(version = "../../outside"))
        assertEquals(File(app.cacheDir, "updates"), file.parentFile)
        assertEquals("apk", file.extension)
        val authority = "${app.packageName}.updates"
        val uri = FileProvider.getUriForFile(app, authority, file)
        assertEquals("content", uri.scheme)
        assertEquals(authority, uri.authority)
        assertThrows(IllegalArgumentException::class.java) {
            FileProvider.getUriForFile(app, authority, File(app.cacheDir, "outside.apk"))
        }
    }
}
