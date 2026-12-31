package com.mi.oruviax.ui.update

import android.content.Context
import com.mi.oruviax.BuildConfig
import com.mi.oruviax.R
import com.mi.oruviax.ui.ProjectLinks
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class ReleaseCheck(val latest: UpdateRelease?, val currentNotes: String)

internal interface UpdateSource {
    fun lookup(channel: UpdateChannel): ReleaseCheck
    suspend fun download(release: UpdateRelease, output: File, progress: suspend (Int) -> Unit)
}

private const val maxPages = 3
private const val pageSize = 100

/** All requests run on Dispatchers.IO. No token or device metadata is sent. */
internal class GitHubUpdates(
    private val app: Context,
    private val connect: (String) -> HttpURLConnection = { URL(it).openConnection() as HttpsURLConnection },
) : UpdateSource {
    override fun lookup(channel: UpdateChannel): ReleaseCheck {
        val releases = mutableListOf<UpdateRelease>()
        try {
            if (channel == UpdateChannel.Ci) {
                request("${ProjectLinks.RELEASES_API}/tags/$CI_TAG", missingAllowed = true) { stream ->
                    releases += parseRelease(JSONObject(stream.bufferedReader().readText()))
                }
            } else {
                for (page in 1..maxPages) {
                    var count = 0
                    request("${ProjectLinks.RELEASES_API}?per_page=$pageSize&page=$page") { stream ->
                        val list = JSONArray(stream.bufferedReader().readText())
                        count = list.length()
                        for (index in 0 until count) releases += parseRelease(list.getJSONObject(index))
                    }
                    if (count < pageSize) break
                    if (page == maxPages && releases.none { it.channel == channel }) {
                        throw UpdateFailure(app, UpdateProblem(R.string.update_incomplete_list))
                    }
                }
            }
        } catch (e: JSONException) {
            throw UpdateFailure(app, UpdateProblem(R.string.update_invalid_response), e)
        }
        val current = releases.firstOrNull {
            it.version == BuildConfig.VERSION_NAME && it.channel.label == BuildConfig.VERSION_CHANNEL
        }
        return ReleaseCheck(
            latest = releases.filter { it.channel == channel }.maxByOrNull { it.versionCode },
            currentNotes = current?.notes.orEmpty(),
        )
    }

    internal fun parseRelease(item: JSONObject): List<UpdateRelease> {
        val tag = item.getString("tag_name")
        if (!tag.startsWith("$RELEASE_SLUG-", ignoreCase = true) || item.getBoolean("draft")) return emptyList()
        val assets = item.getJSONArray("assets")
        val body = if (item.isNull("body")) "" else item.getString("body")
        return buildList {
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                if (asset.optString("state") != "uploaded") continue
                val release = UpdateReleases.candidate(
                    tag, false, item.getBoolean("prerelease"), body, BuildConfig.BUILD_TYPE,
                    asset.getString("name"), asset.getLong("id"), asset.getLong("size"),
                    asset.getString("browser_download_url"),
                    if (asset.isNull("digest")) null else asset.getString("digest"),
                )
                if (release != null) add(release)
            }
        }
    }

    override suspend fun download(release: UpdateRelease, output: File, progress: suspend (Int) -> Unit) {
        request(release.url, apk = true) { input ->
            output.outputStream().buffered().use { file ->
                val buffer = ByteArray(64 * 1024)
                var written = 0L
                var last = 0
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    written += count
                    if (written > release.size) throw UpdateFailure(app, UpdateProblem(R.string.update_size_mismatch))
                    file.write(buffer, 0, count)
                    val percent = (written * 100 / release.size).toInt().coerceAtMost(99)
                    if (last != percent) {
                        last = percent
                        progress(percent)
                    }
                }
            }
        }
    }

    private inline fun request(
        url: String, apk: Boolean = false, missingAllowed: Boolean = false, read: (InputStream) -> Unit,
    ) {
        val connection = connect(url)
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = if (apk) 30_000 else 15_000
            connection.setRequestProperty("User-Agent", "OruviaX/${BuildConfig.VERSION_NAME}")
            if (!apk) connection.setRequestProperty("Accept", "application/vnd.github+json")
            when (val status = connection.responseCode) {
                200 -> connection.inputStream.use(read)
                404 -> if (!missingAllowed) throw UpdateFailure(app, UpdateProblem(R.string.update_http_failure, status))
                403, 429 -> {
                    if (status == 429 || connection.getHeaderField("X-RateLimit-Remaining") == "0" ||
                        connection.getHeaderField("Retry-After") != null
                    ) throw UpdateFailure(app, UpdateProblem(R.string.update_rate_limit))
                    throw UpdateFailure(app, UpdateProblem(R.string.update_http_failure, status))
                }
                else -> throw UpdateFailure(app, UpdateProblem(R.string.update_http_failure, status))
            }
        } finally {
            connection.disconnect()
        }
    }
}
