package cn.starlight.meowra.ui.screen

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.progressSemantics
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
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
import cn.starlight.meowra.R
import cn.starlight.meowra.browser.BrowserDownloadScope
import cn.starlight.meowra.browser.BrowserHost
import cn.starlight.meowra.browser.BrowserImage
import cn.starlight.meowra.browser.BrowserLoadingIndicator
import cn.starlight.meowra.browser.BrowserPage
import cn.starlight.meowra.browser.BrowserSession
import cn.starlight.meowra.browser.BrowserSettings
import cn.starlight.meowra.browser.BrowserWarmup
import cn.starlight.meowra.browser.copyBrowserFrame
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.ConfigurationReturnType
import cn.starlight.meowra.ui.GalleryAlbum
import cn.starlight.meowra.ui.GalleryStore
import cn.starlight.meowra.ui.ImageConfiguration
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.widget.ContentSystemBars
import cn.starlight.meowra.ui.widget.LocalActionDialogBackdrop
import cn.starlight.meowra.ui.widget.MeowraActionDialog
import cn.starlight.meowra.ui.widget.Os4ControlShadow
import cn.starlight.meowra.ui.widget.contentSafeDrawing
import cn.starlight.meowra.ui.widget.os4TextFieldColors
import cn.starlight.meowra.util.saveImageToAlbum
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbar
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.window.WindowListPopup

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
        testPage.load(url)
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
    url: String,
    session: BrowserSession,
    settings: BrowserSettings,
    gallery: GalleryStore,
    lifecycle: Lifecycle,
    pickConfiguration: () -> ImageConfiguration?,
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
    val currentSettings by rememberUpdatedState(settings)
    val active = isRouteActive()
    val pages = session.pages
    val movingHistoryState = remember(session) { mutableStateOf(false) }
    val pendingHistory = remember(session) { ArrayDeque<BrowserHistoryMove>() }
    LaunchedEffect(session.rendererLost, active) {
        if (session.rendererLost && active) {
            Toast.makeText(context, R.string.browser_renderer_gone, Toast.LENGTH_SHORT).show()
            session.rendererLost = false
        }
    }
    val pendingJson = session.pendingJson
    val webViewReady = pendingJson != null && BrowserWarmup.isReady
    LaunchedEffect(pendingJson, active, webViewReady) {
        if (active && webViewReady) {
            withFrameNanos {}
            if (isRouteActive() && session.pendingJson === pendingJson) {
                session.prepareFirstPage(context, currentBackground, currentSettings)
            }
        }
    }
    LaunchedEffect(pendingJson, active) {
        if (!active || pendingJson == null) return@LaunchedEffect
        if (!isRouteActive() || session.pendingJson !== pendingJson) return@LaunchedEffect
        val address = pendingJson.result.await()
        if (!isRouteActive() || session.pendingJson !== pendingJson) return@LaunchedEffect
        session.finishJson(pendingJson, context, address, currentBackground, currentSettings)
        if (address == null) {
            Toast.makeText(context, R.string.browser_json_link_failed, Toast.LENGTH_SHORT).show()
        }
    }
    val scope = rememberCoroutineScope()
    var pendingSave by remember(pages) { mutableStateOf<BrowserImage?>(null) }
    var galleryImage by remember(pages) { mutableStateOf<BrowserImage?>(null) }
    var selectedGalleryAlbumId by remember(pages) { mutableStateOf<String?>(null) }
    var capturingImage by remember(pages) { mutableStateOf(false) }
    var saveMenuVisible by remember { mutableStateOf(false) }
    var chromeVisible by rememberSaveable(url) { mutableStateOf(true) }
    var systemBarsVisible by remember(url) { mutableStateOf(chromeVisible) }
    val showChromeMillis = 180
    val hideChromeMillis = 150
    val blackout by animateFloatAsState(
        targetValue = if (chromeVisible) 0f else 1f,
        animationSpec = tween(if (chromeVisible) showChromeMillis else hideChromeMillis),
        label = "Browser chrome background",
    ) { systemBarsVisible = it == 0f }
    ContentSystemBars(systemBarsVisible, active)
    val save: (BrowserImage, GalleryAlbum?) -> Unit = { image, album ->
        val application = context.applicationContext
        BrowserDownloadScope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    try {
                        if (album != null) gallery.addImage(album.id, image.file, image.name, image.mime)
                        else saveImageToAlbum(application, image.file, image.name, image.mime)
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        false
                    }
                }
                val message = when {
                    !saved -> R.string.browser_image_save_failed
                    album != null -> R.string.browser_image_saved_to_gallery
                    else -> R.string.browser_image_saved
                }
                Toast.makeText(application, message, Toast.LENGTH_SHORT).show()
            } finally {
                image.file.delete()
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pendingSave?.let { image ->
            pendingSave = null
            if (granted) save(image, null)
            else {
                image.file.delete()
                Toast.makeText(context, R.string.browser_image_save_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val moveHistory: (BrowserHistoryMove) -> Boolean = moveHistory@{ move ->
        if (!isRouteActive()) return@moveHistory false
        val current = session.index
        val view = pages.getOrNull(current)?.view ?: return@moveHistory false
        val host = view.parent as? BrowserHost ?: return@moveHistory false
        if (host.activePage !== view) return@moveHistory false
        if (!movingHistoryState.value) {
            val canMove = view.canGoBackOrForward(move.step) || current + move.step in pages.indices
            if (!canMove) return@moveHistory false
        }
        session.cancelJson()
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
                    val next = if (!host.hasCommittedPreview(step) && page.view.canGoBackOrForward(step)) current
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
        if (isRouteActive() && !movingHistoryState.value && session.pendingJson == null) {
            pickConfiguration()?.let { configuration ->
                session.load(
                    context, configuration.url, configuration.imageLinkKey.takeIf { configuration.returnType == ConfigurationReturnType.Json },
                    webBackground.toArgb(), settings,
                )
            }
        }
    }
    BackHandler(enabled = active) {
        if (!movingHistoryState.value && session.index == 0 && pages.firstOrNull()?.view?.canGoBack() != true) onClose()
        else moveHistory(BrowserHistoryMove.Previous)
    }
    DisposableEffect(session) {
        onDispose {
            session.historyJob?.cancel()
            pendingSave?.file?.delete()
            galleryImage?.file?.delete()
        }
    }
    galleryImage?.takeIf { active }?.let { image ->
        GalleryDestinationDialog(
            store = gallery,
            authorizeAlbum = authorizeAlbum,
            selectedId = selectedGalleryAlbumId,
            onSelectionChange = { selectedGalleryAlbumId = it },
            onCreateAlbum = {
                onCreateAlbum { album -> selectedGalleryAlbumId = album.id }
            },
            onDismiss = {
                if (galleryImage === image) {
                    galleryImage = null
                    image.file.delete()
                }
            },
            onSelect = { album ->
                if (isRouteActive() && galleryImage === image) {
                    galleryImage = null
                    save(image, album)
                }
            },
        )
    }

    val page = pages.getOrNull(session.index)
    val precedingPageCount = pages.take(session.index).sumOf { it.historySize }
    val pagePosition = page?.let { precedingPageCount + it.historyIndex + 1 } ?: 0
    val pageCount = pages.sumOf { it.historySize }
    val awaitingJson = pendingJson != null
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
        val fieldModifier = Modifier.fillMaxWidth()
        val keyboard = KeyboardOptions(keyboardType = KeyboardType.Number)
        MeowraActionDialog(
            title = jumpLabel, onDismiss = { editingPage = false }, confirmLabel = stringResource(R.string.browser_jump),
            canConfirm = validTarget && !movingHistoryState.value,
            centered = true,
            onConfirm = {
                if (target != null && !movingHistoryState.value && isRouteActive() && session.jumpToPage(target)) editingPage = false
            },
        ) {
            if (style.appearance == Appearance.Material) {
                OutlinedTextField(
                    state = field, modifier = fieldModifier, label = { Text(fieldLabel) },
                    keyboardOptions = keyboard, lineLimits = TextFieldLineLimits.SingleLine, isError = !validTarget,
                    supportingText = { Text(rangeHint) },
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (glass) {
                        GlassTextField(
                            field, fieldModifier, colors = os4TextFieldColors(), label = fieldLabel,
                            keyboardOptions = keyboard, lineLimits = TextFieldLineLimits.SingleLine,
                        )
                    } else {
                        MiuixTextField(field, fieldModifier, label = fieldLabel, keyboardOptions = keyboard, lineLimits = TextFieldLineLimits.SingleLine)
                    }
                    MiuixText(rangeHint, style = style.caption, color = style.secondaryText)
                }
            }
        }
    }
    val saveMenuBackdrop = if (glass && showBackground) LocalActionDialogBackdrop.current else null
    var saveAnchor by remember { mutableStateOf(Rect.Zero) }
    val labels = listOf(R.string.browser_save_to_gallery, R.string.browser_download_to_album)
    val chromeSemantics = if (chromeVisible) Modifier else Modifier.semantics { hideFromAccessibility() }
    val choose: (Int) -> Unit = choose@{ action ->
        saveMenuVisible = false
        if (movingHistoryState.value || capturingImage || pendingSave != null || galleryImage != null) return@choose
        val selected = pages.getOrNull(session.index) ?: return@choose
        capturingImage = true
        scope.launch {
            try {
                val image = selected.captureImage(highQualitySave) {
                    !movingHistoryState.value && pages.getOrNull(session.index) === selected
                }
                when {
                    image == null -> Toast.makeText(context, R.string.browser_image_save_failed, Toast.LENGTH_SHORT).show()
                    labels[action] == R.string.browser_save_to_gallery -> {
                        selectedGalleryAlbumId = null
                        galleryImage = image
                    }
                    Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                        context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED -> {
                        pendingSave = image
                        permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    }
                    else -> save(image, null)
                }
            } finally {
                capturingImage = false
            }
        }
    }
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
                            onClick = if (settings.swapButtons) refresh else onClose,
                        )
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            val pageControls: @Composable () -> Unit = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BrowserButton(R.string.browser_previous_page, enabled = pagePosition > 1, grouped = true) { moveHistory(BrowserHistoryMove.Previous) }
                                    val position = stringResource(
                                        R.string.browser_page_count,
                                        if (awaitingJson) precedingPageCount + (page?.historySize ?: 0) + 1 else pagePosition,
                                        if (awaitingJson) pageCount + 1 else pageCount,
                                    )
                                    val positionModifier = Modifier.height(48.dp).clip(CircleShape).clickable(
                                        interactionSource = null, indication = null,
                                        enabled = active && chromeVisible && pageCount > 0 && !movingHistoryState.value,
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
                                    expanded = true, modifier = Modifier.height(48.dp),
                                    colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
                                        toolbarContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        toolbarContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                    contentPadding = PaddingValues(0.dp), shape = CircleShape,
                                ) { pageControls() }
                            } else if (glass) {
                                GlassFloatingToolbar(
                                    outSidePadding = PaddingValues(0.dp), shadow = Os4ControlShadow, content = pageControls,
                                )
                            } else {
                                Box(Modifier.clip(CircleShape).background(style.surface)) { pageControls() }
                            }
                        }
                        BrowserButton(
                            if (settings.swapButtons) R.string.browser_close else R.string.browser_refresh,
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
                        val canSwipe = { isRouteActive() && !movingHistoryState.value && !editingPage && !saveMenuVisible && galleryImage == null }
                        host.onSwipe = { direction ->
                            canSwipe() && moveHistory(if (direction < 0) BrowserHistoryMove.Previous else BrowserHistoryMove.Next)
                        }
                        host.onSwipePreview = { direction, travel ->
                            if (!canSwipe()) false
                            else {
                                val current = session.index
                                val destination = pages.getOrNull(current + direction)
                                val outgoing = pages.getOrNull(current)
                                destination != null && outgoing != null && host.activePage === outgoing.view &&
                                    (host.isPreviewing(destination.view) ||
                                        (!outgoing.view.canGoBackOrForward(direction) &&
                                            destination.canPreviewHistoryBoundary(atEnd = direction < 0))) &&
                                    host.previewSwipe(destination.view, direction, travel)
                            }
                        }
                        host.onContentTap = {
                            if (canSwipe()) {
                                chromeVisible = !chromeVisible
                                true
                            } else false
                        }
                        if (!movingHistoryState.value) {
                            val current = session.index
                            val background = webBackground.toArgb()
                            val previous = pages.getOrNull(current - 1)?.also { it.updateBackground(background) }
                            val next = pages.getOrNull(current + 1)?.also { it.updateBackground(background) }
                            val selected = pages.getOrNull(current)?.also { it.updateBackground(background) }
                            host.showPage(selected, previous, next)
                        }
                    },
                )
            }
            Box(Modifier.fillMaxWidth().height(64.dp).clipToBounds()) {
                BrowserLoadingStatus(
                    settings.loadingIndicator,
                    if (active) pendingJson?.startedAt ?: page?.awaitingResponseSince else null,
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
                        Box(
                            if (glass) Modifier.onGloballyPositioned { saveAnchor = it.boundsInWindow() }
                            else Modifier,
                        ) {
                            BrowserButton(R.string.browser_save_image, enabled = page != null) {
                                if (chromeVisible && !capturingImage && pendingSave == null) saveMenuVisible = true
                            }
                            if (style.appearance == Appearance.Material) {
                                DropdownMenuPopup(
                                    expanded = saveMenuVisible,
                                    onDismissRequest = { saveMenuVisible = false },
                                    popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Above),
                                ) {
                                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                                        labels.forEachIndexed { index, label ->
                                            DropdownMenuItem(
                                                onClick = { choose(index) },
                                                text = { Text(stringResource(label)) },
                                                shape = MenuDefaults.itemShape(index = index, count = labels.size).shape,
                                            )
                                        }
                                    }
                                }
                            } else if (!glass) {
                                WindowListPopup(
                                    show = saveMenuVisible,
                                    onDismissRequest = { saveMenuVisible = false },
                                    alignment = PopupPositionProvider.Align.End,
                                ) {
                                    ListPopupColumn {
                                        labels.forEachIndexed { index, label ->
                                            DropdownImpl(stringResource(label), labels.size, false, index, onSelectedIndexChange = choose)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (glass && saveAnchor != Rect.Zero) {
            GlassPopup(
                saveMenuVisible, { saveMenuVisible = false }, saveAnchor, saveMenuBackdrop,
                visuals = GlassPopupDefaults.visuals(shadow = Os4ControlShadow),
            ) {
                labels.forEachIndexed { index, label ->
                    GlassPopupItem(stringResource(label), onClick = { choose(index) })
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
    if (style.appearance == Appearance.Material) {
        FilledTonalIconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = CircleShape),
            modifier = Modifier.size(48.dp),
            enabled = enabled,
            colors = if (grouped) {
                IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    disabledContainerColor = Color.Transparent,
                )
            } else IconButtonDefaults.filledTonalIconButtonColors(),
        ) {
            Icon(painterResource(when (label) {
                R.string.browser_close -> R.drawable.ic_material_close
                R.string.browser_refresh -> R.drawable.ic_browser_refresh
                R.string.browser_previous_page, R.string.browser_next_page -> R.drawable.ic_browser_previous
                else -> R.drawable.ic_browser_download
            }), description, Modifier.rotate(if (label == R.string.browser_next_page) 180f else 0f))
        }
    } else {
        val icon: @Composable () -> Unit = {
            Symbol(when (label) {
                R.string.browser_close -> MiuixIcons.Symbol.Close1
                R.string.browser_refresh -> MiuixIcons.Symbol.Refresh
                R.string.browser_previous_page -> MiuixIcons.Symbol.ChevronBackward
                R.string.browser_next_page -> MiuixIcons.Symbol.ChevronForward
                else -> MiuixIcons.Symbol.Download
            }, description, Modifier.size(24.dp), tint = style.text.copy(alpha = if (enabled) 1f else 0.38f))
        }
        if (grouped) {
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
        } else if (enabled && style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            GlassIconButton(onClick = onClick, size = 48.dp, shadow = Os4ControlShadow, content = icon)
        } else {
            MiuixIconButton(
                onClick = onClick, modifier = Modifier.size(48.dp), enabled = enabled,
                backgroundColor = style.surface, content = icon,
            )
        }
    }
}
