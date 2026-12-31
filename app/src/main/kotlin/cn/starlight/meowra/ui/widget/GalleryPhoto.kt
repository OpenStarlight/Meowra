package cn.starlight.meowra.ui.widget

import android.graphics.Bitmap
import android.text.format.DateUtils
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.starlight.meowra.R
import cn.starlight.meowra.gallery.GalleryAlbum
import cn.starlight.meowra.gallery.GalleryImage
import cn.starlight.meowra.gallery.LocalGallerySettings
import cn.starlight.meowra.gallery.LocalUnlockedPrivateAlbumIds
import cn.starlight.meowra.gallery.media.GalleryBitmapKey
import cn.starlight.meowra.gallery.media.prefetchGalleryPhotos
import cn.starlight.meowra.gallery.media.previewKey
import cn.starlight.meowra.gallery.media.prioritizeGalleryViewer
import cn.starlight.meowra.ui.LocalMeowraStyle
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.yield
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Pin
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.symbol.Symbol

@Composable
internal fun <T> GalleryPhotoPrefetch(
    grid: LazyGridState,
    entries: List<T>,
    offset: Int = 0,
    tileSize: IntSize? = null,
    photo: (T) -> GalleryImage?,
    masked: (T) -> Boolean,
) {
    LaunchedEffect(grid, entries, offset, tileSize, photo, masked) {
        prefetchGalleryPhotos(entries, tileSize, photo, masked, snapshotFlow {
            val items = grid.layoutInfo.visibleItemsInfo
            val range = if (items.isEmpty()) IntRange.EMPTY else (items.first().index - offset)..(items.last().index - offset)
            Triple(range, grid.lastScrolledBackward, grid.isScrollInProgress)
        })
    }
}

@Composable
internal fun GalleryAlbumCover(
    album: GalleryAlbum,
    modifier: Modifier,
    lockSize: Dp,
    lockTint: Color,
    grid: LazyGridState? = null,
    tileSize: IntSize? = null,
    emptyContent: @Composable () -> Unit,
) {
    val locked = album.isPrivate && album.id !in LocalUnlockedPrivateAlbumIds.current
    val cover = album.cover
    Box(modifier, contentAlignment = Alignment.Center) {
        if (cover != null) {
            GalleryPhoto(
                cover, Modifier.matchParentSize(),
                masked = locked || (LocalGallerySettings.current.maskSensitiveContent && album.sensitive),
                contentDescription = cover.name.takeUnless { locked },
                grid = grid, coverAlbumId = album.id, tileSize = tileSize,
            )
        } else if (!locked) {
            emptyContent()
        }
        if (locked) {
            Box(
                if (cover != null) Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(6.dp) else Modifier,
                contentAlignment = Alignment.Center,
            ) {
                Symbol(
                    MiuixIcons.Symbol.Lock, stringResource(R.string.gallery_album_private), Modifier.size(lockSize),
                    tint = if (cover != null) Color.White else lockTint,
                )
            }
        }
    }
}

@Composable
internal fun GalleryPhoto(
    image: GalleryImage,
    modifier: Modifier = Modifier,
    masked: Boolean = false,
    contentDescription: String? = image.name,
    grid: LazyGridState? = null,
    coverAlbumId: String? = null,
    tileSize: IntSize? = null,
) {
    val key = remember(image.file, image.encrypted, masked, tileSize) { image.previewKey(masked, tileSize) }
    val cached = remember(key) { key.cached }
    val small = remember(key) { if (cached == null) key.smallPreview else null }
    var bitmap by remember(key) { mutableStateOf(cached) }
    var opacity by remember(key) { mutableFloatStateOf(if (cached == null) 0f else 1f) }
    var failed by remember(key) { mutableStateOf(false) }
    // 退出网格保留区时刷新缓存顺序，避免预取挤掉刚看过的图片
    DisposableEffect(key) {
        onDispose {
            bitmap?.let(key::retain)
        }
    }
    if (cached == null) {
        val itemId = coverAlbumId ?: image.id
        LaunchedEffect(key, grid, itemId) {
            val visible = { grid == null || grid.layoutInfo.visibleItemsInfo.any { it.key == itemId } }
            if (small != null && grid != null && key.width > 96 && key.needsOriginal) {
                snapshotFlow { !grid.isScrollInProgress && visible() }.first { it }
            }
            bitmap = key.load(image, visible)
            failed = bitmap == null && small == null
            if (bitmap != null) {
                animate(0f, 1f, animationSpec = tween(150, easing = LinearOutSlowInEasing)) { value, _ -> opacity = value }
            }
        }
    }
    if (failed) {
        val style = LocalMeowraStyle.current
        Box(modifier.background(style.surface), contentAlignment = Alignment.Center) {
            val icon = if (coverAlbumId == null && image.isVideo) R.drawable.ic_gallery_play_circle else R.drawable.ic_background_image
            Icon(painterResource(icon), contentDescription, Modifier.size(24.dp), tint = style.secondaryText)
        }
        return
    }
    val display = if (masked) modifier.blur(14.dp) else modifier
    val description = if (contentDescription == null) Modifier else Modifier.semantics {
        this.contentDescription = contentDescription
        role = Role.Image
    }
    // 到图只更新绘制，不重新组合或测量卡片
    Spacer(display.then(description).drawWithCache {
        val full = bitmap?.asImageBitmap()
        val preview = small?.asImageBitmap()
        val photo = full ?: preview ?: return@drawWithCache onDrawBehind {}
        val scale = maxOf(size.width / photo.width, size.height / photo.height)
        val target = IntSize((photo.width * scale).roundToInt(), (photo.height * scale).roundToInt())
        val offset = IntOffset(((size.width - target.width) / 2).roundToInt(), ((size.height - target.height) / 2).roundToInt())
        onDrawBehind {
            clipRect {
                val alpha = opacity
                if (preview != null && alpha < 1f) drawImage(preview, dstOffset = offset, dstSize = target)
                if (full != null) drawImage(full, dstOffset = offset, dstSize = target, alpha = alpha)
            }
        }
    })
}

@Composable
internal fun rememberGalleryBitmap(
    image: GalleryImage,
    viewport: IntSize,
    foreground: Boolean,
    zoomed: Boolean = false,
): Bitmap? {
    val key = remember(image.file, image.encrypted, viewport) {
        GalleryBitmapKey(image.file.absoluteFile, image.encrypted, viewport.width, viewport.height, fitWidth = true)
    }
    val current by rememberUpdatedState(foreground)
    var loaded by remember(key.file, key.encrypted) { mutableStateOf(key.cached?.let { key to it }) }
    val bitmap = loaded?.second
    if (viewport.width <= 0 || viewport.height <= 0) return bitmap
    if (loaded?.first != key) {
        LaunchedEffect(key) {
            if (!current) yield()
            key.load(image) { current }?.let { loaded = key to it }
        }
    }
    // 相邻页变成当前页时，原有请求不会重新入队
    if (foreground) LaunchedEffect(key) { prioritizeGalleryViewer() }
    if (!zoomed) return bitmap
    val longest = maxOf(3072, viewport.width, viewport.height)
    // 两边都小于视口时已经是原尺寸，放大时也不换成更小的位图
    if (bitmap != null && loaded?.first == key && (maxOf(bitmap.width, bitmap.height) >= longest ||
            bitmap.width < viewport.width && bitmap.height < viewport.height)) return bitmap
    val zoomKey = remember(key, longest) { GalleryBitmapKey(key.file, key.encrypted, longest, longest) }
    var zoomBitmap by remember(zoomKey) { mutableStateOf(zoomKey.cached) }
    if (zoomBitmap == null) LaunchedEffect(zoomKey) {
        zoomBitmap = zoomKey.load(image) { current }
    }
    return zoomBitmap ?: bitmap
}

@Composable
private fun GalleryVideoBadge(image: GalleryImage, showDuration: Boolean) {
    Row(
        Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_gallery_play_circle), stringResource(R.string.gallery_video),
            Modifier.weight(1f, fill = false).size(13.dp), tint = Color.White,
        )
        if (!showDuration) return@Row
        val duration = if (image.durationMillis > 0L) remember(image.durationMillis) {
            DateUtils.formatElapsedTime((image.durationMillis / 1000).coerceAtLeast(1))
        } else stringResource(R.string.gallery_video_time_unknown)
        Text(
            duration, Modifier.weight(duration.length * 0.5f, fill = false).padding(end = 1.dp),
            color = Color.White, style = LocalMeowraStyle.current.caption, letterSpacing = 0.sp, lineHeight = 12.sp,
            autoSize = TextAutoSize.StepBased(3.sp, 10.sp, 0.5.sp), maxLines = 1,
        )
    }
}

@Composable
internal fun GalleryPhotoBadge(image: GalleryImage, modifier: Modifier = Modifier) {
    if (!image.sensitive && !image.pinned && !image.isVideo) return
    Row(
        modifier, horizontalArrangement = Arrangement.spacedBy(if (image.isVideo) 2.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (image.sensitive) {
            Box(Modifier.size(19.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
                Symbol(MiuixIcons.Symbol.Prohibit, stringResource(R.string.gallery_image_sensitive), Modifier.size(12.dp), tint = Color.White)
            }
        }
        if (image.pinned) {
            Box(Modifier.size(19.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
                Symbol(MiuixIcons.Symbol.Pin, stringResource(R.string.gallery_image_pinned), Modifier.size(12.dp), tint = Color.White)
            }
        }
        if (image.isVideo) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                GalleryVideoBadge(image, showDuration = !(image.sensitive && image.pinned))
            }
        }
    }
}
