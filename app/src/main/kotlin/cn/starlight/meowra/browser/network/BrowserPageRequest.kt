package cn.starlight.meowra.browser.network

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceResponse
import androidx.webkit.WebResourceResponseCompat
import cn.starlight.meowra.R
import cn.starlight.meowra.browser.history.BrowserHistoryRecording
import cn.starlight.meowra.util.encodeUrlPipes
import kotlinx.coroutines.Dispatchers
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.ResponseBody
import okio.Buffer
import okio.Pipe
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.EmptyCoroutineContext

private val imageReaders = Semaphore(2)

private class ImageReadAhead(body: ResponseBody) : InputStream() {
    private val pipe = Pipe(128L * 1024)
    private val received = Buffer()

    init {
        Dispatchers.IO.dispatch(EmptyCoroutineContext) {
            try {
                body.use {
                    val source = it.source()
                    val buffer = Buffer()
                    while (true) {
                        val count = source.read(buffer, 8192L)
                        if (count < 0) break
                        pipe.sink.write(buffer, count)
                    }
                    pipe.sink.close()
                }
            } catch (_: Exception) {
                pipe.cancel()
            } finally {
                imageReaders.release()
            }
        }
    }

    override fun read() = if (pipe.source.read(received, 1) < 0) -1 else received.readByte().toInt() and 255

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (offset < 0 || length < 0 || offset > buffer.size - length) throw IndexOutOfBoundsException()
        if (length == 0) return 0
        // 只取已经到达的数据，不等缓冲区填满
        val count = pipe.source.read(received, length.toLong()).toInt()
        var copied = 0
        while (copied < count) copied += received.read(buffer, offset + copied, count - copied)
        return count
    }

    override fun close() = pipe.cancel()
}

internal class BrowserPageRequest(
    val url: String, val startedAt: Long, private val visited: Set<String> = emptySet(),
) {
    private val claimed = AtomicBoolean()
    @Volatile private var cancelled = false
    @Volatile private var call: Call? = null
    @Volatile private var readAhead: ImageReadAhead? = null
    @Volatile private var skipHistory = false

    fun canRecord(address: String): Boolean {
        val document = address.substringBefore('#')
        return document !in visited && (!skipHistory || document != url.substringBefore('#'))
    }

    fun cancel() {
        cancelled = true
        call?.cancel()
        readAhead?.close()
    }

    fun responseStream(body: ResponseBody, onImageRead: (() -> Unit)?): InputStream =
        object : FilterInputStream(body.byteStream()) {
            private var remaining = body.contentLength()
            private var pending = onImageRead
            private var probeReads = if (onImageRead != null && remaining >= 256L * 1024) 2 else 0

            private fun consumed(count: Int) {
                val onComplete = pending ?: return
                if (count > 0 && remaining > 0) remaining -= count
                if (count >= 0 && remaining != 0L) return
                pending = null
                if (!cancelled) onComplete()
            }

            override fun read() = super.read().also { consumed(if (it < 0) -1 else 1) }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                val count = super.read(buffer, offset, length)
                consumed(count)
                // 首块直传，确认两次读取都能接收更多数据时才并行读取
                if (probeReads > 0 && length > 8192 && count in 1 until length && --probeReads == 0) {
                    synchronized(this) {
                        if (!cancelled && pending != null && imageReaders.tryAcquire()) {
                            val next = ImageReadAhead(body)
                            readAhead = next
                            `in` = next
                            if (cancelled) next.close()
                        }
                    }
                }
                return count
            }

            @Synchronized
            override fun close() {
                try {
                    if (readAhead != null && pending != null) call?.cancel()
                    super.close()
                } finally {
                    readAhead = null
                    call = null
                    consumed(-1)
                }
            }
        }

    fun redirect(location: String?): BrowserPageRequest? {
        if (visited.size >= 20 || location.isNullOrBlank()) return null
        val current = url.toHttpUrlOrNull() ?: return null
        val next = current.resolve(location.trim().encodeUrlPipes()) ?: return null
        if (next.username.isNotEmpty() || next.password.isNotEmpty()) return null
        val seen = visited + current.toString().substringBefore('#')
        if (next.toString().substringBefore('#') in seen) return null
        val target = if (next.fragment == null && current.fragment != null) {
            next.newBuilder().encodedFragment(current.encodedFragment).build().toString()
        } else next.toString()
        return BrowserPageRequest(target, startedAt, seen)
    }

    fun interceptMainGet(
        context: Context, address: String, requestHeaders: Map<String, String>, userAgent: String,
        disableCache: Boolean, refererFix: Boolean, cookieIntercept: Boolean,
        history: BrowserHistoryRecording.Page?, onImageRead: () -> Unit, onRedirect: (BrowserPageRequest) -> Unit,
    ): WebResourceResponse? {
        if (claimed.get()) return null
        val target = address.toHttpUrlOrNull() ?: return null
        if (address != url) {
            val expected = url.toHttpUrlOrNull() ?: return null
            if (target.toString().substringBefore('#') != expected.toString().substringBefore('#')) return null
        }
        if (target.username.isNotEmpty() || target.password.isNotEmpty() || !claimed.compareAndSet(false, true)) return null
        try {
            val headers = if (cookieIntercept) requestHeaders else requestHeaders.toMutableMap().apply {
                val cookies = CookieManager.getInstance()
                if (cookies.acceptCookie()) cookies.getCookie(target.toString())?.let { put("Cookie", it) }
            }
            val active = browserPageGet(context.cacheDir, target, userAgent, headers, disableCache, refererFix)
            call = active
            if (cancelled) active.cancel()
            val response = active.execute()
            try {
                val cookies = response.networkResponse?.headers("Set-Cookie").orEmpty()
                if (cookies.isNotEmpty() && (!cookieIntercept || response.isRedirect)) {
                    val manager = CookieManager.getInstance()
                    if (manager.acceptCookie()) cookies.forEach { manager.setCookie(target.toString(), it) }
                }
                if (response.isRedirect) {
                    skipHistory = true
                    val next = redirect(response.header("Location")) ?: throw IOException("Invalid redirect")
                    // WebView 不接受 3xx，先通知主线程导航到目标地址，再收尾旧响应
                    call = null
                    if (!cancelled) {
                        history?.resolvedLink(next.url)
                        onRedirect(next)
                    }
                    response.closeRedirect()
                    return WebResourceResponse("text/plain", null, 204, "No Content", emptyMap(), "".byteInputStream())
                }
                if (response.code !in 200..299 && response.code !in 400..599) throw IOException("Invalid response code")
                val type = response.body.contentType()
                val mime = type?.let { "${it.type}/${it.subtype}" }.orEmpty()
                val reason = response.message.takeIf { it.isNotBlank() && it.all { c -> c in ' '..'~' } }
                    ?: response.code.toString()
                val responseHeaders = response.headers.toMultimap()
                    .filterKeys { it != "set-cookie" && it != "transfer-encoding" && it != "connection" }
                    .mapValues { it.value.joinToString(", ") }
                val stream = responseStream(response.body, onImageRead.takeIf { type?.type == "image" })
                skipHistory = !response.isSuccessful || response.code in 204..206 || mime.endsWith("/json") || mime.endsWith("+json")
                if (skipHistory && !cancelled) history?.discard(0)
                val content = if (history == null || skipHistory || cancelled) stream else {
                    history.response(url, mime, response.body.contentLength(), stream)
                }
                return WebResourceResponseCompat(
                    mime, type?.charset()?.name(), response.code, reason, responseHeaders, content,
                ).apply {
                    if (cookieIntercept && cookies.isNotEmpty()) setCookies(cookies)
                }.toWebResourceResponse()
            } catch (error: Exception) {
                response.close()
                throw error
            }
        } catch (_: Exception) {
            call = null
            // 已发送的请求失败后不能再交给 WebView 重发
            return WebResourceResponse(
                "text/plain", "UTF-8", 502, "Bad Gateway", mapOf("Cache-Control" to "no-store"),
                context.getString(R.string.browser_page_load_failed).byteInputStream(),
            )
        }
    }
}
