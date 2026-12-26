package cn.starlight.meowra.browser

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import cn.starlight.meowra.ui.ConfigurationReturnType
import cn.starlight.meowra.ui.ImageConfiguration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

internal sealed interface BrowserSource {
    sealed interface Live : BrowserSource
    data class Configuration(val item: ImageConfiguration) : Live
    data class Pixiv(val pid: String) : Live
    data class History(val id: String) : BrowserSource
}

// 配置变更只保留页面数据，WebView 和 Activity 随旧界面释放
internal class BrowserHistoryState : ViewModel() {
    class Page(
        val url: String, val recording: BrowserHistoryRecording.Page, val image: BrowserHistoryImage?, val disableCache: Boolean,
    )

    var recording: BrowserHistoryRecording? = null
    val pages = mutableListOf<Page>()
    var index = 0

    override fun onCleared() {
        recording?.save(complete = true)
    }
}

internal class BrowserSession(
    private val scope: CoroutineScope, private val history: BrowserHistory, private val retained: BrowserHistoryState? = null,
) {
    class LinkRequest(
        val source: BrowserSource.Live, val settings: BrowserSettings, val startedAt: Long,
        val firstLink: Deferred<String?>, val secondLink: Deferred<String?>?, val result: Deferred<List<String>?>,
    )

    val pages = mutableStateListOf<BrowserPage>()
    var index by mutableIntStateOf(0)
    var pendingLookup by mutableStateOf<LinkRequest?>(null)
        private set
    var preparedPage by mutableStateOf<BrowserPage?>(null)
        private set
    private var preparedNext: BrowserPage? = null
    var rendererLost by mutableStateOf(false)
    var historyJob: Job? = null
    private var started = false
    private var closed = false
    private val discardedPixivOriginals = mutableSetOf<String>()

    private var recording: BrowserHistoryRecording? = null
    private var restoreJob: Job? = null
    var restoringSince by mutableStateOf<Long?>(null)
        private set
    var restoreFailed by mutableStateOf(false)
        private set

    fun start(
        context: Context, source: BrowserSource, backgroundColor: Int, settings: BrowserSettings,
        enabled: List<ImageConfiguration>,
    ) {
        if (started || closed) return
        started = true
        if (source is BrowserSource.History) {
            restoringSince = SystemClock.elapsedRealtime()
            restoreJob = scope.launch {
                val saved = history.restore(source.id)
                if (closed) return@launch
                restoringSince = null
                if (saved == null) {
                    restoreFailed = true
                    return@launch
                }
                val (session, entries) = saved
                pages.addAll(entries.map { entry ->
                    BrowserPage(
                        context, backgroundColor, settings, pixiv = session.pixiv && entry.image == null,
                        initialUrl = entry.url, savedImage = entry.image, onRendererGone = ::onRendererGone,
                    )
                })
            }
        } else if (source is BrowserSource.Live) {
            val title = when (source) {
                is BrowserSource.Pixiv -> "Pixiv · ${source.pid}"
                is BrowserSource.Configuration -> enabled.ifEmpty { listOf(source.item) }
                    .joinToString(" · ", limit = 3, truncated = "…") { it.name }
            }
            recording = retained?.recording ?: history.record(settings, title, source is BrowserSource.Pixiv)
            if (retained != null && retained.recording != null) {
                retained.recording = null
                for (page in retained.pages) {
                    pages.add(BrowserPage(
                        context, backgroundColor, settings.copy(disableCache = page.disableCache),
                        pixiv = source is BrowserSource.Pixiv, initialUrl = page.url, recording = page.recording,
                        savedImage = page.image, onRendererGone = ::onRendererGone,
                    ))
                }
                index = retained.index.coerceAtMost(pages.lastIndex.coerceAtLeast(0))
                retained.pages.clear()
            }
            if (pages.isEmpty()) load(context, source, backgroundColor, settings)
        }
    }

    fun load(context: Context, source: BrowserSource.Live, backgroundColor: Int, settings: BrowserSettings) {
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
        val secondLink = if (pages.isEmpty() && configuration?.imageCount != 1) CompletableDeferred<String?>() else null
        val onPreviewLink: (String) -> Unit = { url ->
            if (!firstLink.complete(url)) secondLink?.complete(url)
        }
        val result = scope.async(start = CoroutineStart.UNDISPATCHED) {
            try {
                when (source) {
                    is BrowserSource.Configuration -> resolveBrowserJsonLinks(
                        source.item.url, source.item.imageLinkKey, source.item.imageCount,
                        pageSettings.userAgent.header ?: BrowserWarmup.defaultUserAgent(context), pageSettings.disableCache,
                        onPreviewLink,
                    )
                    is BrowserSource.Pixiv -> resolvePixivOriginalLinks(
                        source.pid, pageSettings.userAgent.header ?: "Mozilla/5.0", onPreviewLink,
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                null
            } finally {
                firstLink.complete(null)
                secondLink?.complete(null)
            }
        }
        pendingLookup = LinkRequest(source, pageSettings, startedAt, firstLink, secondLink, result)
    }

    fun prepareFirstPage(context: Context, backgroundColor: Int, url: String? = null) {
        val lookup = pendingLookup ?: return
        if (closed || lookup.result.isCompleted) return
        val pixiv = lookup.source is BrowserSource.Pixiv
        if (pixiv && (pages.isNotEmpty() || discardedPixivOriginals.isNotEmpty())) return
        if (preparedPage == null) preparedPage = BrowserPage(
            context, backgroundColor, lookup.settings, coverInitialLoad = pages.isEmpty(),
            pixiv = pixiv, recording = recording?.Page(fromJson = !pixiv), onRendererGone = ::onRendererGone,
        )
        if (url != null) preparedPage?.loadInitial(url, lookup.startedAt)
    }

    fun prepareNextPage(context: Context, backgroundColor: Int, url: String) {
        val lookup = pendingLookup ?: return
        if (closed || lookup.result.isCompleted || pages.isNotEmpty() || preparedPage?.initialUrl == null || preparedNext != null) return
        val pixiv = lookup.source is BrowserSource.Pixiv
        preparedNext = BrowserPage(
            context, backgroundColor, lookup.settings, coverInitialLoad = pixiv, pixiv = pixiv,
            initialUrl = url, recording = recording?.Page(fromJson = !pixiv), onRendererGone = ::onRendererGone,
        )
        preparedNext?.preload()
    }

    fun finishLookup(request: LinkRequest, context: Context, links: List<String>?, backgroundColor: Int) {
        if (closed || pendingLookup !== request) return
        if (links.isNullOrEmpty()) {
            cancelLookup()
            return
        }
        pendingLookup = null
        if (request.source is BrowserSource.Configuration || (pages.isEmpty() && discardedPixivOriginals.isEmpty())) {
            links.getOrNull(1)?.let(BrowserWarmup::warmDns)
            openPages(context, links, backgroundColor, request.settings, request.startedAt, request.source)
            return
        }

        val visibleLinks = if (discardedPixivOriginals.isEmpty()) links else links.filterNot { it in discardedPixivOriginals }
        val previous = pages.toList()
        val selected = previous.getOrNull(index)
        fun originalPage(address: String) = BrowserPage(
            context, backgroundColor, request.settings, pixiv = true, initialUrl = address,
            recording = recording?.Page(), onRendererGone = ::onRendererGone,
        )
        if (visibleLinks.size != previous.size || visibleLinks.indices.any { visibleLinks[it] != previous[it].pixivOriginal }) {
            val retained = HashMap<String?, ArrayDeque<BrowserPage>>(previous.size)
            for (page in previous) retained.getOrPut(page.pixivOriginal) { ArrayDeque(1) }.addLast(page)
            var selectedIndex = -1
            val updated = visibleLinks.mapIndexed { position, address ->
                val page = retained[address]?.removeFirstOrNull() ?: originalPage(address)
                if (page === selected) selectedIndex = position
                page
            }
            pages.clear()
            pages.addAll(updated)
            index = if (selectedIndex >= 0) selectedIndex else index.coerceAtMost(pages.lastIndex.coerceAtLeast(0))
            retained.values.forEach { unused -> unused.forEach { it.close() } }
        }
        if (selected != null && pages.getOrNull(index) === selected && selected.needsPixivRetry) {
            pages[index] = originalPage(visibleLinks[index])
            selected.close()
        }
        recording?.arrange(pages.mapNotNull { it.recording })
    }

    private fun openPages(
        context: Context, links: List<String>, backgroundColor: Int, settings: BrowserSettings, startedAt: Long,
        lookup: BrowserSource.Live? = null,
    ) {
        val pixiv = lookup is BrowserSource.Pixiv
        val fromJson = lookup is BrowserSource.Configuration
        val first = pages.isEmpty()
        val next = if (first) 0 else index + 1
        val page = preparedPage ?: BrowserPage(
            context, backgroundColor, settings, first, pixiv = pixiv, recording = recording?.Page(fromJson), onRendererGone = ::onRendererGone,
        )
        val second = preparedNext?.takeIf { it.initialUrl == links.getOrNull(1) }
        if (second == null) preparedNext?.close()
        preparedPage = null
        preparedNext = null
        page.loadInitial(links.first(), startedAt)
        if (links.size == 1) pages.add(next, page) else {
            pages.addAll(next, links.mapIndexedNotNull { position, url ->
                when {
                    position == 0 -> page
                    // 预加载期间渲染进程退出的页面直接跳过，不重新抽图
                    position == 1 && second != null -> second.takeUnless { it.isClosed }
                    else -> BrowserPage(
                        context, backgroundColor, settings, coverInitialLoad = pixiv, pixiv = pixiv,
                        initialUrl = url, recording = recording?.Page(fromJson), onRendererGone = ::onRendererGone,
                    )
                }
            })
        }
        index = next
        recording?.arrange(pages.mapNotNull { it.recording })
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
        recording?.arrange(pages.mapNotNull { it.recording })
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
        recording?.arrange(pages.mapNotNull { it.recording })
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
        preparedNext?.close()
        preparedNext = null
        recording?.arrange(pages.mapNotNull { it.recording })
    }

    fun saveHistory() {
        recording?.save()
    }

    fun finishHistory() {
        recording?.save(complete = true)
        recording = null
        restoreJob?.cancel()
    }

    fun close(keep: BrowserHistoryState? = null) {
        if (closed) return
        closed = true
        val current = recording
        if (keep != null && current != null) {
            synchronized(current) {
                keep.recording = current
                keep.pages.clear()
                pages.forEachIndexed { position, page ->
                    val record = page.recording ?: return@forEachIndexed
                    if (position == index) keep.index = keep.pages.size + page.historyIndex
                    if (record.entries.isEmpty()) {
                        page.initialUrl?.let { keep.pages.add(BrowserHistoryState.Page(it, record, null, page.bypassCache)) }
                    } else for (entry in record.entries.values) {
                        val item = if (record.entries.size == 1 && 0 in record.entries) record else {
                            current.Page().also { it.entries[0] = entry }
                        }
                        val image = entry.image.takeUnless { entry.link || entry.overflow }
                        keep.pages.add(BrowserHistoryState.Page(entry.url, item, image, page.bypassCache))
                    }
                }
                current.arrange(keep.pages.map { it.recording })
            }
            recording = null
        }
        finishHistory()
        cancelLookup()
        historyJob?.cancel()
        pages.forEach { it.close() }
        pages.clear()
    }
}
