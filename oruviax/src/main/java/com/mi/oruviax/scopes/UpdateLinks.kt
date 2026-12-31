package com.mi.oruviax.scopes

import java.io.IOException
import java.net.URI
import java.net.SocketTimeoutException

internal data class UpdatePackage(val name: String, val version: String, val type: Int,
                                  val bytes: Long, val checksum: String, val sources: List<String>)

internal enum class LinkProblem { Authorization, Timeout, Network, Invalid, Expired, Server }

internal data class PackageLinks(val urls: List<String>, val error: LinkProblem? = null, val status: Int? = null)

internal data class LinkReply(val status: Int, val location: String? = null, val contentType: String? = null,
                              val length: Long? = null, val range: String? = null,
                              val prefix: ByteArray = byteArrayOf())

internal fun cachedPackageLink(value: String?): String? {
    val link = value?.trim()?.takeIf { it.isNotEmpty() && it.length <= 65_536 } ?: return null
    return runCatching {
        val url = URI(link)
        link.takeIf {
            (url.scheme.equals("https", true) || url.scheme.equals("http", true)) &&
                !url.host.isNullOrEmpty() && url.userInfo == null && url.fragment == null
        }
    }.getOrNull()
}

private val otaDomains = listOf("allawnfs.com", "allawntech.com", "allawnos.com")
private val checkHost = Regex("""component-ota(?:-[a-z0-9]+)*\.(?:allawntech|allawnos)\.com""")
private val firstBytes = Regex("""bytes\s+0-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)
private val zipHeader = byteArrayOf(0x50, 0x4b, 3, 4)
private val payloadHeader = byteArrayOf(0x43, 0x72, 0x41, 0x55)

private fun URI.isCheck(): Boolean {
    val name = path.orEmpty().trimEnd('/').substringAfterLast('/')
    return name.equals("downloadCheck", true) || name.equals("download", true)
}

// Keep legacy direct URLs available offline. A check endpoint is never a
// cached direct link, even when a previous download selected it as active_url.
internal fun UpdatePackage.directLinks() = sources.mapNotNull(::cachedPackageLink)
    .filterNot { URI(it).isCheck() }.distinct()

private fun publicRoute(url: String): URI? {
    val uri = URI(cachedPackageLink(url) ?: return null)
    val host = uri.host.lowercase()
    if (!uri.scheme.equals("https", true) || uri.port !in listOf(-1, 443) ||
        otaDomains.none { host == it || host.endsWith(".$it") }) return null
    if (uri.isCheck() && (!checkHost.matches(host) || uri.path.trimEnd('/').count { it == '/' } != 1)) return null
    return uri
}

internal fun LinkReply.matchesPackage(expected: Long): Boolean {
    if (expected < 4) return false
    val media = contentType.orEmpty().lowercase().trim()
    if (media.startsWith("text/") || "json" in media || "xml" in media) return false
    when (status) {
        200 -> if (length != expected) return false
        206 -> {
            val parts = firstBytes.matchEntire(range.orEmpty().trim())?.groupValues ?: return false
            val last = parts[1].toLongOrNull() ?: return false
            if (last !in 3L until expected || parts[2].toLongOrNull() != expected ||
                length != null && length != last + 1) return false
        }
        else -> return false
    }
    return prefix.contentEquals(zipHeader) || prefix.contentEquals(payloadHeader)
}

/** One instance per dialog. Never send custom authorization headers or cookies.
 * Each redirect is checked before the next request. Keep the URL byte-for-byte. */
internal class UpdateLinks(private val probe: (String) -> LinkReply) {
    private val results = mutableMapOf<Pair<String, Long>, PackageLinks>()
    private var remaining = 16

    fun forPackage(item: UpdatePackage): PackageLinks {
        val direct = item.directLinks()
        if (direct.isNotEmpty()) return PackageLinks(direct)
        var failure = PackageLinks(emptyList(), LinkProblem.Invalid)
        for (source in item.sources.mapNotNull(::cachedPackageLink).distinct()) {
            if (!URI(source).isCheck()) continue
            val result = results.getOrPut(source to item.bytes) {
                try {
                    resolve(source, item.bytes)
                } catch (_: SocketTimeoutException) {
                    PackageLinks(emptyList(), LinkProblem.Timeout)
                } catch (_: IOException) {
                    PackageLinks(emptyList(), LinkProblem.Network)
                }
            }
            if (result.urls.isNotEmpty()) return result
            if (failure.error != LinkProblem.Authorization) failure = result
        }
        return failure
    }

    private fun resolve(source: String, bytes: Long): PackageLinks {
        fun failed(reason: LinkProblem, status: Int? = null) = PackageLinks(emptyList(), reason, status)
        if (bytes < 4) return failed(LinkProblem.Invalid)
        var url = source
        val visited = hashSetOf<String>()
        repeat(6) {
            val uri = publicRoute(url) ?: return failed(LinkProblem.Invalid)
            if (!visited.add(url)) return failed(LinkProblem.Invalid)
            if (remaining-- <= 0) return failed(LinkProblem.Timeout)
            val reply = probe(url)
            when (reply.status) {
                301, 302, 303, 307, 308 -> {
                    val location = reply.location?.takeIf { it.length in 1..65_536 }
                        ?: return failed(LinkProblem.Invalid)
                    url = runCatching { uri.resolve(location).toString() }.getOrNull()
                        ?: return failed(LinkProblem.Invalid)
                }
                401, 403 -> return failed(LinkProblem.Authorization, reply.status)
                404, 410 -> return failed(LinkProblem.Expired, reply.status)
                200, 206 -> return if (reply.matchesPackage(bytes)) PackageLinks(listOf(url))
                    else failed(LinkProblem.Invalid)
                else -> return failed(LinkProblem.Server, reply.status)
            }
        }
        return failed(LinkProblem.Invalid)
    }
}
