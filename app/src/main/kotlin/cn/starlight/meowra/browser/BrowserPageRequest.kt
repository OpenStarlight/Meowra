package cn.starlight.meowra.browser

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import androidx.webkit.WebResourceResponseCompat
import cn.starlight.meowra.R
import cn.starlight.meowra.util.encodeUrlPipes
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.ResponseBody
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean

internal class BrowserPageRequest(
    val url: String, val startedAt: Long, private val visited: Set<String> = emptySet(),
) {
    private val claimed = AtomicBoolean()
    @Volatile private var cancelled = false
    @Volatile private var call: Call? = null

    fun cancel() {
        cancelled = true
        call?.cancel()
    }

    fun responseStream(body: ResponseBody, onImageRead: (() -> Unit)?): InputStream =
        object : FilterInputStream(body.byteStream()) {
            private var remaining = body.contentLength()
            private var pending = onImageRead

            private fun consumed(count: Int) {
                val onComplete = pending ?: return
                if (count > 0 && remaining > 0) remaining -= count
                if (count >= 0 && remaining != 0L) return
                pending = null
                if (!cancelled) onComplete()
            }

            override fun read() = super.read().also { consumed(if (it < 0) -1 else 1) }

            override fun read(buffer: ByteArray, offset: Int, length: Int) =
                super.read(buffer, offset, length).also { consumed(it) }

            override fun close() {
                try {
                    super.close()
                } finally {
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

    fun intercept(
        context: Context, request: WebResourceRequest, userAgent: String, disableCache: Boolean, refererFix: Boolean,
        cookieIntercept: Boolean, onImageRead: () -> Unit, onRedirect: (BrowserPageRequest) -> Unit,
    ): WebResourceResponse? {
        if (!request.isForMainFrame || request.method != "GET" || claimed.get()) return null
        val address = request.url.toString()
        val target = address.toHttpUrlOrNull() ?: return null
        if (address != url) {
            val expected = url.toHttpUrlOrNull() ?: return null
            if (target.toString().substringBefore('#') != expected.toString().substringBefore('#')) return null
        }
        if (target.username.isNotEmpty() || target.password.isNotEmpty() || !claimed.compareAndSet(false, true)) return null
        try {
            val headers = if (cookieIntercept) request.requestHeaders else request.requestHeaders.toMutableMap().apply {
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
                    val next = redirect(response.header("Location")) ?: throw IOException("Invalid redirect")
                    // WebView 不接受 3xx，先通知主线程导航到目标地址，再收尾旧响应
                    call = null
                    if (!cancelled) onRedirect(next)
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
                return WebResourceResponseCompat(
                    mime, type?.charset()?.name(), response.code, reason, responseHeaders, stream,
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
