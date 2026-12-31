package com.mi.oruviax.scopes

import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.*
import org.junit.Test

class UpdateLinksTest {
    private val check = "https://component-ota-cn.allawntech.com/downloadCheck?v=1"
    private val direct = "https://updates.allawnfs.com/one%2Ftwo.zip?version=a%2Bb"
    private val ok = LinkReply(206, contentType = "application/zip", range = "bytes 0-3/5000000012",
        length = 4, prefix = byteArrayOf(80, 75, 3, 4))
    private fun item(vararg sources: String) =
        UpdatePackage("update", "1", 0, 5_000_000_012L, "checksum", sources.toList())

    @Test fun selectsExistingLinksWithoutRequests() {
        val result = UpdateLinks { error("Unexpected network") }.forPackage(item(check, direct, direct, "http://example.org/a.zip"))
        assertEquals(listOf(direct, "http://example.org/a.zip"), result.urls)
        assertNull(result.error)
    }

    @Test fun preservesEscapingAndFollowsPublicRedirects() {
        val routes = arrayListOf<String>()
        val resolver = UpdateLinks {
            routes += it
            when (it) {
                check -> LinkReply(302, "/download?v=2")
                direct -> ok
                else -> LinkReply(307, direct)
            }
        }
        assertEquals(listOf(direct), resolver.forPackage(item(check)).urls)
        assertEquals(listOf(check, "https://component-ota-cn.allawntech.com/download?v=2", direct), routes)
        assertEquals(listOf(direct), resolver.forPackage(item(check)).urls)
        assertEquals(3, routes.size)
    }

    @Test fun doesNotFollowUntrustedOrLoopingRedirects() {
        val invalid = listOf("https://cdn.allawnfs.com.invalid/file.zip", "http://updates.allawnfs.com/file.zip",
            "https://user@updates.allawnfs.com/x", "https://updates.allawnfs.com:1234/x",
            "file:///storage/update.zip", "//localhost/a", "/bad path", "https://updates.allawnfs.com/download",
            check, null)
        for (location in invalid) {
            var probes = 0
            val result = UpdateLinks { probes++; LinkReply(302, location) }.forPackage(item(check))
            assertEquals(1, probes)
            assertTrue(result.urls.isEmpty())
            assertEquals(LinkProblem.Invalid, result.error)
        }
    }

    @Test fun filtersUnknownCheckEndpointsWithoutContactingThem() {
        val resolver = UpdateLinks { error("Unexpected network") }
        for (bad in listOf("https://example.org/downloadCheck?x=1", "https://component-ota.allawnos.com.bad/download/",
            "http://component-ota.allawnos.com/download", "https://cdn.allawnfs.com/downloadCheck",
            "https://example.org/%64ownloadCheck", "https://example.org/Download/")) {
            assertTrue(resolver.forPackage(item(bad)).urls.isEmpty())
        }
    }

    @Test fun readsOnlyPlausibleOtaDataWithExpectedTotalSize() {
        val bytes = 5_000_000_012L
        assertTrue(ok.matchesPackage(bytes))
        assertTrue(LinkReply(200, length = bytes, prefix = "CrAU".toByteArray()).matchesPackage(bytes))
        assertFalse(ok.matchesPackage(bytes + 1))
        assertFalse(ok.copy(length = 5).matchesPackage(bytes))
        assertFalse(ok.copy(range = "bytes 1-4/$bytes").matchesPackage(bytes))
        assertFalse(ok.copy(contentType = "text/html").matchesPackage(bytes))
        assertFalse(ok.copy(contentType = "application/json").matchesPackage(bytes))
        assertFalse(ok.copy(prefix = "HTML".toByteArray()).matchesPackage(bytes))
        assertFalse(ok.copy(status = 403).matchesPackage(bytes))
        assertFalse(ok.copy(range = null).matchesPackage(bytes))
        assertFalse(ok.copy(range = "bytes 0-3/*").matchesPackage(bytes))
        assertFalse(ok.copy(status = 200).matchesPackage(bytes))
    }

    @Test fun failuresCannotBecomeDownloadLinks() {
        for ((code, reason) in listOf(401 to LinkProblem.Authorization, 403 to LinkProblem.Authorization,
            410 to LinkProblem.Expired, 503 to LinkProblem.Server)) {
            val result = UpdateLinks { LinkReply(code) }.forPackage(item(check))
            assertTrue(result.urls.isEmpty())
            assertEquals(reason, result.error)
            assertEquals(code, result.status)
        }
        assertEquals(LinkProblem.Timeout, UpdateLinks { throw SocketTimeoutException() }.forPackage(item(check)).error)
        assertEquals(LinkProblem.Network, UpdateLinks { throw IOException() }.forPackage(item(check)).error)
        assertEquals(LinkProblem.Invalid, UpdateLinks { ok.copy(length = 5) }.forPackage(item(check)).error)
    }

    @Test fun triesAlternateSourcesWithoutSharingResultsAcrossPackageSizes() {
        val fallback = "https://component-ota.allawnos.com/download/"
        val resolver = UpdateLinks { if (it == check) LinkReply(410) else ok }
        assertEquals(listOf(fallback), resolver.forPackage(item(check, fallback)).urls)
        assertTrue(resolver.forPackage(item(fallback).copy(bytes = 92)).urls.isEmpty())
        assertTrue(resolver.forPackage(item(fallback).copy(bytes = 0)).urls.isEmpty())
    }

    @Test fun limitsRedirectsAndNetworkWorkAcrossAnEntireDialog() {
        var count = 0
        val resolver = UpdateLinks { LinkReply(303, "/download?v=" + ++count) }
        assertFalse(resolver.forPackage(item("$check&first")).urls.isNotEmpty())
        assertEquals(6, count)
        repeat(30) { assertTrue(resolver.forPackage(item("$check&index=$it")).urls.isEmpty()) }
        assertEquals(16, count)
    }
}
