package cn.starlight.meowra.ui.screen

import android.content.ClipData
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.text.format.DateFormat
import android.widget.Toast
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.GalleryAlbum
import cn.starlight.meowra.ui.GalleryAlbumChangeResult
import cn.starlight.meowra.ui.GalleryImage
import cn.starlight.meowra.ui.GalleryStore
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.widget.GalleryDetailTopBar
import cn.starlight.meowra.ui.widget.GalleryPictureAction
import cn.starlight.meowra.ui.widget.GalleryPictureGlassMenu
import cn.starlight.meowra.ui.widget.GalleryPictureGlassPopup
import cn.starlight.meowra.ui.widget.GalleryPictureToolbarAction
import cn.starlight.meowra.ui.widget.ContentSystemBars
import cn.starlight.meowra.ui.widget.contentSafeDrawing
import cn.starlight.meowra.ui.widget.LayeredBackdrop
import cn.starlight.meowra.ui.widget.MeowraActionDialog
import cn.starlight.meowra.ui.widget.os4TextFieldColors
import cn.starlight.meowra.ui.widget.rememberGalleryBitmap
import cn.starlight.meowra.util.galleryShareUri
import cn.starlight.meowra.util.galleryFitWidthZoom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Pin
import top.yukonga.miuix.kmp.icon.symbol.RotateLeft
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import java.util.Date
import kotlin.math.abs

@Composable
internal fun GalleryImageScreen(
    store: GalleryStore,
    albumId: String,
    images: List<GalleryImage>,
    initialImageId: String,
    randomBrowse: Boolean,
    duplicateSearch: GalleryDuplicateSearch?,
    authorizeAlbum: (GalleryAlbum, () -> Unit) -> Unit,
    authorizeOperation: (() -> Unit) -> Unit,
    canUseAlbum: () -> Boolean,
    showBackground: Boolean = false,
    backdrop: Backdrop? = null,
    active: Boolean = true,
    editedImageId: String? = null,
    onEditedImageShown: () -> Unit = {},
    onRotate: (() -> Unit)? = null,
    onEdit: (GalleryImage) -> Unit,
    onBack: () -> Unit,
) {
    var initialOrder by rememberSaveable(albumId, initialImageId) {
        val ids = if (duplicateSearch == null) images.map { it.id } else {
            duplicateSearch.groups(images.associateBy { it.id }).flatten().map { it.id }
        }
        val anchor = ids.indexOf(initialImageId)
        val order = if (duplicateSearch != null && anchor < 0) {
            ids + initialImageId
        } else if (duplicateSearch == null && randomBrowse && anchor >= 0) {
            ids.subList(0, anchor).shuffled() + ids[anchor] + ids.subList(anchor + 1, ids.size).shuffled()
        } else {
            ids
        }
        mutableStateOf(ArrayList(order))
    }
    val pages = remember(images, initialOrder, duplicateSearch) {
        val remaining = images.associateByTo(LinkedHashMap()) { it.id }
        val ordered = initialOrder.mapNotNull(remaining::remove)
        if (duplicateSearch != null) ordered else ordered + remaining.values
    }
    LaunchedEffect(active, pages.isEmpty()) {
        if (active && pages.isEmpty()) onBack()
    }
    val pager = rememberPagerState(initialPage = pages.indexOfFirst { it.id == initialImageId }.coerceAtLeast(0)) { pages.size }
    val image = pages.getOrNull(pager.settledPage) ?: pages.lastOrNull() ?: return
    val headerImage = pages.getOrNull(pager.currentPage) ?: image
    val editedPage = editedImageId?.let { id -> pages.indexOfFirst { it.id == id } }
    val editedImageShown by rememberUpdatedState(onEditedImageShown)
    LaunchedEffect(active, editedImageId, editedPage) {
        if (active && editedPage != null) {
            if (duplicateSearch != null && editedPage < 0 && editedImageId != null && images.any { it.id == editedImageId }) {
                initialOrder = ArrayList(initialOrder).apply { add(editedImageId) }
                return@LaunchedEffect
            }
            if (editedPage >= 0) pager.scrollToPage(editedPage)
            editedImageShown()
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
    val imageBackdrop = if (glass) rememberLayerBackdrop() else null
    val toolbarBackdrop = if (showBackground && backdrop != null && imageBackdrop != null) {
        remember(backdrop, imageBackdrop) { LayeredBackdrop(backdrop, imageBackdrop) }
    } else imageBackdrop
    val glassMenu = if (glass) remember(image.id) { GalleryPictureGlassMenu() } else null
    val canAct = { !pager.isScrollInProgress && pages.getOrNull(pager.settledPage)?.id == image.id }
    GalleryPictureActions(
        store, albumId, image, onDeleted = onBack, onEdit = { onEdit(image) }, onMoved = onBack,
        authorizeAlbum = authorizeAlbum, authorizeOperation = authorizeOperation, canUseAlbum = canUseAlbum,
    ) { pictureActions, enabled ->
        val back: @Composable () -> Unit = {
            GalleryHeaderButton(MiuixIcons.Symbol.ChevronBackward, R.string.navigate_back, mirrored = rtl,
                enabled = active && showControls,
                onClick = { if (!pager.isScrollInProgress) onBack() },
            )
        }
        val actions: @Composable RowScope.() -> Unit = {
            GalleryHeaderButton(
                MiuixIcons.Symbol.RotateLeft, R.string.gallery_rotate_screen,
                enabled = active && showControls && onRotate != null && enabled,
                onClick = { if (!pager.isScrollInProgress) onRotate?.invoke() },
            )
        }
        val toolbarActions: @Composable RowScope.() -> Unit = {
            pictureActions.forEach { action ->
                key(image.id, action.label) {
                    GalleryPictureToolbarAction(action, active && showControls && enabled, glassMenu, canAct)
                }
            }
        }
        val controlHeight = 64.dp
        val controlInsets = WindowInsets.contentSafeDrawing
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
                    modifier = Modifier.fillMaxSize().then(
                        if (landscape) Modifier else Modifier.windowInsetsPadding(controlInsets)
                            .padding(top = controlHeight, bottom = controlHeight + 28.dp),
                    ),
                    beyondViewportPageCount = 2,
                    userScrollEnabled = active && enabled,
                    key = { pages[it].id },
                    overscrollEffect = null,
                ) { index ->
                    ZoomableGalleryImage(pages[index], Modifier.fillMaxSize()) { if (active) showControls = !showControls }
                }
            }
            Box(Modifier.matchParentSize().windowInsetsPadding(controlInsets)) {
                if (showControls || controlsVisible) {
                    val fade = Modifier.graphicsLayer { alpha = controlsAlpha }
                        .then(if (showControls) Modifier else Modifier.semantics { hideFromAccessibility() })
                    Box(
                        Modifier.align(Alignment.TopCenter).fillMaxWidth().height(controlHeight)
                            .clipToBounds().then(fade),
                    ) {
                        GalleryDetailTopBar(
                            headerImage.name, savedTime, navigationIcon = back, actions = actions,
                            backdrop = backdrop.takeIf { showBackground }, transparentContainer = true,
                            titlePage = pager.currentPage,
                        )
                    }
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(controlHeight).then(fade),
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
    image: GalleryImage,
    onDeleted: () -> Unit = {},
    onEdit: (() -> Unit)? = null,
    onMoved: (() -> Unit)? = null,
    authorizeAlbum: ((GalleryAlbum, () -> Unit) -> Unit)? = null,
    authorizeOperation: (() -> Unit) -> Unit = { it() },
    canUseAlbum: () -> Boolean = { true },
    content: @Composable (List<GalleryPictureAction>, Boolean) -> Unit,
) {
    val appearance = LocalMeowraStyle.current.appearance
    val material = appearance == Appearance.Material
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember(image.id) { mutableStateOf(false) }
    var renaming by remember(image.id) { mutableStateOf(false) }
    var deleting by remember(image.id) { mutableStateOf(false) }
    var choosingDestination by remember(image.id) { mutableStateOf(false) }
    val failed = { Toast.makeText(context, R.string.gallery_image_action_failed, Toast.LENGTH_SHORT).show() }
    var pendingSaveId by rememberSaveable { mutableStateOf<String?>(null) }
    val saveDocument = rememberLauncherForActivityResult(CreateDocument(image.mime)) { uri ->
        val imageId = pendingSaveId
        pendingSaveId = null
        if (uri != null && canUseAlbum()) {
            working = true
            scope.launch {
                try {
                    if (store.saveImageToDocument(albumId, imageId, uri)) {
                        Toast.makeText(context, R.string.gallery_image_saved, Toast.LENGTH_SHORT).show()
                    } else failed()
                } finally {
                    working = false
                }
            }
        }
    }
    content(
        listOf(
            GalleryPictureAction(
                MiuixIcons.Symbol.Pin, if (image.pinned) R.string.gallery_image_unpin else R.string.gallery_image_pin,
                selected = image.pinned,
            ) {
                authorizeOperation {
                    working = true
                    scope.launch {
                        try {
                            if (!store.setPinned(albumId, image.id, !image.pinned)) failed()
                        } finally {
                            working = false
                        }
                    }
                }
            },
            GalleryPictureAction(MiuixIcons.Symbol.Edit, R.string.gallery_image_rename) {
                authorizeOperation { renaming = true }
            },
            GalleryPictureAction(MiuixIcons.Symbol.Share, R.string.gallery_image_share) {
                authorizeOperation {
                    working = true
                    scope.launch {
                        try {
                            val uri = galleryShareUri(context, image)
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = image.mime
                                putExtra(Intent.EXTRA_STREAM, uri)
                                clipData = ClipData.newRawUri(image.name, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(share, null))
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
                        if (!working && pendingSaveId == null) {
                            pendingSaveId = image.id
                            runCatching { saveDocument.launch(image.name) }.onFailure {
                                pendingSaveId = null
                                failed()
                            }
                        }
                    }
                })
                if (onEdit != null) add(R.string.gallery_edit_photo to onEdit)
                if (onMoved != null && authorizeAlbum != null) {
                    add(R.string.gallery_image_move_to_album to { authorizeOperation { choosingDestination = true } })
                }
                add((if (image.sensitive) R.string.gallery_image_unmark_sensitive else R.string.gallery_image_mark_sensitive) to {
                    authorizeOperation {
                        working = true
                        scope.launch {
                            try {
                                if (!store.setSensitive(albumId, image.id, !image.sensitive)) failed()
                            } finally {
                                working = false
                            }
                        }
                    }
                })
            }) {},
            GalleryPictureAction(MiuixIcons.Symbol.Delete, R.string.gallery_image_delete) {
                authorizeOperation { deleting = true }
            },
        ),
        !working && pendingSaveId == null,
    )

    if (choosingDestination && onMoved != null && authorizeAlbum != null) {
        var destinationId by rememberSaveable(image.id) { mutableStateOf<String?>(null) }
        val moveScope = rememberCoroutineScope()
        val duplicateCheck = rememberGalleryDuplicateCheck(moving = true)
        if (duplicateCheck?.pending == null) GalleryDestinationDialog(
            store = store,
            authorizeAlbum = authorizeAlbum,
            selectedId = destinationId,
            onSelectionChange = { destinationId = it },
            onDismiss = { if (!working) choosingDestination = false },
            excludedAlbumId = albumId,
            confirmLabel = R.string.gallery_image_move,
            enabled = !working,
            onSelect = { album ->
                if (choosingDestination && !working && canUseAlbum()) {
                    working = true
                    moveScope.launch {
                        try {
                            val result = store.moveImage(albumId, image, album, duplicateCheck)
                            if (result != GalleryAlbumChangeResult.Failed) {
                                choosingDestination = false
                                if (result == GalleryAlbumChangeResult.CleanupPending) {
                                    Toast.makeText(context, R.string.gallery_album_cleanup_pending, Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(context, context.getString(R.string.gallery_image_moved, album.name), Toast.LENGTH_SHORT).show()
                                }
                                onMoved()
                            } else failed()
                        } finally {
                            working = false
                        }
                    }
                }
            },
        )
    }
    if (renaming) {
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
            val label = stringResource(R.string.config_name)
            when {
                material -> OutlinedTextField(
                    field, Modifier.fillMaxWidth(), label = { Text(label) }, lineLimits = TextFieldLineLimits.SingleLine,
                )
                appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> GlassTextField(
                    field, Modifier.fillMaxWidth(), colors = os4TextFieldColors(), label = label, lineLimits = TextFieldLineLimits.SingleLine,
                )
                else -> MiuixTextField(
                    field, Modifier.fillMaxWidth(), label = label, lineLimits = TextFieldLineLimits.SingleLine,
                )
            }
        }
    }
    if (deleting) {
        MeowraActionDialog(
            title = stringResource(R.string.gallery_image_delete), confirmLabel = stringResource(R.string.gallery_image_delete), canConfirm = !working,
            destructive = true,
            onDismiss = { deleting = false },
            onConfirm = {
                if (canUseAlbum()) {
                    working = true
                    scope.launch {
                        try {
                            if (store.deleteImage(albumId, image.id)) {
                                deleting = false
                                onDeleted()
                            } else failed()
                        } finally {
                            working = false
                        }
                    }
                }
            },
        ) {
            val message = stringResource(R.string.gallery_image_delete_message, image.name)
            if (material) Text(message) else MiuixText(message)
        }
    }
}

@Composable
private fun ZoomableGalleryImage(image: GalleryImage, modifier: Modifier, onTap: () -> Unit) {
    var zoomOverride by remember(image.id) { mutableStateOf<Float?>(null) }
    var translation by remember(image.id) { mutableStateOf(Offset.Zero) }
    val currentOnTap by rememberUpdatedState(onTap)

    BoxWithConstraints(modifier.clipToBounds()) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        if (width == 0 || height == 0) return@BoxWithConstraints
        val viewport = IntSize(width, height)
        val photo = rememberGalleryBitmap(
            image, viewport, zoomed = (zoomOverride ?: 1f) > 1f,
        )
        val ratio = photo?.let { it.width.toFloat() / it.height } ?: 1f
        val fittedWidth = minOf(width.toFloat(), height * ratio)
        val fittedHeight = minOf(height.toFloat(), width / ratio)
        val defaultZoom = galleryFitWidthZoom(width, height, ratio)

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

@Composable
private fun GalleryHeaderButton(
    icon: VariableSymbol,
    label: Int,
    mirrored: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val style = LocalMeowraStyle.current
    val description = stringResource(label)
    val content: @Composable () -> Unit = {
        Symbol(icon, description, Modifier.size(22.dp).graphicsLayer { if (mirrored) scaleX = -1f },
            tint = if (enabled) style.text else style.secondaryText.copy(alpha = 0.5f))
    }
    when {
        style.appearance == Appearance.Material -> FilledTonalIconButton(
            onClick, IconButtonDefaults.shapes(shape = CircleShape, pressedShape = CircleShape), enabled = enabled, content = content,
        )
        style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
            GlassIconButton(onClick = { if (enabled) onClick() }, content = content)
        else -> MiuixIconButton(onClick = onClick, enabled = enabled, content = content)
    }
}
