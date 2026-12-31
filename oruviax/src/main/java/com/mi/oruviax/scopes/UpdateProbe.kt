package com.mi.oruviax.scopes

import android.content.Context
import android.net.http.HttpEngine
import android.net.http.HttpException
import android.net.http.UrlRequest
import android.net.http.UrlResponseInfo
import android.os.CancellationSignal
import android.os.SystemClock
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Runs only for user-opened package details. Use a separate memory-only
 * HTTP engine without the system updater's session or request interceptors. */
internal class UpdateProbe(private val app: Context, private val cancel: CancellationSignal) {
    private val end = SystemClock.elapsedRealtime() + 12_000L

    private companion object {
        private var engine: HttpEngine? = null

        @Synchronized fun client(app: Context): HttpEngine = engine ?: HttpEngine.Builder(app)
            .setEnableHttpCache(HttpEngine.Builder.HTTP_CACHE_DISABLED, 0).build().also { engine = it }
    }

    // Called from the single package-info worker, never from the callback executor.
    fun read(url: String): LinkReply {
        cancel.throwIfCanceled()
        val left = minOf(4_000L, end - SystemClock.elapsedRealtime())
        if (left <= 0L) throw SocketTimeoutException()
        val result = CompletableFuture<LinkReply?>()
        val callback = object : UrlRequest.Callback {
            override fun onRedirectReceived(request: UrlRequest, info: UrlResponseInfo, target: String) {
                result.complete(LinkReply(info.httpStatusCode, location = target))
                request.cancel()
            }

            override fun onResponseStarted(request: UrlRequest, info: UrlResponseInfo) {
                if (info.httpStatusCode == 200 || info.httpStatusCode == 206) {
                    request.read(ByteBuffer.allocateDirect(4))
                } else {
                    result.complete(LinkReply(info.httpStatusCode))
                    request.cancel()
                }
            }

            override fun onReadCompleted(request: UrlRequest, info: UrlResponseInfo, buffer: ByteBuffer) {
                if (buffer.hasRemaining()) {
                    request.read(buffer)
                    return
                }
                val header = info.headers.asList
                fun field(name: String) = header.singleOrNull { it.key.equals(name, true) }?.value
                val signature = ByteArray(4)
                buffer.flip()
                buffer.get(signature)
                result.complete(LinkReply(info.httpStatusCode, contentType = field("Content-Type"),
                    length = field("Content-Length")?.toLongOrNull(), range = field("Content-Range"),
                    prefix = signature))
                request.cancel()
            }

            override fun onFailed(request: UrlRequest, info: UrlResponseInfo?, error: HttpException) {
                result.complete(null)
            }

            override fun onSucceeded(request: UrlRequest, info: UrlResponseInfo) {
                // EOF before the four-byte header.
                result.complete(LinkReply(info.httpStatusCode))
            }

            override fun onCanceled(request: UrlRequest, info: UrlResponseInfo?) {
                result.complete(null)
            }
        }
        val request = try {
            client(app).newUrlRequestBuilder(url, app.mainExecutor, callback)
                .addHeader("Range", "bytes=0-3")
                .setCacheDisabled(true)
                .build()
        } catch (_: RuntimeException) {
            throw IOException()
        }
        try {
            cancel.setOnCancelListener {
                result.cancel(false)
                request.cancel()
            }
            cancel.throwIfCanceled()
            request.start()
            return result.get(left, TimeUnit.MILLISECONDS) ?: throw IOException()
        } catch (_: TimeoutException) {
            throw SocketTimeoutException()
        } finally {
            cancel.setOnCancelListener(null)
            request.cancel()
        }
    }
}
