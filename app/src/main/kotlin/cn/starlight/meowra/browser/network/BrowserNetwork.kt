package cn.starlight.meowra.browser.network

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.DnsCache
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.android.AndroidDns
import java.io.File
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration.Companion.seconds

internal val browserClient by lazy {
    OkHttpClient.Builder()
        .apply {
            // 合并预解析和正式请求的同域名查询，地址有效期仍由系统管理
            if (Build.VERSION.SDK_INT >= 29) {
                val cache = DnsCache(minimumTimeToLive = 0.seconds, failureTimeToLive = 0.seconds, maxEntryCount = 128)
                dns(AndroidDns(dnsCache = cache))
            }
        }
        .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            // 关闭连接重试后，OkHttp 仍会重发带 Retry-After: 0 的 503，导致随机接口重复抽取
            if (response.code == 503 && response.header("Retry-After")?.toLongOrNull() == 0L) {
                response.newBuilder().removeHeader("Retry-After").build()
            } else response
        }
        .connectTimeout(5.seconds)
        .readTimeout(5.seconds)
        .build()
}

private val downloadClient by lazy {
    browserClient.newBuilder().connectTimeout(4.seconds).readTimeout(4.seconds).build()
}

private val uncachedPageClient by lazy {
    browserClient.newBuilder().connectTimeout(10.seconds).readTimeout(15.seconds).build()
}

private var pageClient: OkHttpClient? = null

private fun pageCacheDirectory(cacheDir: File) = File(cacheDir, "browser-http")

internal fun browserPageCache(cacheDir: File): Cache? =
    if (pageCacheDirectory(cacheDir).isDirectory) browserPageClient(cacheDir).cache else null

@Synchronized
internal fun browserPageClient(cacheDir: File): OkHttpClient = pageClient ?: uncachedPageClient.newBuilder()
    .cache(Cache(pageCacheDirectory(cacheDir), 64L * 1024 * 1024))
    .addNetworkInterceptor { chain ->
        val response = chain.proceed(chain.request())
        if (response.header("Set-Cookie") != null) response.newBuilder().header("Cache-Control", "no-store").build()
        else response.newBuilder().addHeader("Vary", "User-Agent, Referer").build()
    }
    .build().also { pageClient = it }

internal fun imageReferer(address: String): String? {
    val source = runCatching { URI(address) }.getOrNull() ?: return null
    if (!source.scheme.equals("https", true) || source.rawUserInfo != null || (source.port != -1 && source.port != 443)) return null
    val host = source.host?.lowercase() ?: return null
    return when {
        host == "i.pximg.net" -> "https://www.pixiv.net/"
        host == "sinaimg.cn" || host.endsWith(".sinaimg.cn") ||
            host == "sinaimg.com" || host.endsWith(".sinaimg.com") -> "https://weibo.com/"
        else -> null
    }
}

internal fun browserPageGet(
    cacheDir: File, url: HttpUrl, userAgent: String, headers: Map<String, String>, disableCache: Boolean, refererFix: Boolean,
): Call {
    val request = Request.Builder().url(if (url.fragment == null) url else url.newBuilder().fragment(null).build())
        .header("User-Agent", userAgent)
        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/*,*/*;q=0.8")
    var bypass = disableCache
    for ((name, value) in headers) {
        when (name.lowercase()) {
            "cookie" -> if (value.isNotBlank()) {
                request.header(name, value)
                bypass = true
            }
            "accept", "accept-language", "upgrade-insecure-requests",
            "sec-ch-ua", "sec-ch-ua-mobile", "sec-ch-ua-platform",
            "sec-fetch-dest", "sec-fetch-mode", "sec-fetch-site", "sec-fetch-user" -> request.header(name, value)
        }
    }
    if (bypass) request.header("Cache-Control", "no-cache, no-store")
    if (refererFix) imageReferer(url.toString())?.let { request.header("Referer", it) }
    return (if (bypass) uncachedPageClient else browserPageClient(cacheDir)).newCall(request.build())
}

internal fun Response.closeRedirect() {
    // HTTP/1.1 关闭时可能等待读完剩余正文，跨站跳转用不到这条连接
    if (protocol == Protocol.HTTP_1_1 && networkResponse != null && body.contentLength() != 0L) {
        val from = request.url
        val to = header("Location")?.let { from.resolve(it) }
        if (to != null && (from.host != to.host || from.port != to.port || from.scheme != to.scheme)) {
            Dispatchers.IO.dispatch(EmptyCoroutineContext) { runCatching { close() } }
            return
        }
    }
    close()
}

internal suspend fun <T> browserGet(
    address: URI, userAgent: String, accept: String, disableCache: Boolean = false, referer: String? = null,
    download: Boolean = false, read: (Response) -> T,
): T = withContext(Dispatchers.IO) {
    val request = Request.Builder().url(address.toURL())
        .header("User-Agent", userAgent)
        .header("Accept", accept)
    if (disableCache) request.header("Cache-Control", "no-cache, no-store")
    if (referer != null) request.header("Referer", referer)
    val call = (if (download) downloadClient else browserClient).newCall(request.build())
    suspendCancellableCoroutine { continuation ->
        // 取消时连同阻塞中的连接和响应读取一起中止
        continuation.invokeOnCancellation { call.cancel() }
        continuation.resumeWith(runCatching {
            val response = call.execute()
            if (!response.isRedirect) return@runCatching response.use(read)
            try {
                read(response)
            } finally {
                response.closeRedirect()
            }
        })
    }
}
