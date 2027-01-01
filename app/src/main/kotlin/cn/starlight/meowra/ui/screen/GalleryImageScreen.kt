package cn.starlight.meowra.ui.screen

import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.gallery.GalleryAlbum
import cn.starlight.meowra.gallery.GalleryImage
import cn.starlight.meowra.gallery.GalleryStore
import cn.starlight.meowra.gallery.duplicate.GalleryDuplicateSearch
import cn.starlight.meowra.gallery.media.GalleryVideoSound
import cn.starlight.meowra.gallery.storage.galleryShareIntent
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.widget.ContentSystemBars
import cn.starlight.meowra.ui.widget.GalleryDetailTopBar
import cn.starlight.meowra.ui.widget.GalleryPictureAction
import cn.starlight.meowra.ui.widget.GalleryPictureGlassMenu
import cn.starlight.meowra.ui.widget.GalleryPictureGlassPopup
import cn.starlight.meowra.ui.widget.GalleryPictureToolbarAction
import cn.starlight.meowra.ui.widget.GalleryVideo
import cn.starlight.meowra.ui.widget.GalleryVideoSpeedButton
import cn.starlight.meowra.ui.widget.LayeredBackdrop
import cn.starlight.meowra.ui.widget.MeowraActionDialog
import cn.starlight.meowra.ui.widget.MeowraTextField
import cn.starlight.meowra.ui.widget.contentSafeDrawing
import cn.starlight.meowra.ui.widget.rememberGalleryBitmap
import cn.starlight.meowra.ui.widget.topBarBlur
import cn.starlight.meowra.util.SystemUtil
import cn.starlight.meowra.util.imageFitWidthZoom
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Pin
import top.yukonga.miuix.kmp.icon.symbol.RotateLeft
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.symbol.Symbol

@Composable
internal fun GalleryImageScreen(
    store: GalleryStore,
    album: GalleryAlbum,
    initialImageId: String,
    videoSound: GalleryVideoSound,
    duplicateSearch: GalleryDuplicateSearch?,
    authorizeAlbum: (GalleryAlbum, () -> Unit) -> Unit,
    authorizeOperation: (() -> Unit) -> Unit,
    canUseAlbum: () -> Boolean,
    showBackground: Boolean = false,
    blurTop: Boolean,
    backdrop: Backdrop? = null,
    active: Boolean = true,
    editedImageId: String? = null,
    onEditedImageShown: () -> Unit = {},
    onRotate: (() -> Unit)? = null,
    onEdit: (GalleryImage) -> Unit,
    onBack: () -> Unit,
) {
    val albumId = album.id
    var initialOrder by rememberSaveable(albumId, initialImageId) {
        mutableStateOf(album.browseOrder(initialImageId, duplicateSearch))
    }
    val duplicates = duplicateSearch?.result?.groups
    val available = remember(album.images, initialOrder, duplicateSearch, duplicates) {
        album.browseImages(initialOrder, includeNew = duplicateSearch == null, duplicateGroups = duplicates)
    }
    // 相册索引先于操作回调更新，保留原来的页面直到翻页结束
    var previousPages by remember(albumId, initialImageId) { mutableStateOf(available) }
    val removing = available.size < previousPages.size
    val pages = if (removing) previousPages else available
    val initialPage = remember(albumId, initialImageId) { pages.indexOfFirst { it.id == initialImageId }.coerceAtLeast(0) }
    val pager = rememberPagerState(initialPage = initialPage) { pages.size }
    LaunchedEffect(active, available) {
        if (available.isEmpty()) {
            if (active) onBack()
            return@LaunchedEffect
        }
        if (removing) {
            val current = pager.settledPage.coerceIn(pages.indices)
            val positions = HashMap<String, Int>(available.size)
            available.forEachIndexed { index, item -> positions[item.id] = index }
            val target = (current..pages.lastIndex).firstOrNull { pages[it].id in positions }
                ?: (current - 1 downTo 0).firstOrNull { pages[it].id in positions }
            try {
                if (active && target != null && target != current) pager.animateScrollToPage(target, animationSpec = tween(220))
            } finally {
                initialOrder = available.mapTo(ArrayList(available.size)) { it.id }
                previousPages = available
                pager.requestScrollToPage(target?.let { positions.getValue(pages[it].id) } ?: 0)
            }
        } else previousPages = available
    }
    val image = pages.getOrNull(pager.settledPage) ?: pages.lastOrNull() ?: return
    val headerImage = pages.getOrNull(pager.currentPage) ?: image
    val editedPage = remember(pages, editedImageId) { editedImageId?.let { id -> pages.indexOfFirst { it.id == id } } }
    val editedImageShown by rememberUpdatedState(onEditedImageShown)
    LaunchedEffect(active, editedImageId, editedPage) {
        if (active && editedPage != null) {
            if (duplicateSearch != null && editedPage < 0 && editedImageId != null && album.images.any { it.id == editedImageId }) {
                initialOrder = ArrayList(initialOrder).apply { add(editedImageId) }
                return@LaunchedEffect
            }
            if (editedPage >= 0) pager.scrollToPage(editedPage)
            editedImageShown()
        }
    }
    val videoSpeed = rememberSaveable(albumId, initialImageId) { mutableFloatStateOf(1f) }
    // 按钮随两页的可见比例过渡，实际操作和播放器仍跟随停稳的页面
    fun visibleFraction(matches: (GalleryImage) -> Boolean): Float {
        val index = pager.currentPage
        val offset = pager.currentPageOffsetFraction
        val current = pages.getOrNull(index)?.let(matches) == true
        val adjacent = pages.getOrNull(index + if (offset < 0f) -1 else 1)?.let(matches) ?: current
        val distance = if (current == adjacent) 0f else abs(offset)
        return if (current) 1f - distance else distance
    }
    val videoFraction = remember(pager, pages) { derivedStateOf { visibleFraction { it.isVideo } } }
    val pinned = key(image.id) {
        animateFloatAsState(if (image.pinned) 1f else 0f, tween(160), label = "Gallery pin")
    }
    val pinFraction = remember(pager, pages, pinned) {
        derivedStateOf { if (pager.isScrollInProgress) visibleFraction { it.pinned } else pinned.value }
    }
    val speedSpace by remember(videoFraction) { derivedStateOf { (videoFraction.value * 5f).coerceAtMost(1f) } }
    val videoBrightness = rememberSaveable(albumId, initialImageId) { mutableFloatStateOf(-1f) }
    val window = LocalActivity.current?.window
    if (active && image.isVideo && window != null) {
        LaunchedEffect(window) {
            val original = window.attributes.screenBrightness
            try {
                snapshotFlow { videoBrightness.floatValue }.collect { value ->
                    if (value >= 0f) SystemUtil.setWindowBrightness(window, value)
                }
            } finally {
                if (videoBrightness.floatValue >= 0f) SystemUtil.setWindowBrightness(window, original)
            }
        }
    }
    // 只给真正翻走的视频计时，相邻预加载页不提前读取或覆盖进度
    val resumePoints = rememberSaveable(albumId, initialImageId) { hashMapOf<String, Pair<Long, Int>>() }
    val videoPosition = if (image.isVideo) rememberSaveable(image.id) {
        val point = resumePoints[image.id]
        mutableIntStateOf(point?.takeIf { SystemClock.elapsedRealtime() - it.first in 0L..5000L }?.second ?: 0)
    } else null
    if (videoPosition != null) {
        DisposableEffect(image.id) {
            resumePoints.remove(image.id)
            onDispose {
                val now = SystemClock.elapsedRealtime()
                resumePoints.values.removeAll { now - it.first > 5000L }
                if (videoPosition.intValue > 0) resumePoints[image.id] = now to videoPosition.intValue
            }
        }
    }
    var showControls by rememberSaveable { mutableStateOf(true) }
    val controlsAlpha by animateFloatAsState(
        if (showControls) 1f else 0f,
        tween(if (showControls) 320 else 280),
        label = "Gallery controls and background",
    )
    val controlsVisible by remember { derivedStateOf { controlsAlpha > 0f } }
    ContentSystemBars(showControls, active)
    val style = LocalMeowraStyle.current
    val glass = style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val savedTime = remember(context, configuration, headerImage.savedAtMillis) {
        if (headerImage.savedAtMillis <= 0L) "" else {
            val date = Date(headerImage.savedAtMillis)
            "${DateFormat.getMediumDateFormat(context).format(date)} · ${DateFormat.getTimeFormat(context).format(date)}"
        }
    }
    val imageBackdrop = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && (glass || blurTop)) rememberLayerBackdrop() else null
    val toolbarBackdrop = if (showBackground && backdrop != null && imageBackdrop != null) {
        remember(backdrop, imageBackdrop) { LayeredBackdrop(backdrop, imageBackdrop) }
    } else imageBackdrop
    val glassMenu = if (glass) remember(image.id) { GalleryPictureGlassMenu() } else null
    val canAct = { !removing && !pager.isScrollInProgress && pages.getOrNull(pager.settledPage)?.id == image.id }
    GalleryPictureActions(
        store, albumId, listOf(image), onEdit = onEdit,
        authorizeAlbum = authorizeAlbum, authorizeOperation = authorizeOperation, canUseAlbum = canUseAlbum,
    ) { pictureActions, enabled ->
        val back: @Composable () -> Unit = {
            GalleryIconButton(MiuixIcons.Symbol.ChevronBackward, R.string.navigate_back, mirrored = rtl,
                enabled = active && showControls,
                onClick = { if (!pager.isScrollInProgress) onBack() },
            )
        }
        val actions: @Composable RowScope.() -> Unit = {
            if (speedSpace > 0f) GalleryVideoSpeedButton(
                videoSpeed, enabled = active && showControls && enabled,
                modifier = Modifier.layout { measurable, constraints ->
                    val button = measurable.measure(constraints)
                    val width = (button.width * speedSpace).roundToInt()
                    layout(width, button.height) {
                        if (width == button.width) button.placeRelativeWithLayer(0, 0) {
                            val progress = ((videoFraction.value - 0.2f) / 0.6f).coerceIn(0f, 1f)
                            alpha = progress * progress * (3f - 2f * progress)
                        }
                    }
                },
            )
            GalleryIconButton(
                MiuixIcons.Symbol.RotateLeft, R.string.gallery_rotate_screen,
                enabled = active && showControls && onRotate != null && enabled,
                onClick = { if (!pager.isScrollInProgress) onRotate?.invoke() },
            )
        }
        val toolbarActions: @Composable RowScope.() -> Unit = {
            pictureActions.forEach { action ->
                key(action.icon, image.id.takeIf { action.options.isNotEmpty() }) {
                    GalleryPictureToolbarAction(
                        action, active && showControls && enabled, glassMenu, canAct,
                        pinFraction = pinFraction.takeIf { action.icon == MiuixIcons.Symbol.Pin },
                    )
                }
            }
        }
        val controlHeight = 64.dp
        val controlInsets = WindowInsets.contentSafeDrawing
        val controls = if (showControls || controlsVisible) {
            Modifier.graphicsLayer { alpha = controlsAlpha }
                .then(if (showControls) Modifier else Modifier.semantics { hideFromAccessibility() })
        } else null
        val photoModifier = Modifier.fillMaxSize().then(
            if (landscape) Modifier else Modifier.windowInsetsPadding(controlInsets)
                .padding(top = controlHeight, bottom = controlHeight + 28.dp),
        )
        Box(
            Modifier.fillMaxSize()
                .pointerInput(active) { if (active) detectTapGestures { showControls = !showControls } },
        ) {
            Box(
                Modifier.matchParentSize()
                    .then(if (imageBackdrop == null) Modifier else Modifier.layerBackdrop(imageBackdrop))
                    .then(if (showBackground) Modifier else Modifier.background(style.background))
                    .drawBehind { drawRect(Color.Black, alpha = 1f - controlsAlpha) },
            ) {
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 2,
                    userScrollEnabled = active && enabled && !removing,
                    key = { pages[it].id },
                    overscrollEffect = null,
                ) { index ->
                    val item = pages[index]
                    val foreground = index == pager.currentPage
                    if (item.isVideo) {
                        GalleryVideo(
                            item, foreground, position = videoPosition.takeIf { item.id == image.id }, enabled = active && enabled && !removing,
                            swiping = pager.isScrollInProgress, speed = videoSpeed, sound = videoSound, brightness = videoBrightness,
                            controls = controls, toolbarHeight = controlHeight,
                        ) { if (active) showControls = !showControls }
                    } else ZoomableGalleryImage(item, photoModifier, foreground) { if (active) showControls = !showControls }
                }
            }
            Box(Modifier.matchParentSize().windowInsetsPadding(controlInsets)) {
                if (controls != null) {
                    Box(
                        Modifier.align(Alignment.TopCenter).fillMaxWidth().height(controlHeight)
                            .clipToBounds().then(controls).topBarBlur(toolbarBackdrop.takeIf { blurTop }, style.background),
                    ) {
                        GalleryDetailTopBar(
                            headerImage.name, savedTime, navigationIcon = back, actions = actions,
                            backdrop = if (blurTop) toolbarBackdrop else backdrop.takeIf { showBackground }, transparentContainer = true,
                            titlePage = pager.currentPage,
                            titleEndPadding = { 68.dp + 52.dp * speedSpace },
                        )
                    }
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(controlHeight).then(controls),
                        contentAlignment = Alignment.Center,
                    ) {
                        GalleryContextToolbar(Modifier, backdrop = toolbarBackdrop, content = toolbarActions)
                    }
                }
                GalleryPictureGlassPopup(glassMenu, toolbarBackdrop, active && showControls && enabled && canAct(), canAct)
            }
        }
    }
}

@Composable
internal fun GalleryPictureActions(
    store: GalleryStore,
    albumId: String,
    images: List<GalleryImage>,
    onRemoved: () -> Unit = {},
    onEdit: (GalleryImage) -> Unit,
    authorizeAlbum: (GalleryAlbum, () -> Unit) -> Unit,
    authorizeOperation: (() -> Unit) -> Unit,
    canUseAlbum: () -> Boolean,
    canMove: Boolean = true,
    onSaveSelection: ((List<String>) -> Unit)? = null,
    content: @Composable (List<GalleryPictureAction>, Boolean) -> Unit,
) {
    val material = LocalMeowraStyle.current.appearance == Appearance.Material
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val image = images.singleOrNull()
    val ids = remember(images) { images.mapTo(linkedSetOf()) { it.id } }
    val pinned = images.isNotEmpty() && images.all { it.pinned }
    val sensitive = images.isNotEmpty() && images.all { it.sensitive }
    var working by remember { mutableStateOf(false) }
    var renaming by remember(image?.id) { mutableStateOf(false) }
    var deleting by remember(ids) { mutableStateOf(false) }
    var pendingMove by remember { mutableStateOf<List<GalleryImage>?>(null) }
    val failed = { Toast.makeText(context, R.string.gallery_image_action_failed, Toast.LENGTH_SHORT).show() }
    var pendingSaveId by rememberSaveable { mutableStateOf<String?>(null) }
    val createDocument = remember(image?.mime) { CreateDocument(image?.mime ?: "application/octet-stream") }
    val saveDocument = rememberLauncherForActivityResult(createDocument) { uri ->
        val imageId = pendingSaveId
        pendingSaveId = null
        if (uri != null && imageId != null && canUseAlbum()) {
            working = true
            scope.launch {
                try {
                    if (store.saveImageToDocument(albumId, imageId, uri)) {
                        val message = if (image?.isVideo == true) R.string.gallery_video_saved else R.string.gallery_image_saved
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    } else failed()
                } finally {
                    working = false
                }
            }
        }
    }
    fun updateFlags(pinned: Boolean? = null, sensitive: Boolean? = null) {
        authorizeOperation {
            working = true
            scope.launch {
                try {
                    if (!store.setImageFlags(albumId, ids, pinned, sensitive)) failed()
                } finally {
                    working = false
                }
            }
        }
    }
    val move: (() -> Unit)? = if (canMove) ({ authorizeOperation { pendingMove = images } }) else null
    content(
        listOf(
            GalleryPictureAction(
                MiuixIcons.Symbol.Pin, if (pinned) R.string.gallery_image_unpin else R.string.gallery_image_pin,
                selected = pinned,
            ) { updateFlags(pinned = !pinned) },
            GalleryPictureAction(MiuixIcons.Symbol.Edit, R.string.gallery_image_rename, enabled = image != null) {
                authorizeOperation { renaming = true }
            },
            GalleryPictureAction(MiuixIcons.Symbol.Share, R.string.gallery_image_share) {
                authorizeOperation {
                    working = true
                    scope.launch {
                        try {
                            val share = galleryShareIntent(context, images)
                            if (canUseAlbum()) context.startActivity(Intent.createChooser(share, null))
                        } catch (error: Exception) {
                            if (error is CancellationException) throw error
                            failed()
                        } finally {
                            working = false
                        }
                    }
                }
            },
            GalleryPictureAction(MiuixIcons.Symbol.More, R.string.gallery_image_more, options = buildList {
                add(R.string.gallery_image_save_to_album to {
                    authorizeOperation {
                        if (image == null) {
                            onSaveSelection?.invoke(ids.toList())
                        } else if (!working && pendingSaveId == null) {
                            pendingSaveId = image.id
                            runCatching { saveDocument.launch(image.name) }.onFailure {
                                pendingSaveId = null
                                failed()
                            }
                        }
                    }
                })
                if (image?.isVideo != true) add(R.string.gallery_edit_photo to image?.let { { onEdit(it) } })
                add(R.string.gallery_image_move_to_album to move)
                add((if (sensitive) R.string.gallery_image_unmark_sensitive else R.string.gallery_image_mark_sensitive) to {
                    updateFlags(sensitive = !sensitive)
                })
            }) {},
            GalleryPictureAction(MiuixIcons.Symbol.Delete, R.string.gallery_image_delete) {
                authorizeOperation { deleting = true }
            },
        ),
        images.isNotEmpty() && !working && pendingSaveId == null && pendingMove == null && !renaming && !deleting,
    )

    pendingMove?.let { moving ->
        GalleryMoveDialog(
            store, albumId, moving, authorizeAlbum, canUseAlbum,
            onDismiss = { pendingMove = null }, onMoved = onRemoved,
        )
    }
    if (renaming && image != null) {
        val field = rememberTextFieldState(image.name)
        val name = field.text.toString().trim()
        MeowraActionDialog(
            title = stringResource(R.string.gallery_image_rename), confirmLabel = stringResource(R.string.config_save),
            canConfirm = !working && name.isNotEmpty() && name != "." && name != ".." &&
                name.none { it == '/' || it == '\\' || it.isISOControl() },
            onDismiss = { renaming = false },
            onConfirm = {
                if (canUseAlbum()) {
                    working = true
                    scope.launch {
                        try {
                            if (store.renameImage(albumId, image.id, name)) renaming = false else failed()
                        } finally {
                            working = false
                        }
                    }
                }
            },
        ) {
            MeowraTextField(field, stringResource(R.string.config_name))
        }
    }
    if (deleting) {
        MeowraActionDialog(
            title = stringResource(if (image == null) R.string.gallery_delete_selected else R.string.gallery_image_delete),
            confirmLabel = stringResource(R.string.gallery_image_delete), canConfirm = !working && ids.isNotEmpty(),
            destructive = true,
            onDismiss = { if (!working) deleting = false },
            onConfirm = {
                if (canUseAlbum()) {
                    working = true
                    scope.launch {
                        try {
                            if (store.deleteImages(albumId, ids)) {
                                deleting = false
                                onRemoved()
                            } else failed()
                        } finally {
                            working = false
                        }
                    }
                }
            },
        ) {
            val message = if (image == null) pluralStringResource(R.plurals.gallery_delete_selected_message, ids.size, ids.size)
            else stringResource(R.string.gallery_image_delete_message, image.name)
            if (material) Text(message) else MiuixText(message)
        }
    }
}

@Composable
private fun ZoomableGalleryImage(image: GalleryImage, modifier: Modifier, foreground: Boolean, onTap: () -> Unit) {
    var zoomOverride by remember(image.id) { mutableStateOf<Float?>(null) }
    val zoomed by remember(image.id) { derivedStateOf { (zoomOverride ?: 1f) > 1f } }
    var translation by remember(image.id) { mutableStateOf(Offset.Zero) }
    val currentOnTap by rememberUpdatedState(onTap)

    BoxWithConstraints(modifier.clipToBounds()) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        if (width == 0 || height == 0) return@BoxWithConstraints
        val viewport = IntSize(width, height)
        val photo = rememberGalleryBitmap(image, viewport, foreground, zoomed)
        val ratio = photo?.let { it.width.toFloat() / it.height } ?: 1f
        val fittedWidth = minOf(width.toFloat(), height * ratio)
        val fittedHeight = minOf(height.toFloat(), width / ratio)
        val defaultZoom = imageFitWidthZoom(width, height, ratio)

        fun clamp(offset: Offset, zoom: Float): Offset {
            val xLimit = ((fittedWidth * zoom - width) / 2f).coerceAtLeast(0f)
            val yLimit = ((fittedHeight * zoom - height) / 2f).coerceAtLeast(0f)
            return Offset(offset.x.coerceIn(-xLimit, xLimit), offset.y.coerceIn(-yLimit, yLimit))
        }

        fun move(zoom: Float, centroid: Offset, pan: Offset) {
            if (photo == null) return
            val currentZoom = zoomOverride ?: defaultZoom
            val factor = zoom / currentZoom
            val anchor = if (centroid == Offset.Unspecified) Offset.Zero else centroid - Offset(width / 2f, height / 2f)
            val shifted = clamp(translation, currentZoom) * factor + anchor * (1 - factor) + pan
            if (zoom != currentZoom) zoomOverride = zoom
            translation = clamp(shifted, zoom)
        }

        val transform = rememberTransformableState { centroid, zoom, pan, _ ->
            move(((zoomOverride ?: defaultZoom) * zoom).coerceIn(1f, 8f), centroid, pan)
        }
        val onDoubleTap by rememberUpdatedState<(Offset) -> Unit> { position ->
            if ((zoomOverride ?: defaultZoom) == defaultZoom) {
                move((defaultZoom * 2.5f).coerceAtMost(8f), position, Offset.Zero)
            } else {
                zoomOverride = null
                translation = Offset.Zero
            }
        }
        Box(
            Modifier.fillMaxSize().transformable(transform, canPan = { pan ->
                val zoom = zoomOverride ?: defaultZoom
                if (abs(pan.x) > abs(pan.y)) fittedWidth * zoom > width + 1f
                else fittedHeight * zoom > height + 1f
            }, lockRotationOnZoomPan = true).pointerInput(image.id) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    val firstUp = waitForUpOrCancellation() ?: return@awaitEachGesture
                    firstUp.consume()
                    // 首次抬手立即开始淡变，确认双击后撤回
                    currentOnTap()

                    val secondDown = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) {
                        val earliest = firstUp.uptimeMillis + viewConfiguration.doubleTapMinTimeMillis
                        var down = awaitFirstDown()
                        while (down.uptimeMillis < earliest) down = awaitFirstDown()
                        down
                    } ?: return@awaitEachGesture
                    secondDown.consume()
                    val secondUp = waitForUpOrCancellation() ?: return@awaitEachGesture
                    secondUp.consume()
                    currentOnTap()
                    onDoubleTap(secondUp.position)
                }
            },
        ) {
            if (photo != null) {
                Image(
                    remember(photo) { photo.asImageBitmap() }, image.name,
                    Modifier.fillMaxSize().graphicsLayer {
                        val zoom = zoomOverride ?: defaultZoom
                        val offset = clamp(translation, zoom)
                        scaleX = zoom
                        scaleY = zoom
                        translationX = offset.x
                        translationY = offset.y
                    },
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
}
