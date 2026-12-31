package com.mi.oruviax.ui.update

import org.junit.Assert.*
import org.junit.Test

class UpdateReleasesTest {
    private fun candidate(
        tag: String = "oruviax-v17.0.3.304",
        name: String = "OruviaX-17.0.3.304-EX01-debug.apk",
        body: String = "改进首页\n<!-- oruviax-version-code: 10304 -->",
        url: String = "https://github.com/MiToverG422/OruviaX/releases/download/$tag/$name",
        variant: String = "debug",
        draft: Boolean = false,
        pre: Boolean = false,
        size: Long = 1234L,
        digest: String? = null,
    ) = UpdateReleases.candidate(tag, draft, pre, body, variant, name, 456, size, url, digest)

    @Test fun stableFiltersOldProjectAndRejectsItsDownloadLinks() {
        val link = requireNotNull(candidate()).url
        assertNull(candidate(url = link.replace("/OruviaX/", "/ONextBox/")))
        assertNull(candidate(tag = "v17.0.3.304"))
        assertNull(candidate(tag = "ci-latest"))
        assertNull(candidate(name = "ONextBox-17.0.3.304-EX01-debug.apk"))
        assertNull(candidate(name = "another-oruviax-debug.apk"))
        assertNull(candidate(draft = true))
        assertNull(candidate(variant = "release"))
        assertNull(candidate(name = "oruviax-release-unsigned.apk", variant = "release"))
        val release = requireNotNull(candidate())
        assertEquals(10304L, release.versionCode)
        assertEquals("17.0.3.304", release.version)
        assertEquals("改进首页", release.notes)
        assertEquals(UpdateChannel.Release, release.channel)
        assertEquals(UpdateChannel.Release, candidate(name = "oruviax-release.apk", variant = "release")?.channel)
    }

    @Test fun releaseTagsAndAssetsUseTheCorrectBrandSpelling() {
        assertEquals("oruviax-ci-latest", CI_TAG)
        assertNotNull(candidate(tag = "OruviaX-v17.0.3.304", name = "oruviax-debug.apk"))
        assertNull(candidate(tag = "ourviax-v17.0.3.304"))
        assertNull(candidate(name = "ourviax-debug.apk"))
    }

    @Test fun channelsNeverMix() {
        assertEquals(UpdateChannel.Release, candidate(tag = "oruviax-stable-v17.0.3.304", pre = true)?.channel)
        assertNull(candidate(tag = "stable-v17.0.3.304", pre = true))
        assertEquals(UpdateChannel.PreRelease, candidate(pre = true)?.channel)
        assertEquals(UpdateChannel.PreRelease, candidate(tag = "oruviax-pre-v17.0.3.304")?.channel)
        val ci = "OruviaX-17.0.3.304-CI-ff03bda9-EX01-debug.apk"
        assertNull(candidate(name = ci))
        assertNull(candidate(tag = CI_TAG))
        assertNull(candidate(tag = CI_TAG, name = "oruviax-debug.apk"))
        assertEquals(UpdateChannel.Ci, candidate(tag = CI_TAG, name = ci, pre = true)?.channel)
        assertEquals("17.0.3.304-CI-ff03bda9", candidate(tag = CI_TAG, name = ci)?.version)
    }

    @Test fun versionCodeAndNumericVersionMustBothAdvance() {
        val release = requireNotNull(candidate())
        assertTrue(UpdateReleases.isNewer(release, "17.0.3.99", 10099))
        assertTrue(UpdateReleases.isNewer(release, "17.0.3.303-CI-abcd1234", 10303))
        assertFalse(UpdateReleases.isNewer(release, "17.0.3.304", 10304))
        assertFalse(UpdateReleases.isNewer(release, "17.0.3.303", 10305))
        assertFalse(UpdateReleases.isNewer(release, "17.0.4.301", 10301))
        assertFalse(UpdateReleases.isNewer(release, "broken", 0))
    }

    @Test fun metadataCannotRedirectReplaceOrDowngradeAnAsset() {
        assertNull(candidate(tag = "oruviax-v17.0.3.310"))
        assertNull(candidate(body = "<!-- oruviax-version-code: 10303 -->"))
        assertNull(candidate(url = "https://github.com.example.org/x.apk"))
        assertNull(candidate(url = "https://github.com/MiToverG422/OruviaX/releases/download/other/other.apk"))
        assertNull(candidate(size = 0))
        assertNull(candidate(size = MAX_APK_BYTES + 1))
        assertNull(candidate(digest = "sha256:xyz"))
        assertNotNull(candidate(digest = "sha256:" + "0".repeat(64)))
    }
}
