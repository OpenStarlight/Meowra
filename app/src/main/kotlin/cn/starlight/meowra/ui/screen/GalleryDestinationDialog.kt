@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package cn.starlight.meowra.ui.screen

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.gallery.GalleryAlbum
import cn.starlight.meowra.gallery.GalleryImage
import cn.starlight.meowra.gallery.GalleryStore
import cn.starlight.meowra.gallery.LocalGallerySettings
import cn.starlight.meowra.gallery.duplicate.GalleryDuplicateCheck
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.widget.GalleryAlbumCover
import cn.starlight.meowra.ui.widget.MeowraActionDialog
import cn.starlight.meowra.ui.widget.postcardBorder
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.utils.PressFeedbackType

@Composable
internal fun rememberGalleryDuplicateCheck(moving: Boolean = false): GalleryDuplicateCheck? {
    val check = remember { GalleryDuplicateCheck() }
    check.pending?.let { GalleryDuplicateDialog(it, moving) }
    return if (LocalGallerySettings.current.checkDuplicatesOnSave) check else null
}

@Composable
internal fun GalleryDuplicateDialog(request: GalleryDuplicateCheck.Request, moving: Boolean = false) {
    val style = LocalMeowraStyle.current
    val batch = request.total > 1
    MeowraActionDialog(
        title = stringResource(R.string.gallery_duplicate_save_title),
        onDismiss = { request.keepDuplicates.cancel() },
        confirmLabel = stringResource(when {
            batch && moving -> R.string.gallery_duplicate_move_all
            batch -> R.string.gallery_duplicate_import_all
            moving -> R.string.gallery_duplicate_move_anyway
            else -> R.string.gallery_duplicate_save_anyway
        }),
        onConfirm = { request.keepDuplicates.complete(true) },
        extraActionLabel = if (request.duplicates < request.total) stringResource(R.string.gallery_duplicate_skip) else null,
        onExtraAction = { request.keepDuplicates.complete(false) },
    ) {
        val message = when {
            batch -> pluralStringResource(
                if (moving) R.plurals.gallery_duplicate_move_batch_message else R.plurals.gallery_duplicate_import_message,
                request.duplicates, request.duplicates,
            )
            moving -> stringResource(R.string.gallery_duplicate_move_message)
            else -> stringResource(R.string.gallery_duplicate_save_message)
        }
        Text(message, color = style.text, style = style.body)
    }
}

@Composable
internal fun GalleryMoveDialog(
    store: GalleryStore,
    albumId: String,
    images: List<GalleryImage>,
    authorizeAlbum: (GalleryAlbum, () -> Unit) -> Unit,
    canUseAlbum: () -> Boolean,
    onDismiss: () -> Unit,
    onMoved: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var destinationId by rememberSaveable(albumId) { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf(false) }
    val check = rememberGalleryDuplicateCheck(moving = true)
    if (check?.pending == null) GalleryDestinationDialog(
        store = store,
        authorizeAlbum = authorizeAlbum,
        selectedId = destinationId,
        onSelectionChange = { destinationId = it },
        onDismiss = { if (!moving) onDismiss() },
        excludedAlbumId = albumId,
        confirmLabel = if (moving) R.string.gallery_images_moving else R.string.gallery_image_move,
        enabled = !moving,
        onSelect = { album ->
            if (moving || !canUseAlbum()) return@GalleryDestinationDialog
            moving = true
            scope.launch {
                try {
                    val result = store.moveImages(albumId, images, album, check)
                    if (result == null) {
                        Toast.makeText(context, R.string.gallery_image_action_failed, Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    val message = when {
                        result.cleanupPending -> context.getString(R.string.gallery_album_cleanup_pending)
                        result.skipped > 0 -> context.getString(
                            R.string.gallery_images_move_partial, result.transferred, images.size, album.name,
                        )
                        images.size > 1 -> context.getString(R.string.gallery_images_moved, result.transferred, album.name)
                        else -> context.getString(R.string.gallery_image_moved, album.name)
                    }
                    Toast.makeText(context, message, if (result.cleanupPending) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
                    onDismiss()
                    onMoved()
                } finally {
                    moving = false
                }
            }
        },
    )
}

@Composable
internal fun GalleryDestinationDialog(
    store: GalleryStore,
    authorizeAlbum: (GalleryAlbum, () -> Unit) -> Unit,
    selectedId: String?,
    onSelectionChange: (String) -> Unit,
    onDismiss: () -> Unit,
    excludedAlbumId: String? = null,
    confirmLabel: Int = R.string.gallery_image_save_to_album,
    enabled: Boolean = true,
    bottomAligned: Boolean = false,
    onCreateAlbum: (() -> Unit)? = null,
    onSelect: (GalleryAlbum) -> Unit,
) {
    val albums = store.albums.filterNot { it.id == excludedAlbumId }
    val loaded = store.loaded
    val selected = albums.firstOrNull { it.id == selectedId } ?: albums.singleOrNull()
    val confirmableAlbumId by rememberUpdatedState(selected?.id?.takeIf { enabled && loaded })
    val currentOnSelect by rememberUpdatedState(onSelect)
    val dialogOpen = remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        dialogOpen.value = true
        onDispose { dialogOpen.value = false }
    }
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    val glass = style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    MeowraActionDialog(
        title = stringResource(R.string.gallery_choose_album),
        onDismiss = onDismiss,
        bottomAligned = bottomAligned,
        confirmLabel = stringResource(confirmLabel),
        canConfirm = enabled && loaded && selected != null,
        onConfirm = {
            if (enabled && loaded && selected != null) {
                authorizeAlbum(selected) {
                    if (dialogOpen.value && confirmableAlbumId == selected.id) {
                        store.albums.firstOrNull { it.id == selected.id && it.isPrivate == selected.isPrivate }?.let(currentOnSelect)
                    }
                }
            }
        },
        extraActionLabel = if (loaded && onCreateAlbum != null) stringResource(R.string.gallery_create) else null,
        onExtraAction = onCreateAlbum ?: {},
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!loaded || albums.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(54.dp).postcardBorder().background(style.primary.copy(alpha = 0.12f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_nav_gallery), null, Modifier.size(24.dp), tint = style.primary)
                    }
                    if (loaded) {
                        val emptyLabel = stringResource(if (excludedAlbumId == null) R.string.gallery_empty else R.string.gallery_no_other_albums)
                        if (material) Text(emptyLabel, color = style.secondaryText, style = style.body)
                        else MiuixText(emptyLabel, color = style.secondaryText, style = style.body)
                    }
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 248.dp).selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(albums, key = { _, album -> album.id }) { index, album ->
                        val checked = selected?.id == album.id
                        val count = pluralStringResource(R.plurals.gallery_image_count, album.images.size, album.images.size)
                        val onClick: () -> Unit = { if (enabled) onSelectionChange(album.id) }
                        val image: @Composable () -> Unit = {
                            val thumbnail = Modifier.size(46.dp).postcardBorder(RoundedCornerShape(9.dp)).clip(RoundedCornerShape(9.dp)).then(
                                if (album.cover == null) Modifier.background(style.primary.copy(alpha = 0.1f)) else Modifier,
                            )
                            GalleryAlbumCover(album, thumbnail, 20.dp, style.primary) {
                                Icon(painterResource(R.drawable.ic_nav_gallery), null, Modifier.size(20.dp), tint = style.primary)
                            }
                        }
                        val selection: @Composable () -> Unit = {
                            Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                                if (checked) Icon(painterResource(R.drawable.ic_material_check), null, tint = style.primary)
                            }
                        }
                        val padding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                        val postcard = style.postcard
                        if (material) {
                            val shapes = ListItemDefaults.segmentedShapes(index, albums.size)
                            SegmentedListItem(
                                selected = checked, onClick = onClick, shapes = shapes,
                                modifier = Modifier.postcardBorder(if (checked) shapes.selectedShape else shapes.shape),
                                colors = if (postcard == null) ListItemDefaults.segmentedColors() else ListItemDefaults.segmentedColors(
                                    containerColor = postcard.deviceCard, selectedContainerColor = postcard.photoCard,
                                ),
                                leadingContent = image, trailingContent = selection,
                                supportingContent = { Text(count, color = style.secondaryText, style = style.caption) },
                                contentPadding = padding,
                            ) {
                                Text(album.name, color = style.text, style = style.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        } else {
                            val content: @Composable () -> Unit = {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    image()
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        MiuixText(album.name, color = style.text, style = style.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        MiuixText(count, color = style.secondaryText, style = style.caption)
                                    }
                                    selection()
                                }
                            }
                            val fill = if (checked) postcard?.photoCard ?: style.primary.copy(alpha = 0.13f) else postcard?.deviceCard ?: style.surface
                            if (glass) {
                                GlassCard(
                                    modifier = Modifier.fillMaxWidth().postcardBorder(14.dp).semantics {
                                        role = Role.RadioButton
                                        this.selected = checked
                                    },
                                    cornerRadius = 14.dp, insideMargin = padding,
                                    colors = if (checked || postcard != null) GlassCardDefaults.colors(color = fill) else GlassCardDefaults.colors(),
                                    pressFeedbackType = PressFeedbackType.Sink, onClick = onClick,
                                ) { content() }
                            } else {
                                val shape = RoundedCornerShape(14.dp)
                                Box(
                                    Modifier.fillMaxWidth().postcardBorder(shape).clip(shape).background(fill)
                                        .selectable(checked, role = Role.RadioButton, onClick = onClick)
                                        .padding(padding),
                                ) { content() }
                            }
                        }
                    }
                }
            }
        }
    }
}
