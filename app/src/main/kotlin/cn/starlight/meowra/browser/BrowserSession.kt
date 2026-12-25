package cn.starlight.meowra.browser

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cn.starlight.meowra.ui.ConfigurationReturnType
import cn.starlight.meowra.ui.ImageConfiguration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async

internal sealed interface BrowserSource {
    data class Configuration(val item: ImageConfiguration) : BrowserSource
    data class Pixiv(val pid: String) : BrowserSource
}

internal class BrowserSession(private val scope: CoroutineScope) {
    class LinkRequest(
        val source: BrowserSource, val settings: BrowserSettings, val startedAt: Long,
        val firstLink: Deferred<String?>, val result: Deferred<List<String>?>,
    )

    val pages = mutableStateListOf<BrowserPage>()
    var index by mutableIntStateOf(0)
    var pendingLookup by mutableStateOf<LinkRequest?>(null)
        private set
    var preparedPage by mutableStateOf<BrowserPage?>(null)
        private set
    var rendererLost by mutableStateOf(false)
    var historyJob: Job? = null
    private var started = false
    private var closed = false
    private val discardedPixivOriginals = mutableSetOf<String>()

    fun start(context: Context, source: BrowserSource, backgroundColor: Int, settings: BrowserSettings) {
        if (started || closed) return
        started = true
        load(context, source, backgroundColor, settings)
    }

    fun load(context: Context, source: BrowserSource, backgroundColor: Int, settings: BrowserSettings) {
        if (closed || pendingLookup != null) return
        val startedAt = SystemClock.elapsedRealtime()
        val configuration = (source as? BrowserSource.Configuration)?.item
        val pageSettings = if (configuration?.disableCache == true) settings.copy(disableCache = true) else settings
        if (configuration?.returnType == ConfigurationReturnType.Image) {
            BrowserWarmup.warmDns(configuration.url)
            openPages(context, listOf(configuration.url), backgroundColor, pageSettings, startedAt)
            return
        }
        BrowserWarmup.start(context)
        if (configuration == null) BrowserWarmup.warmDns("https://i.pximg.net")
        else if (pageSettings.userAgent.header == null) BrowserWarmup.warmDns(configuration.url)
        val firstLink = CompletableDeferred<String?>()
        val result = scope.async(start = CoroutineStart.UNDISPATCHED) {
            try {
                when (source) {
                    is BrowserSource.Configuration -> resolveBrowserJsonLinks(
                        source.item.url, source.item.imageLinkKey, source.item.imageCount,
                        pageSettings.userAgent.header ?: BrowserWarmup.defaultUserAgent(context), pageSettings.disableCache,
                    ) { firstLink.complete(it) }
                    is BrowserSource.Pixiv -> resolvePixivOriginalLinks(
                        source.pid, pageSettings.userAgent.header ?: "Mozilla/5.0",
                    ) { firstLink.complete(it) }
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                null
            } finally {
                firstLink.complete(null)
            }
        }
        pendingLookup = LinkRequest(source, pageSettings, startedAt, firstLink, result)
    }

    fun prepareFirstPage(context: Context, backgroundColor: Int, url: String? = null) {
        val lookup = pendingLookup ?: return
        if (closed || lookup.result.isCompleted) return
        val pixiv = lookup.source is BrowserSource.Pixiv
        if (pixiv && (pages.isNotEmpty() || url != null && url in discardedPixivOriginals)) return
        if (preparedPage == null) preparedPage = BrowserPage(
            context, backgroundColor, lookup.settings, coverInitialLoad = pages.isEmpty(),
            pixiv = pixiv, onRendererGone = ::onRendererGone,
        )
        if (url != null) preparedPage?.loadInitial(url, lookup.startedAt)
    }

    fun finishLookup(request: LinkRequest, context: Context, links: List<String>?, backgroundColor: Int) {
        if (closed || pendingLookup !== request) return
        pendingLookup = null
        if (links.isNullOrEmpty()) {
            preparedPage?.close()
            preparedPage = null
        } else if (request.source is BrowserSource.Configuration) {
            links.getOrNull(1)?.let(BrowserWarmup::warmDns)
            openPages(context, links, backgroundColor, request.settings, request.startedAt)
        } else {
            val visibleLinks = links.filterNot { it in discardedPixivOriginals }
            val selected = pages.getOrNull(index)
            val retry = selected?.takeIf { it.needsPixivRetry }
            if (preparedPage != null || retry != null || visibleLinks != pages.map { it.pixivOriginal }) {
                val retained = pages.filterNot { it === retry }.associateBy { it.pixivOriginal }.toMutableMap()
                preparedPage?.let { page ->
                    visibleLinks.firstOrNull()?.let { page.loadInitial(it, request.startedAt) }
                    retained[page.pixivOriginal] = page
                }
                preparedPage = null
                val updated = visibleLinks.map { address ->
                    retained.remove(address) ?: BrowserPage(
                        context, backgroundColor, request.settings, pixiv = true, initialUrl = address, onRendererGone = ::onRendererGone,
                    )
                }
                pages.clear()
                pages.addAll(updated)
                index = selected?.pixivOriginal?.let(visibleLinks::indexOf)?.takeIf { it >= 0 }
                    ?: index.coerceAtMost(pages.lastIndex.coerceAtLeast(0))
                retained.values.forEach { it.close() }
                retry?.close()
            }
        }
    }

    private fun openPages(context: Context, links: List<String>, backgroundColor: Int, settings: BrowserSettings, startedAt: Long) {
        val first = pages.isEmpty()
        val next = if (first) 0 else index + 1
        val page = preparedPage ?: BrowserPage(context, backgroundColor, settings, first, onRendererGone = ::onRendererGone)
        preparedPage = null
        page.loadInitial(links.first(), startedAt)
        if (links.size == 1) pages.add(next, page) else {
            pages.addAll(next, links.mapIndexed { position, url ->
                if (position == 0) page else BrowserPage(
                    context, backgroundColor, settings, coverInitialLoad = false, initialUrl = url, onRendererGone = ::onRendererGone,
                )
            })
        }
        index = next
    }

    private fun onRendererGone(failed: BrowserPage) {
        if (preparedPage === failed) {
            cancelLookup()
            rendererLost = true
            return
        }
        val failedIndex = pages.indexOf(failed)
        if (failedIndex < 0) return
        if (failedIndex == index) rendererLost = true
        pages.removeAt(failedIndex)
        index = if (failedIndex < index) index - 1 else index.coerceAtMost(pages.lastIndex.coerceAtLeast(0))
        historyJob?.cancel()
    }

    val canDiscardCurrentPage: Boolean
        get() = pages.getOrNull(index)?.let { pages.size > 1 || it.historySize > 1 } == true

    fun discardCurrentPage(): Boolean {
        if (closed || historyJob?.isActive == true || !canDiscardCurrentPage) return false
        val page = pages.getOrNull(index) ?: return false
        cancelLookup()
        if (page.historySize > 1) return page.discardHistoryEntry()

        page.pixivOriginal?.let { discardedPixivOriginals.add(it) }
        pages.removeAt(index)
        val followingPageExists = index in pages.indices
        if (!followingPageExists) index = pages.lastIndex.coerceAtLeast(0)
        pages.getOrNull(index)?.moveToHistoryBoundary(atEnd = !followingPageExists)
        page.close()
        return true
    }

    fun jumpToPage(position: Int): Boolean {
        if (closed || position < 1) return false
        var entry = position - 1
        for ((pageIndex, page) in pages.withIndex()) {
            if (entry < page.historySize) {
                val alreadySelected = pageIndex == index && entry == page.historyIndex
                if (!page.moveToHistoryIndex(entry)) return false
                if (!alreadySelected) {
                    if (pendingLookup?.source is BrowserSource.Configuration) cancelLookup()
                    index = pageIndex
                }
                return true
            }
            entry -= page.historySize
        }
        return false
    }

    fun cancelLookup() {
        pendingLookup?.result?.cancel()
        pendingLookup = null
        preparedPage?.close()
        preparedPage = null
    }

    fun close() {
        if (closed) return
        closed = true
        cancelLookup()
        historyJob?.cancel()
        pages.forEach { it.close() }
        pages.clear()
    }
}
