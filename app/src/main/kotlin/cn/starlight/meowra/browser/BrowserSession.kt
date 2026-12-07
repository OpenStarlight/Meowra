package cn.starlight.meowra.browser

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async

internal class BrowserSession(private val scope: CoroutineScope) {
    class JsonRequest(val startedAt: Long, val result: Deferred<String?>)

    val pages = mutableStateListOf<BrowserPage>()
    var index by mutableIntStateOf(0)
    var pendingJson by mutableStateOf<JsonRequest?>(null)
        private set
    var rendererLost by mutableStateOf(false)
    var historyJob: Job? = null
    private var started = false
    private var closed = false
    private var preparedPage: BrowserPage? = null

    fun start(context: Context, url: String, imageLinkKey: String?, backgroundColor: Int, settings: BrowserSettings) {
        if (started || closed) return
        started = true
        load(context, url, imageLinkKey, backgroundColor, settings)
    }

    fun load(context: Context, url: String, imageLinkKey: String?, backgroundColor: Int, settings: BrowserSettings) {
        if (closed || pendingJson != null) return
        val startedAt = SystemClock.elapsedRealtime()
        if (imageLinkKey == null) {
            openPage(context, url, backgroundColor, settings, startedAt)
        } else {
            val result = scope.async(start = CoroutineStart.UNDISPATCHED) {
                try {
                    resolveBrowserJsonLink(
                        url, imageLinkKey, settings.userAgent.header ?: BrowserWarmup.defaultUserAgent(context), settings.disableCache,
                    )
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    null
                }
            }
            pendingJson = JsonRequest(startedAt, result)
        }
    }

    fun prepareFirstPage(context: Context, backgroundColor: Int, settings: BrowserSettings) {
        if (!closed && pages.isEmpty() && preparedPage == null && pendingJson?.result?.isCompleted == false) {
            preparedPage = BrowserPage(context, backgroundColor, settings, onRendererGone = ::onRendererGone)
        }
    }

    fun finishJson(request: JsonRequest, context: Context, url: String?, backgroundColor: Int, settings: BrowserSettings) {
        if (closed || pendingJson !== request) return
        pendingJson = null
        if (url == null) {
            preparedPage?.close()
            preparedPage = null
        } else {
            openPage(context, url, backgroundColor, settings, request.startedAt)
        }
    }

    private fun openPage(context: Context, url: String, backgroundColor: Int, settings: BrowserSettings, startedAt: Long) {
        val first = pages.isEmpty()
        val next = if (first) 0 else index + 1
        val page = preparedPage ?: BrowserPage(context, backgroundColor, settings, first, onRendererGone = ::onRendererGone)
        preparedPage = null
        pages.add(next, page)
        index = next
        page.load(url, startedAt)
    }

    private fun onRendererGone(failed: BrowserPage) {
        if (preparedPage === failed) preparedPage = null
        val failedIndex = pages.indexOf(failed)
        if (failedIndex < 0) return
        if (failedIndex == index) rendererLost = true
        pages.removeAt(failedIndex)
        index = if (failedIndex < index) index - 1 else index.coerceAtMost(pages.lastIndex.coerceAtLeast(0))
        historyJob?.cancel()
    }

    fun jumpToPage(position: Int): Boolean {
        if (closed || position < 1) return false
        var entry = position - 1
        for ((pageIndex, page) in pages.withIndex()) {
            if (entry < page.historySize) {
                val alreadySelected = pageIndex == index && entry == page.historyIndex
                if (!page.moveToHistoryIndex(entry)) return false
                if (!alreadySelected) {
                    cancelJson()
                    index = pageIndex
                }
                return true
            }
            entry -= page.historySize
        }
        return false
    }

    fun cancelJson() {
        pendingJson?.result?.cancel()
        pendingJson = null
        preparedPage?.close()
        preparedPage = null
    }

    fun close() {
        if (closed) return
        closed = true
        cancelJson()
        historyJob?.cancel()
        pages.forEach { it.close() }
        pages.clear()
    }
}
