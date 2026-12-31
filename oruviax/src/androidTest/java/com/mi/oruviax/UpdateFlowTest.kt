package com.mi.oruviax

import android.app.Application
import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.ui.update.*
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdateFlowTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val preferences = app.getSharedPreferences("update_test", Context.MODE_PRIVATE)
    private val installer = UpdateInstaller(app)
    private val tag = "oruviax-v17.0.3.9999"
    private val assetName = "oruviax-${BuildConfig.BUILD_TYPE}.apk"

    @Before fun isolatedSettings() {
        preferences.edit { clear(); putString("channel", UpdateChannel.Release.name) }
    }

    private fun response(url: String, bytes: ByteArray, status: Int = 200) = object : HttpURLConnection(URL(url)) {
        override fun connect() {}
        override fun disconnect() {}
        override fun usingProxy() = false
        override fun getResponseCode() = status
        override fun getInputStream() = ByteArrayInputStream(bytes)
    }

    private fun publication(
        bytes: ByteArray,
        releaseTag: String = tag,
        id: Long = Long.MAX_VALUE - 1,
    ): ByteArray {
        val url = "https://github.com/MiToverG422/OruviaX/releases/download/$releaseTag/$assetName"
        val asset = JSONObject().put("name", assetName).put("id", id).put("size", bytes.size)
            .put("state", "uploaded").put("browser_download_url", url)
            .put("digest", "sha256:" + MessageDigest.getInstance("SHA-256").digest(bytes).toHexString())
        val release = JSONObject().put("tag_name", releaseTag).put("draft", false).put("prerelease", false)
            .put("assets", JSONArray().put(asset)).put("body", "真实日志")
        return JSONArray().put(JSONObject().put("tag_name", "ci-latest")).put(release).toString().toByteArray()
    }

    private suspend fun UpdateSession.await(expected: UpdateStage) {
        withTimeout(6000) {
            while (stage != expected) delay(30)
        }
    }

    @Test fun liveReleaseLookup() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("liveReleaseCheck") == "true")
        val check = GitHubUpdates(app).lookup(UpdateChannel.Release)
        val latest = check.latest
        if (latest != null) assertEquals(UpdateChannel.Release, latest.channel)
        InstrumentationRegistry.getInstrumentation().sendStatus(0, android.os.Bundle().apply {
            putString("stream", "OruviaX ${BuildConfig.BUILD_TYPE} / Release = ${latest?.version ?: "unpublished"}")
        })
    }

    @Test fun releaseAndCiChecksUseTheOruviaXRepository() {
        val api = "https://api.github.com/repos/MiToverG422/OruviaX/releases"
        val requested = mutableListOf<String>()
        val source = GitHubUpdates(app) { url ->
            requested += url
            if (url.endsWith(CI_TAG)) response(url, ByteArray(0), 404)
            else response(url, "[]".toByteArray())
        }
        assertNull(source.lookup(UpdateChannel.Release).latest)
        assertNull(source.lookup(UpdateChannel.Ci).latest)
        assertEquals(listOf("$api?per_page=100&page=1", "$api/tags/oruviax-ci-latest"), requested)
    }

    @Test fun unrelatedReleasesAreNotCurrentAndFailuresDoNotClearSettings() = runBlocking {
        val source = GitHubUpdates(app) { url ->
            if (url.endsWith(CI_TAG)) response(url, ByteArray(0), 429)
            else response(url, """[{"tag_name":"v17.0.3.9999"}]""".toByteArray())
        }
        val session = UpdateSession(app, source, preferences)
        withContext(Dispatchers.Main) { session.checkIfNeeded() }
        session.await(UpdateStage.Unpublished)
        withContext(Dispatchers.Main) {
            session.setStartup(true)
            session.selectChannel(UpdateChannel.Ci)
        }
        session.await(UpdateStage.CheckFailed)
        assertEquals(app.getString(R.string.update_rate_limit), session.error?.text(app.resources))
        val restored = UpdateSession(app, source, preferences)
        assertTrue(restored.startup)
        assertEquals(UpdateChannel.Ci, restored.channel)
        restored.await(UpdateStage.CheckFailed)
    }

    @Test fun cancelledDownloadsCannotPublishPartialFilesAndInvalidPackagesCanRetry() = runBlocking {
        val invalid = ByteArray(4096) { 42 }
        val json = publication(invalid)
        val block = CountDownLatch(1)
        val started = CountDownLatch(1)
        val source = GitHubUpdates(app) { url ->
            if (url.endsWith(".apk")) {
                started.countDown()
                block.await(5, TimeUnit.SECONDS)
                response(url, invalid)
            } else response(url, json)
        }
        val session = UpdateSession(app, source, preferences)
        withContext(Dispatchers.Main) { session.check() }
        session.await(UpdateStage.Available)
        val release = requireNotNull(session.offer)
        assertEquals("真实日志", release.notes)
        withContext(Dispatchers.Main) { session.download() }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        withContext(Dispatchers.Main) { session.cancelDownload() }
        block.countDown()
        assertEquals(UpdateStage.Available, session.stage)
        withContext(Dispatchers.Main) { session.download() }
        session.await(UpdateStage.DownloadFailed)
        assertEquals(app.getString(R.string.update_invalid_apk), session.error?.text(app.resources))
        assertFalse(installer.destination(release).exists())
    }

    // Optional local, same-signer APK fixture. It is verified then deleted, never installed.
    @Test fun signedApkCanBeVerifiedAndReusedWithoutCallingTheInstaller() = runBlocking {
        val encoded = InstrumentationRegistry.getArguments().getString("signedFixture")
        org.junit.Assume.assumeNotNull(encoded)
        val bytes = Base64.decode(requireNotNull(encoded), Base64.DEFAULT)
        val next = BuildConfig.VERSION_CODE - 10_000 + 1
        val json = publication(bytes, "oruviax-v${BuildConfig.VERSION_NAME.substringBefore('-').substringBeforeLast('.')}.$next",
            id = Long.MAX_VALUE - 2)
        val source = GitHubUpdates(app) { url -> response(url, if (url.endsWith(".apk")) bytes else json) }
        val release = requireNotNull(source.lookup(UpdateChannel.Release).latest)
        val file = installer.destination(release)
        try {
            val session = UpdateSession(app, source, preferences)
            withContext(Dispatchers.Main) { session.check() }
            session.await(UpdateStage.Available)
            withContext(Dispatchers.Main) { session.download() }
            session.await(UpdateStage.Downloaded)
            assertEquals(100, session.progress)
            assertEquals(file, installer.cached(release))
            val restored = UpdateSession(app, source, preferences)
            withContext(Dispatchers.Main) { restored.check() }
            restored.await(UpdateStage.Downloaded)
            file.appendBytes(byteArrayOf(1))
            assertNull(installer.cached(release))
        } finally {
            file.delete()
        }
    }
}
