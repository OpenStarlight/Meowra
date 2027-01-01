package cn.starlight.meowra.ui.screen

import android.os.Build
import android.os.SystemClock
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import cn.starlight.meowra.R
import cn.starlight.meowra.browser.BrowserHost
import cn.starlight.meowra.browser.BrowserLoadingIndicator
import cn.starlight.meowra.browser.BrowserPage
import cn.starlight.meowra.browser.BrowserSession
import cn.starlight.meowra.browser.BrowserSettings
import cn.starlight.meowra.browser.BrowserSource
import cn.starlight.meowra.browser.BrowserWarmup
import cn.starlight.meowra.browser.copyBrowserFrame
import cn.starlight.meowra.gallery.GalleryAlbum
import cn.starlight.meowra.gallery.GalleryStore
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.ImageConfiguration
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.widget.BrowserDownloadProgressDialog
import cn.starlight.meowra.ui.widget.ContentSystemBars
import cn.starlight.meowra.ui.widget.MeowraActionDialog
import cn.starlight.meowra.ui.widget.MeowraIconButton
import cn.starlight.meowra.ui.widget.MeowraTextField
import cn.starlight.meowra.ui.widget.Os4ControlShadow
import cn.starlight.meowra.ui.widget.contentSafeDrawing
import cn.starlight.meowra.ui.widget.postcardBorder
import cn.starlight.meowra.ui.widget.withPostcardTint
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbar
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbarDefaults
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.utils.SinkFeedback

private enum class BrowserHistoryMove(val step: Int) { Previous(-1), Next(1) }

@Composable
internal fun ConfigurationTestScreen(url: String, settings: BrowserSettings, onClose: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val background = LocalMeowraStyle.current.background.copy(alpha = 1f)
    var page by remember(url, context) { mutableStateOf<BrowserPage?>(null) }
    DisposableEffect(url, context) {
        val testPage = BrowserPage(context, background.toArgb(), settings, coverInitialLoad = false, testMode = true) {
            page = null
            Toast.makeText(context, R.string.browser_renderer_gone, Toast.LENGTH_SHORT).show()
        }
        page = testPage
        testPage.loadInitial(url)
        onDispose { testPage.close() }
    }
    Column(Modifier.fillMaxSize().background(background).windowInsetsPadding(WindowInsets.contentSafeDrawing)) {
        Box(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp)) {
            BrowserButton(R.string.browser_close, onClick = onClose)
        }
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
            AndroidView(
                factory = { BrowserHost(it, lifecycle) },
                modifier = Modifier.fillMaxSize(),
                update = { host ->
                    val current = page
                    current?.updateBackground(background.toArgb())
                    host.showPage(current, null, null)
                    host.setRouteActive(true)
                },
            )
            BrowserLoadingStatus(
                settings.loadingIndicator, page?.awaitingResponseSince,
                Modifier.align(AbsoluteAlignment.BottomLeft).absolutePadding(left = 12.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
internal fun BrowserScreen(
    source: BrowserSource,
    session: BrowserSession,
    settings: BrowserSettings,
    gallery: GalleryStore,
    lifecycle: Lifecycle,
    pickConfiguration: () -> ImageConfiguration?,
    warnedImageCounts: MutableSet<String>,
    highQualitySave: Boolean,
    showBackground: Boolean = false,
    isRouteActive: () -> Boolean,
    authorizeAlbum: (GalleryAlbum, () -> Unit) -> Unit,
    onCreateAlbum: ((GalleryAlbum) -> Unit) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val style = LocalMeowraStyle.current
    val webBackground = style.background.copy(alpha = 1f)
    val currentBackground by rememberUpdatedState(webBackground.toArgb())
    val active = isRouteActive()
    val pages = session.pages
    val entries = pages.toList()
    val page = entries.getOrNull(session.index)
    val foreground = active && lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val movingHistoryState = remember(session) { mutableStateOf(false) }
    val pendingHistory = remember(session) { ArrayDeque<BrowserHistoryMove>() }
    LaunchedEffect(session.restoreFailed, active) {
        if (session.restoreFailed && active) {
            Toast.makeText(context, R.string.browser_history_missing, Toast.LENGTH_SHORT).show()
            onClose()
        }
    }
    LaunchedEffect(session.rendererLost, active) {
        if (session.rendererLost && active) {
            Toast.makeText(context, R.string.browser_renderer_gone, Toast.LENGTH_SHORT).show()
            session.rendererLost = false
        }
    }
    val pendingLookup = session.pendingLookup
    val pendingConfiguration = (pendingLookup?.source as? BrowserSource.Configuration)?.item
    val prepareFirst = pendingLookup != null && (pendingConfiguration != null || pages.isEmpty())
    LaunchedEffect(pendingLookup, foreground) {
        if (foreground && prepareFirst && BrowserWarmup.awaitReady(context)) {
            withFrameNanos {}
            if (isRouteActive() && session.pendingLookup === pendingLookup) {
                session.prepareFirstPage(context, currentBackground)
            }
        }
    }
    val settlingPixivPage = pendingLookup?.source is BrowserSource.Pixiv && movingHistoryState.value
    LaunchedEffect(pendingLookup, foreground, settlingPixivPage) {
        if (!foreground || pendingLookup == null || settlingPixivPage) return@LaunchedEffect
        if (!isRouteActive() || session.pendingLookup !== pendingLookup) return@LaunchedEffect
        val first = if (prepareFirst) pendingLookup.firstLink.await() else null
        if (first != null && isRouteActive() && session.pendingLookup === pendingLookup) {
            BrowserWarmup.warmDns(first)
            session.prepareFirstPage(context, currentBackground, first)
            // 只利用列表尚未收完的时间，第二张不能拖住完整结果
            val second = pendingLookup.secondLink
            if (second != null && !pendingLookup.result.isCompleted) launch {
                val url = second.await() ?: return@launch
                if (session.pendingLookup !== pendingLookup || !isRouteActive() || pendingLookup.result.isCompleted) return@launch
                BrowserWarmup.warmDns(url)
                withFrameNanos {}
                if (session.pendingLookup === pendingLookup && isRouteActive() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    session.prepareNextPage(context, currentBackground, url)
                }
            }
        }
        val links = pendingLookup.result.await() ?: if (pendingConfiguration != null && first != null &&
            pages.isEmpty() && session.preparedPage?.hasVisibleContent == true
        ) listOf(first) else null
        if (!isRouteActive() || session.pendingLookup !== pendingLookup ||
            (pendingLookup.source is BrowserSource.Pixiv && movingHistoryState.value)
        ) return@LaunchedEffect
        session.finishLookup(pendingLookup, context, links, currentBackground)
        if (pendingConfiguration != null && links != null) {
            if (links.size < pendingConfiguration.imageCount && warnedImageCounts.add(pendingConfiguration.id)) {
                val warning = context.getString(
                    R.string.browser_json_count_warning, pendingConfiguration.name, pendingConfiguration.imageCount, links.size,
                )
                Toast.makeText(context, warning, Toast.LENGTH_LONG).show()
            }
        } else if (links.isNullOrEmpty()) {
            val error = when (pendingLookup.source) {
                is BrowserSource.Configuration -> R.string.browser_json_link_failed
                is BrowserSource.Pixiv -> if (links == null) R.string.pixiv_lookup_failed else R.string.pixiv_lookup_artwork_unavailable
            }
            Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
        }
    }
    val scope = rememberCoroutineScope()
    var galleryPage by remember(session) { mutableStateOf<BrowserPage?>(null) }
    var selectedGalleryAlbumId by remember(session) { mutableStateOf<String?>(null) }
    var capturingImage by remember(session) { mutableStateOf(false) }
    var downloadingImage by remember(session) { mutableStateOf(false) }
    var downloadProgress by remember(session) { mutableStateOf<Float?>(null) }
    if (foreground && page != null && entries.size > 1 && pendingLookup == null &&
        !movingHistoryState.value && !capturingImage && galleryPage == null
    ) {
        val current = session.index
        LaunchedEffect(session, entries, current) {
            // 当前页和翻页前已启动的请求也占用名额，任意一页结束就补下一页
            val loading = entries.filterTo(mutableListOf()) { (it === page || it.hasStarted) && !it.loadFinished }
            val positions = sequence {
                // 本地图片优先准备前后各三页，跳页后也能向回翻
                for (offset in intArrayOf(1, -1, 2, -2, 3, -3)) {
                    val position = current + offset
                    if (entries.getOrNull(position)?.savedImage != null) yield(position)
                }
                for (position in current + 1..entries.lastIndex) {
                    if (entries[position].savedImage == null) yield(position)
                }
            }
            for (position in positions) {
                val ahead = entries[position]
                if (ahead.hasStarted) continue
                if (ahead.savedImage == null) ahead.initialUrl?.let(BrowserWarmup::warmDns)
                // 每帧最多创建一页
                withFrameNanos {}
                if (loading.size >= 2) {
                    snapshotFlow { loading.count { !it.loadFinished } < 2 }.first { it }
                    loading.removeAll { it.loadFinished }
                }
                if (!isRouteActive() || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                    session.index != current || session.pendingLookup != null || pages.getOrNull(position) !== ahead ||
                    movingHistoryState.value || capturingImage || galleryPage != null
                ) break
                ahead.preload()
                loading.add(ahead)
            }
        }
    }
    var chromeVisible by rememberSaveable(source) { mutableStateOf(true) }
    var systemBarsVisible by remember(source) { mutableStateOf(chromeVisible) }
    val showChromeMillis = 180
    val hideChromeMillis = 150
    val blackout by animateFloatAsState(
        targetValue = if (chromeVisible) 0f else 1f,
        animationSpec = tween(if (chromeVisible) showChromeMillis else hideChromeMillis),
        label = "Browser chrome background",
    ) { systemBarsVisible = it == 0f }
    ContentSystemBars(systemBarsVisible, active)
    val duplicateCheck = rememberGalleryDuplicateCheck()
    val moveHistory: (BrowserHistoryMove) -> Boolean = moveHistory@{ move ->
        if (!isRouteActive() || capturingImage || galleryPage != null) return@moveHistory false
        val current = session.index
        val selected = pages.getOrNull(current) ?: return@moveHistory false
        val view = selected.view
        val host = view.parent as? BrowserHost ?: return@moveHistory false
        if (host.activePage !== view) return@moveHistory false
        if (!movingHistoryState.value) {
            val canMove = selected.canMoveInHistory(move.step) || current + move.step in pages.indices
            if (!canMove) return@moveHistory false
        }
        if (session.pendingLookup?.source is BrowserSource.Configuration) session.cancelLookup()
        pendingHistory.addLast(move)
        if (movingHistoryState.value) return@moveHistory true
        movingHistoryState.value = true
        session.historyJob = scope.launch {
            try {
                while (pendingHistory.isNotEmpty()) {
                    val request = pendingHistory.removeFirst()
                    val step = request.step
                    val current = session.index
                    val page = pages[current]
                    val next = if (!host.hasCommittedPreview(step) && page.canMoveInHistory(step)) current
                    else current + step
                    if (next !in pages.indices) continue
                    val withinPage = next == current
                    val destination = pages[next]
                    val incoming = destination.view
                    var cover: ImageView? = null
                    var completed = false
                    try {
                        val progress = host.takeSwipePreview(page.view, incoming, step)
                        val outgoing = if (withinPage) {
                            cover = host.copyBrowserFrame()?.let { frame ->
                                ImageView(context).apply {
                                    scaleType = ImageView.ScaleType.FIT_XY
                                    setImageBitmap(frame)
                                    host.addView(this, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                                }
                            }
                            if (!page.moveInHistory(step)) continue
                            cover ?: continue
                        } else {
                            if (!destination.moveToHistoryBoundary(atEnd = step < 0)) continue
                            page.view
                        }
                        host.placePagePair(outgoing, incoming, step, progress)
                        Animatable(progress).animateTo(1f, tween((180 - 90 * progress).toInt(), easing = FastOutSlowInEasing)) {
                            host.placePagePair(outgoing, incoming, step, value)
                        }
                        completed = true
                    } finally {
                        cover?.let(host::removeView)
                        if (isActive && host.isAttachedToWindow) {
                            val selectedIndex = if (completed) next else current
                            host.showPage(pages[selectedIndex], pages.getOrNull(selectedIndex - 1), pages.getOrNull(selectedIndex + 1))
                            session.index = selectedIndex
                        }
                    }
                }
            } finally {
                pendingHistory.clear()
                movingHistoryState.value = false
            }
        }
        true
    }
    val refresh: () -> Unit = {
        if (isRouteActive() && !movingHistoryState.value && !capturingImage && galleryPage == null && session.pendingLookup == null) {
            when (source) {
                is BrowserSource.History -> page?.reloadSavedPage()
                is BrowserSource.Pixiv -> session.load(context, source, webBackground.toArgb(), settings)
                is BrowserSource.Configuration -> pickConfiguration()?.let {
                    session.load(context, BrowserSource.Configuration(it), webBackground.toArgb(), settings)
                }
            }
        }
    }
    BackHandler(enabled = active) {
        if (capturingImage) return@BackHandler
        if (galleryPage != null) galleryPage = null
        else if (!movingHistoryState.value && session.index == 0 && pages.firstOrNull()?.canMoveInHistory(-1) != true) onClose()
        else moveHistory(BrowserHistoryMove.Previous)
    }
    DisposableEffect(session) {
        onDispose { session.historyJob?.cancel() }
    }
    galleryPage?.takeIf { active }?.let { source ->
        GalleryDestinationDialog(
            store = gallery,
            authorizeAlbum = authorizeAlbum,
            selectedId = selectedGalleryAlbumId,
            onSelectionChange = { selectedGalleryAlbumId = it },
            onCreateAlbum = {
                onCreateAlbum { album -> selectedGalleryAlbumId = album.id }
            },
            onDismiss = {
                if (galleryPage === source) galleryPage = null
            },
            onSelect = { album ->
                if (isRouteActive() && galleryPage === source) {
                    galleryPage = null
                    capturingImage = true
                    scope.launch {
                        try {
                            val image = source.captureImage(
                                highQualitySave,
                                onDownloadProgress = { progress ->
                                    downloadProgress = progress
                                    downloadingImage = true
                                },
                                onDownloadFinished = { downloadingImage = false },
                            ) {
                                isRouteActive() && !movingHistoryState.value && pages.getOrNull(session.index) === source
                            }
                            if (image == null) {
                                Toast.makeText(context, R.string.browser_image_save_failed, Toast.LENGTH_SHORT).show()
                            } else try {
                                val saved = gallery.addImage(album, image.file, image.name, image.mime, duplicateCheck)
                                val message = if (saved) R.string.browser_image_saved_to_gallery else R.string.browser_image_save_failed
                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                            } finally {
                                image.file.delete()
                            }
                        } finally {
                            capturingImage = false
                            downloadProgress = null
                        }
                    }
                }
            },
        )
    }
    if (active && downloadingImage) BrowserDownloadProgressDialog(downloadProgress)

    val precedingPageCount by remember(session) {
        derivedStateOf { pages.toList().subList(0, session.index.coerceAtMost(pages.size)).sumOf { it.historySize } }
    }
    val pagePosition = page?.let { precedingPageCount + it.historyIndex + 1 } ?: 0
    val pageCount = remember(session) { derivedStateOf { pages.sumOf { it.historySize } } }.value
    // 同一次 JSON 查询只预估一次，翻页和跳转仍使用实际页数
    val pendingPageNumbers = remember(pendingLookup) {
        pendingConfiguration?.let {
            (precedingPageCount + (page?.historySize ?: 0) + 1) to (pageCount.toLong() + it.imageCount)
        }
    }
    val refreshingPixiv = pendingLookup?.source is BrowserSource.Pixiv
    val glass = style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var editingPage by remember(session) { mutableStateOf(false) }
    val jumpLabel = stringResource(R.string.browser_jump_to_page)
    if (editingPage && active) {
        val initial = pagePosition.toString()
        val field = rememberTextFieldState(initialText = initial, initialSelection = TextRange(0, initial.length))
        val target = field.text.toString().trim().toIntOrNull()
        val validTarget = target != null && target in 1..pageCount
        val fieldLabel = stringResource(R.string.browser_page_number)
        val rangeHint = stringResource(R.string.setting_value_dialog_range, 1, pageCount)
        val keyboard = KeyboardOptions(keyboardType = KeyboardType.Number)
        MeowraActionDialog(
            title = jumpLabel, onDismiss = { editingPage = false }, confirmLabel = stringResource(R.string.browser_jump),
            canConfirm = validTarget && !movingHistoryState.value,
            bottomAligned = true,
            onConfirm = {
                if (target != null && !movingHistoryState.value && isRouteActive() && session.jumpToPage(target)) editingPage = false
            },
        ) {
            MeowraTextField(field, fieldLabel, keyboardOptions = keyboard, isError = !validTarget, supportingText = rangeHint)
        }
    }
    val chromeSemantics = if (chromeVisible) Modifier else Modifier.semantics { hideFromAccessibility() }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize()
                .then(if (showBackground) Modifier else Modifier.background(webBackground))
                .drawBehind { drawRect(Color.Black, alpha = blackout) }
                .windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)),
        ) {
            Box(Modifier.fillMaxWidth().height(64.dp).clipToBounds()) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = chromeVisible,
                    modifier = chromeSemantics,
                    enter = fadeIn(tween(showChromeMillis)),
                    exit = fadeOut(tween(hideChromeMillis)),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BrowserButton(
                            if (settings.swapButtons) R.string.browser_refresh else R.string.browser_close,
                            enabled = !settings.swapButtons || pendingLookup == null,
                            onClick = if (settings.swapButtons) refresh else onClose,
                        )
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            val pageControls: @Composable () -> Unit = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BrowserButton(R.string.browser_previous_page, enabled = pagePosition > 1, grouped = true) { moveHistory(BrowserHistoryMove.Previous) }
                                    val position = stringResource(
                                        R.string.browser_page_count,
                                        pendingPageNumbers?.first ?: pagePosition,
                                        pendingPageNumbers?.second ?: pageCount.toLong(),
                                    )
                                    val positionModifier = Modifier.height(48.dp).clip(CircleShape).clickable(
                                        interactionSource = null, indication = null,
                                        enabled = active && chromeVisible && pageCount > 0 && !movingHistoryState.value && !capturingImage && galleryPage == null,
                                        onClickLabel = jumpLabel, role = Role.Button,
                                        onClick = { editingPage = true },
                                    ).padding(horizontal = 4.dp)
                                    Box(positionModifier, contentAlignment = Alignment.Center) {
                                        if (style.appearance == Appearance.Material) {
                                            Text(
                                                position, color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            )
                                        } else {
                                            MiuixText(position, color = style.text, style = style.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    BrowserButton(R.string.browser_next_page, enabled = pagePosition < pageCount, grouped = true) { moveHistory(BrowserHistoryMove.Next) }
                                }
                            }
                            if (style.appearance == Appearance.Material) {
                                HorizontalFloatingToolbar(
                                    expanded = true, modifier = Modifier.height(48.dp).postcardBorder(),
                                    colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                                        toolbarContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        toolbarContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                    contentPadding = PaddingValues(0.dp), shape = CircleShape,
                                ) { pageControls() }
                            } else if (glass) {
                                GlassFloatingToolbar(
                                    modifier = Modifier.postcardBorder(), outSidePadding = PaddingValues(0.dp),
                                    material = GlassFloatingToolbarDefaults.material().withPostcardTint(style.postcard?.photoCard),
                                    shadow = Os4ControlShadow, content = pageControls,
                                )
                            } else {
                                Box(Modifier.postcardBorder().clip(CircleShape).background(style.surface)) { pageControls() }
                            }
                        }
                        BrowserButton(
                            if (settings.swapButtons) R.string.browser_close else R.string.browser_refresh,
                            enabled = settings.swapButtons || pendingLookup == null,
                            onClick = if (settings.swapButtons) onClose else refresh,
                        )
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().background(webBackground)) {
                AndroidView(
                    factory = { BrowserHost(it, lifecycle) },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { it.showPage(null, null, null) },
                    update = { host ->
                        host.setRouteActive(active)
                        val canSwipe = { isRouteActive() && !movingHistoryState.value && !editingPage && !capturingImage && galleryPage == null }
                        val refreshOnLeftSwipe = {
                            settings.operationGestures && source is BrowserSource.Configuration && session.index == pages.lastIndex &&
                                pages.getOrNull(session.index)?.canMoveInHistory(1) == false
                        }
                        host.onSwipe = { direction ->
                            if (!canSwipe()) false
                            else if (direction > 0 && refreshOnLeftSwipe()) {
                                if (session.pendingLookup != null) false
                                else {
                                    refresh()
                                    true
                                }
                            } else moveHistory(if (direction < 0) BrowserHistoryMove.Previous else BrowserHistoryMove.Next)
                        }
                        host.onSwipePreview = { direction, travel ->
                            if (!canSwipe()) false
                            else {
                                val current = session.index
                                val destination = pages.getOrNull(current + direction)
                                val outgoing = pages.getOrNull(current)
                                destination != null && outgoing != null && host.activePage === outgoing.view &&
                                    (host.isPreviewing(destination.view) ||
                                        (!outgoing.canMoveInHistory(direction) &&
                                            destination.canPreviewHistoryBoundary(atEnd = direction < 0))) &&
                                    host.previewSwipe(destination.view, direction, travel)
                            }
                        }
                        fun showSessionPage() {
                            val current = session.index
                            val background = webBackground.toArgb()
                            val previous = pages.getOrNull(current - 1)?.also { it.updateBackground(background) }
                            val next = pages.getOrNull(current + 1)?.also { it.updateBackground(background) }
                            val selected = (pages.getOrNull(current) ?: session.preparedPage)?.also { it.updateBackground(background) }
                            host.showPage(selected, previous, next)
                        }
                        host.onSwipeUp = if (settings.operationGestures && canSwipe() && session.canDiscardCurrentPage) {
                            {
                                if (canSwipe() && session.discardCurrentPage()) showSessionPage()
                            }
                        } else null
                        host.onContentTap = {
                            if (canSwipe()) {
                                chromeVisible = !chromeVisible
                                true
                            } else false
                        }
                        if (!movingHistoryState.value) showSessionPage()
                    },
                )
            }
            Box(Modifier.fillMaxWidth().height(64.dp).clipToBounds()) {
                BrowserLoadingStatus(
                    settings.loadingIndicator,
                    if (active) session.restoringSince ?: pendingLookup?.startedAt ?: page?.awaitingResponseSince else null,
                    Modifier.align(AbsoluteAlignment.CenterLeft).absolutePadding(left = 20.dp),
                )
                androidx.compose.animation.AnimatedVisibility(
                    visible = chromeVisible,
                    modifier = chromeSemantics,
                    enter = fadeIn(tween(showChromeMillis)),
                    exit = fadeOut(tween(hideChromeMillis)),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Absolute.Right,
                    ) {
                        BrowserButton(R.string.browser_save_image, enabled = page != null && !refreshingPixiv) {
                            if (isRouteActive() && chromeVisible && !movingHistoryState.value && !capturingImage && galleryPage == null &&
                                session.pendingLookup?.source !is BrowserSource.Pixiv
                            ) {
                                selectedGalleryAlbumId = null
                                galleryPage = pages.getOrNull(session.index)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BrowserLoadingStatus(mode: BrowserLoadingIndicator, awaitingSince: Long?, modifier: Modifier) {
    val visible = when {
        awaitingSince == null || mode == BrowserLoadingIndicator.Off -> false
        mode == BrowserLoadingIndicator.Always -> true
        else -> {
            val showAt = awaitingSince + 2_000L
            var timedOut by remember(showAt) { mutableStateOf(SystemClock.elapsedRealtime() >= showAt) }
            if (!timedOut) {
                LaunchedEffect(showAt) {
                    delay((showAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                    timedOut = true
                }
            }
            timedOut
        }
    }
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = visible
    AnimatedVisibility(visibility, modifier, enter = fadeIn(tween(160)), exit = fadeOut(tween(150))) {
        val style = LocalMeowraStyle.current
        if (style.appearance == Appearance.Material) {
            LoadingIndicator(Modifier.size(34.dp))
        } else {
            InfiniteProgressIndicator(Modifier.progressSemantics(), color = style.primary, size = 22.dp)
        }
    }
}

@Composable
private fun BrowserButton(label: Int, enabled: Boolean = true, grouped: Boolean = false, onClick: () -> Unit) {
    val style = LocalMeowraStyle.current
    val description = stringResource(label)
    val save = label == R.string.browser_save_image
    val icon: @Composable () -> Unit = {
        if (style.appearance == Appearance.Material) {
            Icon(painterResource(when (label) {
                R.string.browser_close -> R.drawable.ic_material_close
                R.string.browser_refresh -> R.drawable.ic_browser_refresh
                R.string.browser_previous_page, R.string.browser_next_page -> R.drawable.ic_browser_previous
                else -> R.drawable.ic_browser_download
            }), description, Modifier.rotate(if (label == R.string.browser_next_page) 180f else 0f))
        } else {
            Symbol(when (label) {
                R.string.browser_close -> MiuixIcons.Symbol.Close
                R.string.browser_refresh -> MiuixIcons.Symbol.Refresh
                R.string.browser_previous_page -> MiuixIcons.Symbol.ChevronBackward
                R.string.browser_next_page -> MiuixIcons.Symbol.ChevronForward
                else -> MiuixIcons.Symbol.Download
            }, description, Modifier.size(24.dp), tint = when {
                !enabled -> style.text.copy(alpha = 0.38f)
                save -> style.postcard?.onAction ?: style.text
                else -> style.text
            })
        }
    }
    if (!grouped) {
        MeowraIconButton(onClick, Modifier.size(48.dp), enabled, highlighted = save, floatingSize = 48.dp,
            backgroundColor = style.surface, content = icon)
    } else if (style.appearance == Appearance.Material) {
        FilledTonalIconButton(
            onClick, IconButtonDefaults.shapes(shape = CircleShape, pressedShape = CircleShape),
            Modifier.size(48.dp), enabled = enabled,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                disabledContainerColor = Color.Transparent,
            ),
            content = icon,
        )
    } else {
        val interactionSource = remember { MutableInteractionSource() }
        val press = if (style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Modifier.glassPress(interactionSource)
        } else {
            Modifier.indication(interactionSource, SinkFeedback())
        }
        Box(
            Modifier.size(48.dp).clickable(
                interactionSource = interactionSource, indication = null, enabled = enabled,
                role = Role.Button, onClick = onClick,
            ).then(press).clip(CircleShape).indication(interactionSource, LocalIndication.current),
            contentAlignment = Alignment.Center,
        ) { icon() }
    }
}
