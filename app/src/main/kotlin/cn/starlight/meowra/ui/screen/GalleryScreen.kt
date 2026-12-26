@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package cn.starlight.meowra.ui.screen

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.GalleryAlbum
import cn.starlight.meowra.ui.GalleryCoverAspect
import cn.starlight.meowra.ui.GalleryDuplicates
import cn.starlight.meowra.ui.GalleryImage
import cn.starlight.meowra.ui.GalleryStorageLocation
import cn.starlight.meowra.ui.GalleryStore
import cn.starlight.meowra.ui.HomePostcardColors
import cn.starlight.meowra.ui.LocalGallerySettings
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.widget.GalleryAlbumCover
import cn.starlight.meowra.ui.widget.GalleryDetailTopBar
import cn.starlight.meowra.ui.widget.GalleryExportProgressDialog
import cn.starlight.meowra.ui.widget.GalleryImageAction
import cn.starlight.meowra.ui.widget.GalleryPhoto
import cn.starlight.meowra.ui.widget.GalleryPhotoBadge
import cn.starlight.meowra.ui.widget.GalleryPhotoPrefetch
import cn.starlight.meowra.ui.widget.GalleryPictureAction
import cn.starlight.meowra.ui.widget.GalleryPictureGlassMenu
import cn.starlight.meowra.ui.widget.GalleryPictureGlassPopup
import cn.starlight.meowra.ui.widget.GalleryPictureToolbarAction
import cn.starlight.meowra.ui.widget.LayeredBackdrop
import cn.starlight.meowra.ui.widget.LocalUnlockedPrivateAlbumIds
import cn.starlight.meowra.ui.widget.MeowraActionDialog
import cn.starlight.meowra.ui.widget.MeowraButton
import cn.starlight.meowra.ui.widget.MeowraIconButton
import cn.starlight.meowra.ui.widget.MeowraListPopupColumn
import cn.starlight.meowra.ui.widget.MeowraTextField
import cn.starlight.meowra.ui.widget.Os4ControlShadow
import cn.starlight.meowra.ui.widget.galleryGridReorder
import cn.starlight.meowra.ui.widget.meowraPopupVisuals
import cn.starlight.meowra.ui.widget.postcardBorder
import cn.starlight.meowra.ui.widget.rememberGalleryGridReorder
import cn.starlight.meowra.ui.widget.topBarBlur
import cn.starlight.meowra.ui.widget.withPostcardTint
import cn.starlight.meowra.util.decodeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox as MiuixCheckbox
import top.yukonga.miuix.kmp.basic.CheckboxDefaults as MiuixCheckboxDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixProgressIndicator
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.FloatingToolbar as MiuixFloatingToolbar
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbar
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbarDefaults
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.MoveFile
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import top.yukonga.miuix.kmp.window.WindowListPopup

private val galleryCacheWindow = LazyLayoutCacheWindow(aheadFraction = 0.5f, behindFraction = 0.5f)

@Composable
internal fun GalleryList(
    store: GalleryStore,
    contentPadding: PaddingValues,
    columns: GridCells,
    coverSize: IntSize,
    journal: HomePostcardColors?,
    onCreate: () -> Unit,
    contextAlbumId: String?,
    onContextAlbumChange: (String?) -> Unit,
    onOpen: (GalleryAlbum) -> Unit,
    state: LazyGridState,
    searchQuery: String,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val style = LocalMeowraStyle.current
    val sourceAlbums = store.albums
    val albums = remember(sourceAlbums, searchQuery) {
        if (searchQuery.isEmpty()) sourceAlbums else sourceAlbums.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }
    val context = LocalContext.current

    if (journal != null && sourceAlbums.isEmpty() && searchQuery.isEmpty() && store.loaded) {
        Box(modifier.verticalScroll(rememberScrollState()).padding(contentPadding), contentAlignment = Alignment.Center) {
            PostcardEmpty(journal, albums = true, onCreate)
        }
    } else if (albums.isEmpty()) {
        Box(modifier.padding(contentPadding), contentAlignment = Alignment.Center) {
            Text(
                stringResource(if (searchQuery.isEmpty()) R.string.gallery_empty else R.string.search_no_results),
                color = style.secondaryText, style = style.body,
            )
        }
    } else {
        val reorder = rememberGalleryGridReorder(state, albums, key = { it.id }) { ids ->
            store.reorderAlbums(ids).also { saved ->
                if (!saved) Toast.makeText(context, R.string.gallery_image_action_failed, Toast.LENGTH_SHORT).show()
            }
        }
        val orderedAlbums = reorder.reorderedIds?.let { ids ->
            val albumsById = remember(albums) { albums.associateBy { it.id } }
            remember(ids, albumsById) { ids.mapNotNull(albumsById::get) }
        } ?: albums
        if (active && reorder.draggedId == null && store.storageLocation != GalleryStorageLocation.Hidden) {
            val unlocked = LocalUnlockedPrivateAlbumIds.current
            val maskSensitive = LocalGallerySettings.current.maskSensitiveContent
            GalleryPhotoPrefetch(state, orderedAlbums, tileSize = coverSize, photo = { it.cover }) { album ->
                (album.isPrivate && album.id !in unlocked) || (maskSensitive && album.sensitive)
            }
        }
        Box(modifier) {
            LazyVerticalGrid(
                columns = columns,
                state = state,
                cacheWindow = galleryCacheWindow,
                modifier = Modifier.fillMaxSize().galleryGridReorder(
                    reorder,
                    enabled = searchQuery.isEmpty() && albums.size > 1,
                    contentPadding = contentPadding,
                    onLongPress = onContextAlbumChange,
                    canDragImmediately = { it == contextAlbumId },
                ),
                contentPadding = contentPadding,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(orderedAlbums, key = { it.id }) { album ->
                    val card = reorder.itemModifier(this, album.id)
                    GalleryPressCard(
                        if (journal == null) card.aspectRatio(GalleryCoverAspect)
                        else card.albumTape(journal, album.id).shadow(2.dp, RoundedCornerShape(12.dp)),
                        if (journal == null) 20.dp else 12.dp,
                        onClick = { onContextAlbumChange(null); onOpen(album) },
                        onLongClick = { onContextAlbumChange(album.id) },
                    ) {
                        if (journal != null) {
                            val frame = RoundedCornerShape(12.dp)
                            val selected = contextAlbumId == album.id
                            Column(
                                Modifier.fillMaxWidth().background(journal.paper)
                                    .border(if (selected) 2.dp else 1.dp,
                                        if (selected) journal.accent else journal.outline, frame)
                                    .padding(8.dp),
                            ) {
                                GalleryAlbumCover(
                                    album, Modifier.fillMaxWidth().aspectRatio(GalleryCoverAspect)
                                        .clip(RoundedCornerShape(6.dp)).background(journal.deviceCard),
                                    28.dp, journal.accent, grid = state, tileSize = coverSize,
                                ) {
                                    Symbol(MiuixIcons.Symbol.Image, null, Modifier.size(32.dp), tint = journal.accent)
                                }
                                Row(Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = 10.dp, bottom = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(album.name, Modifier.weight(1f), color = journal.ink, style = style.body,
                                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Symbol(MiuixIcons.Symbol.Image, null, Modifier.size(14.dp), tint = journal.accent)
                                    Text(album.images.size.toString(), color = journal.accent, style = style.caption, maxLines = 1)
                                }
                            }
                            return@GalleryPressCard
                        }
                        val cover = album.cover
                        GalleryAlbumCover(album, Modifier.matchParentSize(), 28.dp, style.secondaryText, grid = state, tileSize = coverSize) {
                            Symbol(MiuixIcons.Symbol.Image, null, Modifier.size(28.dp), tint = style.secondaryText)
                        }
                        Column(
                            Modifier.align(Alignment.BottomStart).fillMaxWidth().then(
                                if (cover == null) Modifier else Modifier.background(
                                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))),
                                ),
                            ).padding(start = 10.dp, top = 18.dp, end = 10.dp, bottom = 10.dp),
                        ) {
                            Text(album.name, color = if (cover == null) style.text else Color.White,
                                style = style.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val color = if (cover == null) style.secondaryText else Color.White.copy(alpha = 0.85f)
                            Row(
                                Modifier.semantics(mergeDescendants = true) {},
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Symbol(MiuixIcons.Symbol.Image, null, Modifier.size(14.dp), tint = color)
                                Text(album.images.size.toString(), color = color, style = style.caption)
                            }
                        }
                        if (contextAlbumId == album.id) {
                            Box(Modifier.matchParentSize().border(2.dp, style.primary, RoundedCornerShape(20.dp)))
                        }
                    }
                }
            }
        }
    }
}

internal class GalleryDuplicateSearch {
    var result by mutableStateOf<GalleryDuplicates?>(null)

    fun groups(photosById: Map<String, GalleryImage>) = result?.groups.orEmpty().mapNotNull { ids ->
        ids.mapNotNull(photosById::get).takeIf { it.size > 1 }
    }
}

@Composable
internal fun GalleryAlbumScreen(
    store: GalleryStore,
    album: GalleryAlbum,
    onBack: () -> Unit,
    toolbarBottomPadding: Dp,
    tileSize: IntSize,
    blurTop: Boolean,
    showBackground: Boolean = false,
    artworkBackdrop: Backdrop? = null,
    active: Boolean,
    duplicateSearch: GalleryDuplicateSearch?,
    onFindDuplicates: () -> Unit,
    authorizeAlbum: (GalleryAlbum, () -> Unit) -> Unit,
    authorizeOperation: (() -> Unit) -> Unit,
    canUseAlbum: () -> Boolean,
    authorizeReorder: suspend () -> Boolean,
    onEditAlbum: () -> Unit,
    onCropCover: (String?, Uri?) -> Unit,
    onOpen: (GalleryImage) -> Unit,
    onEditImage: (GalleryImage) -> Unit,
) {
    val style = LocalMeowraStyle.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val maskSensitiveContent = LocalGallerySettings.current.maskSensitiveContent
    val duplicates = duplicateSearch?.result
    LaunchedEffect(active, duplicateSearch) {
        if (active && duplicateSearch != null && duplicateSearch.result == null) {
            val result = store.findDuplicates(album.id)
            if (result == null) {
                Toast.makeText(context, R.string.gallery_duplicates_failed, Toast.LENGTH_SHORT).show()
                onBack()
            } else duplicateSearch.result = result
        }
    }
    var selecting by rememberSaveable(album.id) { mutableStateOf(false) }
    var selection by rememberSaveable(album.id) { mutableStateOf(emptyList<String>()) }
    var photoQuery by rememberSaveable(album.id) { mutableStateOf("") }
    var searchDialogOpen by rememberSaveable(album.id) { mutableStateOf(false) }
    var contextPhotoId by rememberSaveable(album.id) { mutableStateOf<String?>(null) }
    var confirmDeleteAlbum by remember(album.id) { mutableStateOf(false) }
    var coverAtSelectionStart by rememberSaveable(album.id) { mutableStateOf<String?>(null) }
    var coverPhotoId by rememberSaveable(album.id) { mutableStateOf<String?>(null) }
    var coverUri by rememberSaveable(album.id) { mutableStateOf<Uri?>(null) }
    val settingCover = coverAtSelectionStart == album.customCover?.id.orEmpty()
    val filtering = !settingCover && photoQuery.isNotEmpty()
    var confirmDelete by remember(album.id) { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var pendingMove by remember(album.id) { mutableStateOf<List<GalleryImage>?>(null) }
    var importing by remember { mutableStateOf(false) }
    var exportJob by remember(album.id) { mutableStateOf<Job?>(null) }
    val exportProgress = remember(album.id) { MutableStateFlow(0 to 0) }
    var importMenuOpen by remember { mutableStateOf(false) }
    var importMenuAnchor by remember { mutableStateOf(Rect.Zero) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf(Rect.Zero) }
    val glass = style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val contentBackdrop = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && (glass || blurTop)) {
        rememberLayerBackdrop(backgroundColor = if (showBackground) Color.Unspecified else style.background)
    } else null
    val controlsBackdrop = if (artworkBackdrop != null && contentBackdrop != null) {
        remember(artworkBackdrop, contentBackdrop) { LayeredBackdrop(artworkBackdrop, contentBackdrop) }
    } else contentBackdrop ?: artworkBackdrop
    val exportDirectory = rememberLauncherForActivityResult(OpenDocumentTree()) { directory ->
        if (directory != null && canUseAlbum()) scope.launch {
            if (exportJob != null) return@launch
            exportProgress.value = 0 to album.images.size
            exportJob = coroutineContext.job
            try {
                val exported = store.exportAlbumZip(album.id, directory) { completed, total ->
                    exportProgress.value = completed to total
                }
                Toast.makeText(context, if (exported) R.string.gallery_album_exported else R.string.gallery_album_export_failed, Toast.LENGTH_SHORT).show()
            } finally {
                exportJob = null
            }
        }
    }
    val menuLabels = buildList {
        add(R.string.gallery_edit_photo)
        add(R.string.gallery_find_duplicates)
        add(R.string.gallery_set_cover)
        if (album.images.isNotEmpty() && exportJob == null) add(R.string.gallery_album_export)
        add(R.string.gallery_image_delete)
    }
    val chooseMenuItem: (Int) -> Unit = { item ->
        menuOpen = false
        contextPhotoId = null
        when (menuLabels.getOrNull(item)) {
            R.string.gallery_edit_photo -> onEditAlbum()
            R.string.gallery_find_duplicates -> authorizeOperation(onFindDuplicates)
            R.string.gallery_set_cover -> {
                coverAtSelectionStart = album.customCover?.id.orEmpty()
                coverPhotoId = null
                coverUri = null
            }
            R.string.gallery_album_export -> {
                authorizeOperation {
                    runCatching { exportDirectory.launch(null) }.onFailure {
                        Toast.makeText(context, R.string.gallery_album_export_failed, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            R.string.gallery_image_delete -> authorizeOperation { confirmDeleteAlbum = true }
            else -> Unit
        }
    }
    val photosById by remember(album.images) { lazy { album.images.associateBy { it.id } } }
    val reorder = rememberGalleryGridReorder(
        gridState, album.images, key = { it.id },
        canMove = { from, to -> photosById[from]?.pinned == photosById[to]?.pinned },
    ) { ids ->
        if (!authorizeReorder()) return@rememberGalleryGridReorder false
        store.reorderImages(album.id, ids).also { saved ->
            if (!saved) Toast.makeText(context, R.string.gallery_image_action_failed, Toast.LENGTH_SHORT).show()
        }
    }
    val photoOrder = reorder.reorderedIds
    val photoGroups = remember(album.images, photoOrder, filtering, photoQuery, duplicateSearch, duplicates) {
        if (duplicateSearch != null) duplicateSearch.groups(photosById) else {
            val photos = photoOrder?.mapNotNull(photosById::get) ?: album.images
            listOf(if (filtering) photos.filter { it.name.contains(photoQuery, ignoreCase = true) } else photos)
        }
    }
    val photoCount = remember(photoGroups) { photoGroups.sumOf { it.size } }
    val visibleById = when {
        !selecting && contextPhotoId == null -> emptyMap()
        !filtering && duplicateSearch == null -> photosById
        else -> remember(photoGroups) { photoGroups.asSequence().flatten().associateBy { it.id } }
    }
    val selectedIds = remember(selection, visibleById) { selection.filterTo(mutableSetOf()) { it in visibleById } }
    val contextPhoto = if (selecting || settingCover) null else contextPhotoId?.let(visibleById::get)
    val pictureGlassMenu = if (glass) remember(contextPhoto?.id) { GalleryPictureGlassMenu() } else null
    val longPressPhoto: (String) -> Unit = { id ->
        if (active && !deleting) {
            if (selecting) {
                if (id !in selection) selection = selection + id
            } else contextPhotoId = id
        }
    }
    val closeActions = {
        selecting = false
        selection = emptyList()
        contextPhotoId = null
    }
    val closeCover = {
        coverAtSelectionStart = null
        coverPhotoId = null
        coverUri = null
    }
    LaunchedEffect(album.customCover?.id) {
        if (coverAtSelectionStart != null && !settingCover) closeCover()
    }
    BackHandler(active && pictureGlassMenu?.expanded != true && (selecting || settingCover || contextPhoto != null)) {
        if (settingCover) closeCover() else closeActions()
    }

    val coverPicker = rememberLauncherForActivityResult(PickVisualMedia()) { photo ->
        if (settingCover && photo != null && canUseAlbum()) {
            coverUri = photo
            coverPhotoId = null
            gridState.requestScrollToItem(0)
        }
    }

    val resources = LocalResources.current
    val duplicateCheck = rememberGalleryDuplicateCheck()
    val importMedia: (List<Uri>) -> Unit = { photos ->
        if (photos.isNotEmpty() && !importing && canUseAlbum()) {
            importing = true
            scope.launch {
                try {
                    val count = store.importMedia(album, photos, duplicateCheck)
                    if (count != photos.size) Toast.makeText(
                        context, resources.getString(R.string.gallery_import_result, count, photos.size), Toast.LENGTH_SHORT,
                    ).show()
                } finally {
                    importing = false
                }
            }
        }
    }
    val photoPicker = rememberLauncherForActivityResult(PickMultipleVisualMedia(), onResult = importMedia)
    val filePicker = rememberLauncherForActivityResult(OpenMultipleDocuments(), onResult = importMedia)
    val importLabels = listOf(R.string.gallery_import_from_photos, R.string.gallery_import_from_files)
    val chooseImport: (Int) -> Unit = { option ->
        importMenuOpen = false
        if (active && !importing) authorizeOperation {
            try {
                if (option == 0) photoPicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageAndVideo))
                else filePicker.launch(arrayOf("image/*", "video/*"))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, R.string.gallery_image_action_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val actionMenu: @Composable (Boolean, () -> Unit, List<Int>, (Int) -> Unit) -> Unit = { open, onDismiss, labels, onSelect ->
        if (style.appearance == Appearance.Material) {
            DropdownMenuPopup(open, onDismiss) {
                DropdownMenuGroup(MenuDefaults.groupShape(index = 0, count = 1), border = LocalMeowraStyle.current.postcard?.border) {
                    labels.forEachIndexed { position, label ->
                        DropdownMenuItem(
                            onClick = { onSelect(position) },
                            text = { Text(stringResource(label)) },
                            shape = MenuDefaults.itemShape(index = position, count = labels.size).shape,
                        )
                    }
                }
            }
        } else if (!glass) {
            WindowListPopup(show = open, onDismissRequest = onDismiss, alignment = PopupPositionProvider.Align.End) {
                MeowraListPopupColumn {
                    labels.forEachIndexed { position, label ->
                        DropdownImpl(stringResource(label), labels.size, false, position, onSelectedIndexChange = onSelect)
                    }
                }
            }
        }
    }
    val albumInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    Box(Modifier.fillMaxSize()) {
        val header: @Composable () -> Unit = {
            val subtitle = when {
                settingCover -> if (album.images.isNotEmpty()) stringResource(R.string.gallery_cover_choose_photo) else ""
                selecting -> stringResource(R.string.gallery_selected_count, selectedIds.size)
                importing && album.images.isNotEmpty() -> stringResource(R.string.gallery_importing)
                duplicateSearch != null && photoCount == 0 -> album.name
                duplicateSearch != null -> pluralStringResource(
                    R.plurals.gallery_duplicate_groups, photoGroups.size, photoGroups.size, photoCount,
                )
                else -> pluralStringResource(R.plurals.gallery_image_count, album.images.size, album.images.size)
            }
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val navigation: @Composable () -> Unit = {
                when {
                    settingCover -> GalleryIconButton(MiuixIcons.Symbol.Close1, android.R.string.cancel, closeCover)
                    selecting -> GalleryIconButton(MiuixIcons.Symbol.Close1, android.R.string.cancel, closeActions)
                    else -> GalleryIconButton(MiuixIcons.Symbol.ChevronBackward, R.string.navigate_back, onBack, mirrored = rtl)
                }
            }
            val headerActions: @Composable RowScope.() -> Unit = {
                if (!selecting && !settingCover && duplicateSearch == null) {
                    GalleryIconButton(MiuixIcons.Symbol.Search, R.string.gallery_search_images, {
                        searchDialogOpen = true
                    }, materialIcon = R.drawable.ic_material_search, highlighted = filtering)
                    Box(if (glass) Modifier.onGloballyPositioned { importMenuAnchor = it.boundsInWindow() } else Modifier) {
                        GalleryIconButton(MiuixIcons.Symbol.Import, R.string.gallery_import, {
                            importMenuOpen = true
                        }, enabled = active && !importing, materialIcon = R.drawable.ic_gallery_import)
                        actionMenu(importMenuOpen && active, { importMenuOpen = false }, importLabels, chooseImport)
                    }
                    Box(if (glass) Modifier.onGloballyPositioned { menuAnchor = it.boundsInWindow() } else Modifier) {
                        GalleryIconButton(MiuixIcons.Symbol.More, R.string.gallery_album_options, { menuOpen = true })
                        actionMenu(menuOpen, { menuOpen = false }, menuLabels, chooseMenuItem)
                    }
                }
            }
            GalleryDetailTopBar(
                when {
                    settingCover -> stringResource(R.string.gallery_set_cover)
                    duplicateSearch != null -> stringResource(R.string.gallery_duplicate_photos)
                    else -> album.name
                }, subtitle,
                navigationIcon = navigation, actions = headerActions,
                backdrop = if (blurTop) controlsBackdrop else artworkBackdrop, transparentContainer = showBackground || blurTop,
            )
            if (duplicates != null && duplicates.unreadable > 0) {
                Text(
                    pluralStringResource(R.plurals.gallery_duplicates_skipped, duplicates.unreadable, duplicates.unreadable),
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = style.secondaryText, style = style.body,
                )
            }
        }
        var headerHeight by remember { mutableIntStateOf(0) }
        val headerPadding = if (blurTop) with(LocalDensity.current) { headerHeight.toDp() } else 0.dp
        Column(
            Modifier.fillMaxSize()
                .then(if (contentBackdrop == null) Modifier else Modifier.layerBackdrop(contentBackdrop))
                .then(if (showBackground) Modifier else Modifier.background(style.background))
                .windowInsetsPadding(if (blurTop) albumInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom) else albumInsets),
        ) {
            if (!blurTop) header()
            if (photoCount == 0 && (!settingCover || coverUri == null)) {
                Box(Modifier.fillMaxWidth().weight(1f).padding(top = headerPadding), contentAlignment = Alignment.Center) {
                    if (duplicateSearch != null && duplicates == null) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (style.appearance == Appearance.Material) CircularWavyProgressIndicator() else MiuixProgressIndicator()
                            Text(stringResource(R.string.gallery_duplicates_scanning), color = style.secondaryText, style = style.body)
                        }
                    } else if (!settingCover) {
                        val message = when {
                            duplicates != null && duplicates.unreadable > 0 -> R.string.gallery_duplicates_incomplete
                            duplicates != null -> R.string.gallery_duplicates_none
                            importing && album.images.isEmpty() -> R.string.gallery_importing
                            filtering -> R.string.search_no_results
                            else -> R.string.gallery_album_empty
                        }
                        Text(stringResource(message), color = style.secondaryText, style = style.body)
                    }
                }
            } else {
                if (active && !deleting && reorder.draggedId == null && store.storageLocation != GalleryStorageLocation.Hidden) {
                    val entries = remember(photoGroups, duplicateSearch) {
                        if (duplicateSearch == null) photoGroups.single() else buildList<GalleryImage?> {
                            photoGroups.forEach { group ->
                                add(null)
                                addAll(group)
                            }
                        }
                    }
                    GalleryPhotoPrefetch(gridState, entries, if (settingCover && coverUri != null) 1 else 0, tileSize, photo = { it }) {
                        maskSensitiveContent && it?.sensitive == true
                    }
                }
                val gridPadding = PaddingValues(
                    start = 12.dp, end = 12.dp, top = headerPadding + 4.dp,
                    bottom = if (selecting || contextPhoto != null) maxOf(88.dp, toolbarBottomPadding + 64.dp) else 12.dp,
                )
                val photoBorder = if (style.appearance == Appearance.Material) Modifier.postcardBorder(RoundedCornerShape(6.dp))
                else Modifier.postcardBorder(6.dp)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    state = gridState,
                    cacheWindow = galleryCacheWindow,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                        .then(if (settingCover) Modifier.selectableGroup() else Modifier)
                        .galleryGridReorder(
                            reorder,
                            enabled = active && !deleting && !settingCover && !filtering && duplicateSearch == null && album.images.size > 1,
                            contentPadding = gridPadding,
                            onLongPress = longPressPhoto,
                            canDragImmediately = { if (selecting) it in selectedIds else it == contextPhotoId },
                        ),
                    contentPadding = gridPadding,
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (settingCover) coverUri?.let { uri ->
                        item(key = "imported-cover") {
                            val checked = coverPhotoId == null
                            GalleryPressCard(
                                Modifier.aspectRatio(1f).then(if (checked) Modifier else photoBorder)
                                    .semantics { selected = checked }, 6.dp,
                                onClick = { coverPhotoId = null },
                                onLongClick = null,
                                role = Role.RadioButton,
                            ) {
                                GalleryCoverPreview(uri, Modifier.matchParentSize())
                                if (checked) Box(Modifier.matchParentSize().border(3.dp, style.primary, RoundedCornerShape(6.dp)))
                                GallerySelectionMark(checked, Modifier.align(Alignment.TopEnd).padding(5.dp))
                            }
                        }
                    }
                    val photoCard: @Composable LazyGridItemScope.(GalleryImage) -> Unit = { photo ->
                        val checked = when {
                            settingCover -> photo.id == coverPhotoId
                            selecting -> photo.id in selectedIds
                            else -> photo.id == contextPhoto?.id
                        }
                        GalleryPressCard(
                            reorder.itemModifier(this, photo.id).aspectRatio(1f).then(if (checked) Modifier else photoBorder)
                                .then(if (selecting || settingCover || contextPhoto != null) Modifier.semantics { selected = checked } else Modifier),
                            6.dp,
                            onClick = {
                                if (active && !deleting) {
                                    val anchor = contextPhoto?.id?.takeIf { it != photo.id }
                                    when {
                                        settingCover -> coverPhotoId = photo.id
                                        selecting -> selection = if (photo.id in selection) selection - photo.id else selection + photo.id
                                        anchor != null -> {
                                            selection = listOf(anchor, photo.id)
                                            contextPhotoId = null
                                            selecting = true
                                        }
                                        else -> {
                                            contextPhotoId = null
                                            onOpen(photo)
                                        }
                                    }
                                }
                            },
                            onLongClick = if (settingCover) null else ({ longPressPhoto(photo.id) }),
                            role = if (settingCover) Role.RadioButton else Role.Button,
                        ) {
                            GalleryPhoto(
                                photo, Modifier.matchParentSize(), masked = maskSensitiveContent && photo.sensitive,
                                grid = gridState, tileSize = tileSize,
                            )
                            GalleryPhotoBadge(photo, Modifier.align(Alignment.BottomStart).padding(4.dp))
                            if (checked) {
                                Box(Modifier.matchParentSize().border(3.dp, style.primary, RoundedCornerShape(6.dp)))
                            }
                            if (selecting || settingCover) {
                                GallerySelectionMark(checked, Modifier.align(Alignment.TopEnd).padding(5.dp))
                            }
                        }
                    }
                    photoGroups.forEachIndexed { index, group ->
                        if (duplicateSearch != null) {
                            item(key = "group-${group.first().id}", span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    stringResource(R.string.gallery_duplicate_group, index + 1, group.size),
                                    Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
                                    color = style.secondaryText, style = style.body,
                                )
                            }
                        }
                        items(group, key = { it.id }, itemContent = photoCard)
                    }
                }
            }
            if (settingCover) {
                val selectedCover = coverPhotoId?.let { photosById[it] }
                val selectedUri = coverUri.takeIf { coverPhotoId == null }
                val canConfirm = selectedCover != null || selectedUri != null
                val confirm = { onCropCover(selectedCover?.id, selectedUri) }
                Row(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val importLabel = stringResource(R.string.gallery_cover_import)
                    val confirmLabel = stringResource(R.string.gallery_cover_confirm)
                    val launch = { authorizeOperation { coverPicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) } }
                    if (style.appearance == Appearance.Material) {
                        val shapes = ButtonDefaults.shapes(shape = CircleShape, pressedShape = CircleShape)
                        TextButton(launch, shapes, Modifier.weight(1f), border = style.postcard?.border) { Text(importLabel) }
                    } else {
                        MiuixTextButton(importLabel, launch, Modifier.weight(1f).postcardBorder(24.dp), cornerRadius = 24.dp)
                    }
                    MeowraButton(confirmLabel, confirm, Modifier.weight(1f), enabled = canConfirm)
                }
            }
        }
        if (blurTop) {
            Column(
                Modifier.fillMaxWidth().windowInsetsPadding(albumInsets.only(WindowInsetsSides.Horizontal))
                    .onSizeChanged { headerHeight = it.height }
                    .topBarBlur(controlsBackdrop, style.background),
            ) { header() }
        }
        GalleryToolbarTransition(
            selecting to contextPhoto,
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(albumInsets.only(WindowInsetsSides.Horizontal)),
            contentKey = { (multiSelect, photo) -> if (multiSelect) true else photo?.id },
        ) { (multiSelect, photo) ->
            if (multiSelect) {
                val enabled = active && selecting && selectedIds.isNotEmpty() && !deleting && pendingMove == null
                GalleryContextToolbar(Modifier.padding(bottom = toolbarBottomPadding), compact = true, backdrop = controlsBackdrop) {
                    GalleryImageAction(
                        GalleryPictureAction(MiuixIcons.Symbol.MoveFile, R.string.gallery_image_move) {
                            authorizeOperation {
                                pendingMove = photoGroups.asSequence().flatten().filter { it.id in selectedIds }.toList()
                            }
                        },
                        enabled && !importing,
                    )
                    GalleryImageAction(
                        GalleryPictureAction(MiuixIcons.Symbol.Delete, R.string.gallery_image_delete) {
                            authorizeOperation { confirmDelete = true }
                        },
                        enabled,
                    )
                }
            } else if (photo != null) {
                GalleryPictureActions(store, album.id, photo, onDeleted = {
                    if (contextPhotoId == photo.id) closeActions()
                }, onEdit = { onEditImage(photo) }, authorizeOperation = authorizeOperation, canUseAlbum = canUseAlbum) { actions, enabled ->
                    GalleryContextToolbar(Modifier.padding(bottom = toolbarBottomPadding), backdrop = controlsBackdrop) {
                        actions.forEach {
                            GalleryPictureToolbarAction(it, active && contextPhoto?.id == photo.id && enabled, pictureGlassMenu)
                        }
                    }
                }
            }
        }
        if (glass && controlsBackdrop != null && importMenuAnchor != Rect.Zero) {
            GlassPopup(
                importMenuOpen && active, { importMenuOpen = false }, importMenuAnchor, controlsBackdrop,
                modifier = Modifier.postcardBorder(GlassPopupDefaults.CornerRadius), visuals = meowraPopupVisuals(),
            ) {
                importLabels.forEachIndexed { position, label ->
                    GlassPopupItem(stringResource(label), enabled = importMenuOpen && active, onClick = { chooseImport(position) })
                }
            }
        }
        if (glass && controlsBackdrop != null && menuAnchor != Rect.Zero) {
            GlassPopup(
                menuOpen, { menuOpen = false }, menuAnchor, controlsBackdrop,
                modifier = Modifier.postcardBorder(GlassPopupDefaults.CornerRadius), visuals = meowraPopupVisuals(),
            ) {
                menuLabels.forEachIndexed { position, label ->
                    GlassPopupItem(stringResource(label), onClick = { chooseMenuItem(position) })
                }
            }
        }
        GalleryPictureGlassPopup(pictureGlassMenu, controlsBackdrop, active && contextPhoto != null)
    }

    if (active && searchDialogOpen) {
        val field = rememberTextFieldState(photoQuery)
        val applySearch: (String) -> Unit = { query ->
            if (query != photoQuery) {
                photoQuery = query
                contextPhotoId = null
                gridState.requestScrollToItem(0)
            }
            searchDialogOpen = false
        }
        val submit = { applySearch(field.text.toString().trim()) }
        MeowraActionDialog(
            title = stringResource(R.string.gallery_search_images),
            onDismiss = { searchDialogOpen = false },
            confirmLabel = stringResource(R.string.gallery_search_action),
            onConfirm = submit,
            extraActionLabel = if (filtering) stringResource(R.string.gallery_search_clear) else null,
            onExtraAction = { applySearch("") },
            bottomAligned = true,
        ) {
            MeowraTextField(
                field, stringResource(R.string.gallery_search_hint),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), onKeyboardAction = { submit() },
            )
        }
    }
    if (active) exportJob?.let { job ->
        GalleryExportProgressDialog(exportProgress) { job.cancel() }
    }
    if (active && confirmDeleteAlbum) {
        GalleryAlbumDeleteDialog(store, album, onDismiss = { confirmDeleteAlbum = false }, onDeleted = onBack,
            authorizeOperation = { action -> if (canUseAlbum()) action() },
        )
    }
    pendingMove?.let { images ->
        GalleryMoveDialog(
            store, album.id, images, authorizeAlbum, canUseAlbum,
            onDismiss = { pendingMove = null }, onMoved = closeActions,
        )
    }
    if (confirmDelete) {
        MeowraActionDialog(
            stringResource(R.string.gallery_delete_selected),
            onDismiss = { if (!deleting) confirmDelete = false },
            confirmLabel = stringResource(R.string.gallery_image_delete),
            canConfirm = selectedIds.isNotEmpty() && !deleting,
            destructive = true,
            onConfirm = {
                if (canUseAlbum()) {
                    deleting = true
                    scope.launch {
                        try {
                            if (store.deleteImages(album.id, selectedIds)) {
                                confirmDelete = false
                                closeActions()
                            } else Toast.makeText(context, R.string.gallery_image_action_failed, Toast.LENGTH_SHORT).show()
                        } finally {
                            deleting = false
                        }
                    }
                }
            },
        ) {
            Text(pluralStringResource(R.plurals.gallery_delete_selected_message, selectedIds.size, selectedIds.size),
                color = style.text, style = style.body)
        }
    }
}

@Composable
private fun GalleryCoverPreview(uri: Uri, modifier: Modifier) {
    val context = LocalContext.current
    val style = LocalMeowraStyle.current
    val bitmap by produceState<Bitmap?>(null, uri) {
        value = null
        value = withContext(Dispatchers.IO) {
            runCatching { decodeImageBitmap(context, uri, 384) }.getOrNull()
        }
    }
    val label = stringResource(R.string.gallery_cover_import)
    val photo = bitmap
    if (photo != null) {
        Image(photo.asImageBitmap(), label, modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier.background(style.surface), contentAlignment = Alignment.Center) {
            Symbol(MiuixIcons.Symbol.Image, label, Modifier.size(24.dp), tint = style.secondaryText)
        }
    }
}

@Composable
private fun GalleryAlbumDeleteDialog(
    store: GalleryStore,
    album: GalleryAlbum,
    onDismiss: () -> Unit,
    onDeleted: () -> Unit,
    authorizeOperation: (() -> Unit) -> Unit = { it() },
) {
    val context = LocalContext.current
    val style = LocalMeowraStyle.current
    val scope = rememberCoroutineScope()
    var busy by remember(album.id) { mutableStateOf(false) }
    MeowraActionDialog(
        stringResource(R.string.gallery_delete), { if (!busy) onDismiss() }, stringResource(R.string.gallery_delete),
        canConfirm = !busy,
        destructive = true,
        onConfirm = {
            authorizeOperation {
                busy = true
                scope.launch {
                    try {
                        if (store.deleteAlbum(album.id)) {
                            onDismiss()
                            onDeleted()
                        } else Toast.makeText(context, R.string.gallery_image_action_failed, Toast.LENGTH_SHORT).show()
                    } finally {
                        busy = false
                    }
                }
            }
        },
    ) {
        Text(stringResource(R.string.gallery_delete_message, album.name), color = style.text, style = style.body)
    }
}

@Composable
private fun GalleryPressCard(
    modifier: Modifier,
    radius: Dp,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    role: Role = Role.Button,
    content: @Composable BoxScope.() -> Unit,
) {
    val style = LocalMeowraStyle.current
    if (style.appearance == Appearance.Material) {
        Box(
            modifier.clip(RoundedCornerShape(radius)).background(style.surface).combinedClickable(
                role = role, onLongClick = onLongClick, onClick = onClick,
            ),
            content = content,
        )
    } else {
        MiuixCard(
            modifier.then(if (role == Role.Button) Modifier else Modifier.semantics { this.role = role }),
            cornerRadius = radius, insideMargin = PaddingValues(0.dp),
            colors = CardDefaults.defaultColors(color = style.surface), pressFeedbackType = PressFeedbackType.Sink,
            onClick = onClick, onLongPress = onLongClick,
        ) {
            Box(Modifier.fillMaxSize(), content = content)
        }
    }
}

@Composable
internal fun GalleryAlbumContextToolbar(
    store: GalleryStore,
    album: GalleryAlbum,
    active: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    authorizeOperation: (() -> Unit) -> Unit,
    modifier: Modifier,
    backdrop: Backdrop? = null,
) {
    var confirmDelete by remember(album.id) { mutableStateOf(false) }
    GalleryContextToolbar(modifier, compact = true, backdrop = backdrop) {
        GalleryImageAction(GalleryPictureAction(MiuixIcons.Symbol.Edit, R.string.gallery_edit_photo, onClick = onEdit), active)
        GalleryImageAction(GalleryPictureAction(MiuixIcons.Symbol.Delete, R.string.gallery_image_delete) { confirmDelete = true }, active)
    }
    if (active && confirmDelete) {
        GalleryAlbumDeleteDialog(store, album, onDismiss = { confirmDelete = false }, onDeleted = onDismiss,
            authorizeOperation = { action -> authorizeOperation { if (confirmDelete) action() } },
        )
    }
}

@Composable
internal fun <T> GalleryToolbarTransition(
    target: T,
    modifier: Modifier,
    contentKey: (T) -> Any?,
    content: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = target, modifier = modifier, contentAlignment = Alignment.BottomCenter, contentKey = contentKey,
        transitionSpec = {
            ((fadeIn(tween(170, delayMillis = 45)) + slideInVertically(tween(215)) { it / 5 }) togetherWith
                (fadeOut(tween(125)) + slideOutVertically(tween(160)) { it / 5 })).using(null)
        },
    ) { content(it) }
}

@Composable
internal fun GalleryContextToolbar(
    modifier: Modifier,
    compact: Boolean = false,
    backdrop: Backdrop? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val style = LocalMeowraStyle.current
    val bar = modifier.padding(horizontal = 12.dp).widthIn(max = if (compact) 328.dp else 480.dp)
        .fillMaxWidth(if (compact) 0.76f else 1f).postcardBorder()
    when (style.appearance) {
        Appearance.Material -> HorizontalFloatingToolbar(
            expanded = true, modifier = bar.heightIn(min = 64.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp), content = content,
        )
        else -> {
            val row: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically, content = content)
            }
            if (style.appearance == Appearance.MiuixGlass &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            ) {
                GlassFloatingToolbar(
                    bar, backdrop = backdrop, outSidePadding = PaddingValues(0.dp),
                    material = GlassFloatingToolbarDefaults.material().withPostcardTint(style.postcard?.photoCard),
                    style = GlassDefaults.style(style.background.luminance() < 0.5f), shadow = Os4ControlShadow, content = row,
                )
            } else {
                MiuixFloatingToolbar(bar, outSidePadding = PaddingValues(0.dp), content = row)
            }
        }
    }
}

@Composable
internal fun GallerySelectionMark(selected: Boolean, modifier: Modifier = Modifier) {
    val style = LocalMeowraStyle.current
    val postcard = style.postcard
    if (style.appearance == Appearance.Material) {
        Checkbox(
            checked = selected, onCheckedChange = null, modifier = modifier.size(24.dp),
            colors = if (postcard == null) CheckboxDefaults.colors() else CheckboxDefaults.colors(
                checkedColor = postcard.action, checkmarkColor = postcard.onAction, uncheckedColor = postcard.accent,
            ),
        )
    } else {
        MiuixCheckbox(
            state = if (selected) ToggleableState.On else ToggleableState.Off,
            onClick = null, modifier = modifier,
            colors = if (postcard == null) MiuixCheckboxDefaults.checkboxColors() else MiuixCheckboxDefaults.checkboxColors(
                checkedBackgroundColor = postcard.action, checkedForegroundColor = postcard.onAction,
            ),
        )
    }
}

@Composable
internal fun GalleryIconButton(
    icon: VariableSymbol,
    label: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
    mirrored: Boolean = false,
    materialIcon: Int? = null,
    highlighted: Boolean = false,
) {
    val style = LocalMeowraStyle.current
    val description = stringResource(label)
    MeowraIconButton(onClick, enabled = enabled, highlighted = highlighted) {
        if (style.appearance == Appearance.Material && materialIcon != null) {
            Icon(
                painterResource(materialIcon), description,
                tint = if (highlighted && enabled && style.postcard == null) style.primary else androidx.compose.material3.LocalContentColor.current,
            )
        } else {
            Symbol(
                icon, description, Modifier.size(22.dp).graphicsLayer { if (mirrored) scaleX = -1f },
                tint = when {
                    !enabled -> style.secondaryText.copy(alpha = 0.5f)
                    highlighted -> style.postcard?.onAction ?: style.primary
                    else -> style.text
                },
            )
        }
    }
}
