package com.mi.oruviax.ui.update

import com.mi.oruviax.ui.ProjectLinks

internal enum class UpdateChannel(val label: String) {
    Release("Release"), PreRelease("Pre-Release"), Ci("CI")
}

internal data class UpdateRelease(
    val version: String,
    val versionCode: Long,
    val channel: UpdateChannel,
    val notes: String,
    val size: Long,
    val assetId: Long,
    val url: String,
    val sha256: String? = null,
)

internal const val RELEASE_SLUG = "oruviax"
internal const val CI_TAG = "$RELEASE_SLUG-ci-latest"
internal const val MAX_APK_BYTES = 512L * 1024 * 1024

// Validate the release tag, build variant and canonical asset URL before offering an update.
internal object UpdateReleases {
    private const val version = """\d{1,5}\.\d{1,5}\.\d{1,5}\.[1-9]\d{0,3}"""
    private val tagName = Regex("""$RELEASE_SLUG-(stable-|pre-)?v($version)""", RegexOption.IGNORE_CASE)
    private val fileName = Regex(
        """$RELEASE_SLUG(?:-($version(-CI-[a-f0-9]{7,40})?)(?:-EX01)?)?-(debug|release)\.apk""",
        RegexOption.IGNORE_CASE,
    )
    private val marker = Regex("""<!--\s*$RELEASE_SLUG-version-code:\s*(\d+)\s*-->""", RegexOption.IGNORE_CASE)
    private val digest = Regex("""sha256:[a-fA-F0-9]{64}""")

    fun candidate(
        tag: String, draft: Boolean, prerelease: Boolean, body: String, buildType: String,
        assetName: String, assetId: Long, size: Long, url: String, sha256: String?,
    ): UpdateRelease? {
        if (draft || assetId <= 0 || size !in 1..MAX_APK_BYTES) return null
        if (sha256 != null && !digest.matches(sha256)) return null
        val asset = fileName.matchEntire(assetName) ?: return null
        if (!asset.groupValues[3].equals(buildType, ignoreCase = true)) return null
        val releaseVersion: String
        val channel: UpdateChannel
        if (tag == CI_TAG) {
            if (asset.groupValues[2].isEmpty()) return null
            channel = UpdateChannel.Ci
            releaseVersion = asset.groupValues[1]
        } else {
            val match = tagName.matchEntire(tag) ?: return null
            releaseVersion = match.groupValues[2]
            if (asset.groupValues[1].isNotEmpty() && asset.groupValues[1] != releaseVersion) return null
            // Explicit channel tags take precedence over GitHub's pre-release flag.
            channel = when (match.groupValues[1].lowercase()) {
                "stable-" -> UpdateChannel.Release
                "pre-" -> UpdateChannel.PreRelease
                else -> if (prerelease) UpdateChannel.PreRelease else UpdateChannel.Release
            }
        }
        val link = "${ProjectLinks.GITHUB}/releases/download/$tag/$assetName"
        if (url != link) return null
        // Same sequence as oruviax/build.gradle.kts, including CI and pre-release builds.
        val code = 10_000L + releaseVersion.substringBefore('-').substringAfterLast('.').toLong()
        if (marker.findAll(body).any { it.groupValues[1].toLongOrNull() != code }) return null
        return UpdateRelease(releaseVersion, code, channel, marker.replace(body, "").trim(), size, assetId, link, sha256)
    }

    fun isNewer(release: UpdateRelease, installedVersion: String, installedCode: Long): Boolean {
        if (release.versionCode <= installedCode) return false
        val installed = installedVersion.substringBefore('-').split('.').map { it.toIntOrNull() ?: return false }
        val remote = release.version.substringBefore('-').split('.').map { it.toIntOrNull() ?: return false }
        if (installed.size != 4 || remote.size != 4) return false
        for (i in remote.indices) if (remote[i] != installed[i]) return remote[i] > installed[i]
        return false
    }
}
