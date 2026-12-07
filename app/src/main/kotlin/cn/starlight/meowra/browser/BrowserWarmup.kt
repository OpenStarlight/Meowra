package cn.starlight.meowra.browser

import android.content.Context
import android.util.Log
import android.webkit.WebSettings
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewOutcomeReceiver
import androidx.webkit.WebViewStartUpConfig
import androidx.webkit.WebViewStartUpResult
import androidx.webkit.WebViewStartupException
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.EmptyCoroutineContext

internal object BrowserWarmup {
    private var started = false
    private var systemUserAgent: String? = null
    var isReady by mutableStateOf(false)
        private set

    @MainThread
    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        val reportFailure: (Throwable) -> Unit = { Log.w("BrowserWarmup", "WebView 预热失败", it) }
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
                        isReady = true
                        runCatching { defaultUserAgent(app) }.onFailure(reportFailure)
                    }

                    override fun onError(error: WebViewStartupException) = reportFailure(error)
                },
            )
        }.onFailure(reportFailure)
    }

    @MainThread
    fun defaultUserAgent(context: Context): String = systemUserAgent
        ?: WebSettings.getDefaultUserAgent(context.applicationContext).also { systemUserAgent = it }
}
