package cn.starlight.meowra.browser

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.webkit.WebSettings
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewOutcomeReceiver
import androidx.webkit.WebViewStartUpConfig
import androidx.webkit.WebViewStartUpResult
import androidx.webkit.WebViewStartupException
import cn.starlight.meowra.browser.network.browserClient
import cn.starlight.meowra.browser.network.browserPageClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Proxy
import java.net.URI
import kotlin.coroutines.EmptyCoroutineContext

@OptIn(Profile.ExperimentalWarmUpRendererProcess::class)
internal object BrowserWarmup {
    private var started = false
    private val ready = CompletableDeferred<Boolean>()
    private var systemUserAgent: String? = null
    private val recentHosts = linkedMapOf<String, Long>()

    @MainThread
    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        Dispatchers.IO.dispatch(EmptyCoroutineContext) {
            runCatching { browserPageClient(app.cacheDir).cache?.initialize() }
                .onFailure { Log.w("BrowserWarmup", "网络初始化失败", it) }
        }
        val reportFailure: (Throwable) -> Unit = {
            ready.complete(false)
            Log.w("BrowserWarmup", "WebView 预热失败", it)
        }
        runCatching {
            WebViewCompat.startUpWebView(
                app,
                WebViewStartUpConfig.Builder { task ->
                    Dispatchers.IO.dispatch(EmptyCoroutineContext) {
                        runCatching { task.run() }.onFailure(reportFailure)
                    }
                }.build(),
                object : WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException> {
                    override fun onResult(result: WebViewStartUpResult) {
                        systemUserAgent = runCatching { WebSettings.getDefaultUserAgent(app) }.getOrNull()
                        runCatching {
                            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) &&
                                WebViewFeature.isFeatureSupported(WebViewFeature.WARM_UP_RENDERER_PROCESS)
                            ) {
                                ProfileStore.getInstance().getProfile(Profile.DEFAULT_PROFILE_NAME)?.warmUpRendererProcess()
                            }
                        }.onFailure { Log.w("BrowserWarmup", "渲染进程预热失败", it) }
                        ready.complete(true)
                    }

                    override fun onError(error: WebViewStartupException) = reportFailure(error)
                },
            )
        }.onFailure(reportFailure)
    }

    @MainThread
    suspend fun awaitReady(context: Context): Boolean {
        start(context)
        if (ready.isCompleted) return ready.await()
        return withTimeoutOrNull(2_000) { ready.await() } == true
    }

    @MainThread
    suspend fun defaultUserAgent(context: Context): String {
        systemUserAgent?.let { return it }
        awaitReady(context)
        return systemUserAgent ?: WebSettings.getDefaultUserAgent(context.applicationContext).also { systemUserAgent = it }
    }

    @MainThread
    fun warmDns(url: String) {
        if (!url.startsWith("https://", true)) return
        val end = url.indexOfAny(charArrayOf('/', '?', '#'), 8)
        val origin = runCatching { URI((if (end < 0) url else url.substring(0, end)) + "/") }.getOrNull() ?: return
        val host = origin.host?.lowercase() ?: return
        if (origin.rawUserInfo != null) return
        val now = SystemClock.elapsedRealtime()
        if (recentHosts[host]?.let { now - it < 10_000 } == true) return
        recentHosts.entries.removeAll { now - it.value >= 10_000 }
        if (recentHosts.size >= 16) recentHosts.remove(recentHosts.keys.first())
        recentHosts[host] = now
        Dispatchers.IO.dispatch(EmptyCoroutineContext) {
            runCatching {
                val client = browserClient
                if (client.proxy == null && client.proxySelector.select(origin).all { it.type() == Proxy.Type.DIRECT }) {
                    client.dns.lookup(host)
                }
            }.onFailure { Log.d("BrowserWarmup", "域名预解析失败") }
        }
    }
}
