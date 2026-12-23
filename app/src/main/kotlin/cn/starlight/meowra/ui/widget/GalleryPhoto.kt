package cn.starlight.meowra.ui.widget

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.GalleryAlbum
import cn.starlight.meowra.ui.GalleryImage
import cn.starlight.meowra.ui.LocalGallerySettings
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.util.gallery.RootGalleryFiles
import cn.starlight.meowra.util.decodeImageBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Pin
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.symbol.Symbol
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

internal val LocalUnlockedPrivateAlbumIds = compositionLocalOf<Set<String>> { emptySet() }

private data class GalleryBitmapKey(val file: File, val encrypted: Boolean, val width: Int, val height: Int? = null, val fitWidth: Boolean = false)

private class GalleryDecodeQueue(var available: Int) {
    class Request {
        val ready = CompletableDeferred<Unit>()
        val lock = Mutex()
        var visible: (() -> Boolean)? = null
        var users = 0
    }

    val requests = linkedMapOf<GalleryBitmapKey, Request>()
}

private val galleryPreviewQueue = GalleryDecodeQueue(4)
private val galleryProtectedQueue = GalleryDecodeQueue(2)
private val galleryViewerQueue = GalleryDecodeQueue(2)
private val galleryRestoreQueue = GalleryDecodeQueue(2)

private val gallerySmallPreviews = object : LruCache<GalleryBitmapKey, Bitmap>(
    (Runtime.getRuntime().maxMemory() / 64).coerceIn(1024L * 1024, 6L * 1024 * 1024).toInt(),
) {
    override fun sizeOf(key: GalleryBitmapKey, value: Bitmap) = value.allocationByteCount
}

private val galleryPackedPreviews = object : LruCache<GalleryBitmapKey, ByteArray>(
    (Runtime.getRuntime().maxMemory() / 16).coerceIn(4L * 1024 * 1024, 24L * 1024 * 1024).toInt(),
) {
    override fun sizeOf(key: GalleryBitmapKey, value: ByteArray) = value.size
}

// 只压缩从原图生成的缩略图，回滑复用时不反复转码
private val galleryPreviewEncoder = Channel<Pair<GalleryBitmapKey, WeakReference<Bitmap>>>(64, BufferOverflow.DROP_OLDEST).apply {
    CoroutineScope(Dispatchers.Default).launch {
        for ((key, reference) in this@apply) {
            val photo = reference.get() ?: continue
            runCatching {
                if (gallerySmallPreviews.get(key) == null) {
                    val scale = 96f / maxOf(photo.width, photo.height)
                    val small = if (scale >= 1f) photo else Bitmap.createScaledBitmap(
                        photo, (photo.width * scale).roundToInt().coerceAtLeast(1),
                        (photo.height * scale).roundToInt().coerceAtLeast(1), true,
                    )
                    gallerySmallPreviews.put(key, small)
                }
                if (galleryPackedPreviews.get(key) != null) return@runCatching
                val format = if (photo.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                val bytes = ByteArrayOutputStream(32 * 1024)
                if (photo.compress(format, 95, bytes)) galleryPackedPreviews.put(key, bytes.toByteArray())
            }
        }
    }
}

private class GalleryBitmapCache(capacity: Int) : LruCache<GalleryBitmapKey, Bitmap>(capacity) {
    override fun sizeOf(key: GalleryBitmapKey, value: Bitmap) = value.allocationByteCount

    // 请求只在主线程排队，空出名额时按当前可见范围重新挑选
    suspend fun load(image: GalleryImage, key: GalleryBitmapKey, visible: (() -> Boolean)? = null): Bitmap? {
        get(key)?.let { return it }
        if (key.height == null && key.width <= 96) gallerySmallPreviews.get(key)?.let { return it }
        val packed = if (key.height == null) galleryPackedPreviews.get(key) else null
        val queue = when {
            key.height != null -> galleryViewerQueue
            packed != null -> galleryRestoreQueue
            key.encrypted || RootGalleryFiles.contains(key.file) -> galleryProtectedQueue
            else -> galleryPreviewQueue
        }
        val request = queue.requests.getOrPut(key) {
            GalleryDecodeQueue.Request().apply {
                if (queue.available > 0) {
                    queue.available--
                    ready.complete(Unit)
                }
            }
        }
        request.users++
        if (visible != null) request.visible = visible
        try {
            request.ready.await()
            return request.lock.withLock {
                get(key) ?: withContext(Dispatchers.IO) {
                    val bytes = packed ?: if (key.height == null) galleryPackedPreviews.get(key) else null
                    val restored = bytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
                    if (bytes != null && restored == null) galleryPackedPreviews.remove(key)
                    val photo = restored ?: runCatching {
                        decodeImageBitmap(image, key.width, fitHeight = key.height, fitWidth = key.fitWidth)
                    }.getOrNull() ?: return@withContext null
                    photo.prepareToDraw()
                    if (photo.allocationByteCount <= maxSize()) put(key, photo)
                    if (key.height == null && restored == null) {
                        if (key.width <= 96) gallerySmallPreviews.put(key, photo)
                        else galleryPreviewEncoder.trySend(key to WeakReference(photo))
                    }
                    photo
                }
            }
        } finally {
            if (--request.users == 0) {
                queue.requests.remove(key)
                if (request.ready.isCompleted) {
                    val next = queue.requests.values.firstOrNull { !it.ready.isCompleted && it.visible?.invoke() == true }
                        ?: queue.requests.values.firstOrNull { !it.ready.isCompleted && it.visible != null }
                        ?: queue.requests.values.firstOrNull { !it.ready.isCompleted }
                    if (next == null) queue.available++ else next.ready.complete(Unit)
                }
            }
        }
    }
}

private val galleryCacheBytes = Runtime.getRuntime().maxMemory() / 10
private val galleryPreviewCache = GalleryBitmapCache(galleryCacheBytes.coerceIn(6L * 1024 * 1024, 32L * 1024 * 1024).toInt())
private val galleryViewerCache = GalleryBitmapCache(galleryCacheBytes.coerceIn(4L * 1024 * 1024, 40L * 1024 * 1024).toInt())

private const val previewSize = 384

private fun GalleryImage.previewKey(masked: Boolean) = GalleryBitmapKey(file.absoluteFile, encrypted, if (masked) 12 else previewSize)

internal fun CoroutineScope.preloadGalleryPhoto(image: GalleryImage, masked: Boolean) {
    val key = image.previewKey(masked)
    if (galleryPreviewCache.get(key) != null) return
    if (gallerySmallPreviews.get(key) != null && galleryPackedPreviews.get(key) == null) return
    launch { galleryPreviewCache.load(image, key) }
}

@Composable
internal fun GalleryPhotoPrefetch(
    grid: LazyGridState,
    photos: List<GalleryImage?>,
    offset: Int,
    maskSensitive: Boolean,
) {
    LaunchedEffect(grid, photos, offset, maskSensitive) {
        // 按方形 ARGB 缩略图估算，给刚看过的图片留出三分之一缓存
        val limit = galleryPreviewCache.maxSize() * 2 / 3 / (previewSize * previewSize * 4)
        val slots = Semaphore(if (photos.firstOrNull { it != null }?.encrypted == true) 1 else 2)
        val pending = mutableMapOf<Int, Job?>()
        snapshotFlow {
            val items = grid.layoutInfo.visibleItemsInfo
            if (items.isEmpty()) return@snapshotFlow IntRange.EMPTY to IntRange.EMPTY
            val first = items.first().index - offset
            val last = items.last().index - offset
            val count = minOf(limit, items.size * 2)
            if (grid.lastScrolledBackward && first > 0) {
                val start = maxOf(0, first - count)
                (start..last) to (first - 1 downTo start)
            } else {
                val end = minOf(photos.lastIndex, last + count)
                (first..end) to (last + 1..end)
            }
        }.collect { (window, ahead) ->
            // 保留重叠区域的请求，快速划过或换向时取消远处的预读
            pending.entries.removeAll { (index, job) ->
                if (index in window) false else {
                    job?.cancel()
                    true
                }
            }
            for (index in ahead) {
                if (index in pending) continue
                val photo = photos.getOrNull(index) ?: continue
                val key = photo.previewKey(maskSensitive && photo.sensitive)
                pending[index] = if (galleryPreviewCache.get(key) != null || gallerySmallPreviews.get(key) != null ||
                    galleryPackedPreviews.get(key) != null
                ) null else launch {
                    slots.withPermit {
                        if (gallerySmallPreviews.get(key) == null && galleryPackedPreviews.get(key) == null) {
                            galleryPreviewCache.load(photo, key)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GalleryAlbumCover(
    album: GalleryAlbum,
    modifier: Modifier,
    lockSize: Dp,
    lockTint: Color,
    grid: LazyGridState? = null,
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
                grid = grid, itemId = album.id,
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
    itemId: String = image.id,
) {
    val key = remember(image.file, masked) { image.previewKey(masked) }
    val cached = remember(key) { galleryPreviewCache.get(key) }
    val small = remember(key) { if (cached == null) gallerySmallPreviews.get(key) else null }
    var bitmap by remember(key) { mutableStateOf(cached) }
    var failed by remember(key) { mutableStateOf(false) }
    // 退出网格保留区时刷新缓存顺序，避免预取挤掉刚看过的图片
    DisposableEffect(key) {
        onDispose {
            bitmap?.let { if (galleryPreviewCache.get(key) == null) galleryPreviewCache.put(key, it) }
        }
    }
    if (cached == null) {
        LaunchedEffect(key, grid, itemId) {
            val visible = { grid == null || grid.layoutInfo.visibleItemsInfo.any { it.key == itemId } }
            if (small != null && grid != null && key.width > 96 && galleryPackedPreviews.get(key) == null) {
                snapshotFlow { !grid.isScrollInProgress && visible() }.first { it }
            }
            bitmap = galleryPreviewCache.load(image, key, visible)
            failed = bitmap == null && small == null
        }
    }
    if (failed) {
        val style = LocalMeowraStyle.current
        Box(modifier.background(style.surface), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_background_image), contentDescription, Modifier.size(24.dp), tint = style.secondaryText)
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
        val photo = (bitmap ?: small)?.asImageBitmap() ?: return@drawWithCache onDrawBehind {}
        val scale = maxOf(size.width / photo.width, size.height / photo.height)
        val target = IntSize((photo.width * scale).roundToInt(), (photo.height * scale).roundToInt())
        val offset = IntOffset(((size.width - target.width) / 2).roundToInt(), ((size.height - target.height) / 2).roundToInt())
        onDrawBehind {
            clipRect { drawImage(photo, dstOffset = offset, dstSize = target) }
        }
    })
}

@Composable
internal fun rememberGalleryBitmap(
    image: GalleryImage,
    viewport: IntSize,
    zoomed: Boolean = false,
): Bitmap? {
    val file = image.file.absoluteFile
    val key = GalleryBitmapKey(file, image.encrypted, viewport.width, viewport.height, fitWidth = true)
    var bitmap by remember(file, image.encrypted) { mutableStateOf(galleryViewerCache.get(key)) }
    if (viewport.width > 0 && viewport.height > 0) {
        LaunchedEffect(key) {
            galleryViewerCache.load(image, key)?.let { bitmap = it }
        }
    }
    return if (zoomed && viewport.width > 0 && viewport.height > 0) {
        val longest = maxOf(3072, viewport.width, viewport.height)
        val zoomKey = GalleryBitmapKey(file, image.encrypted, longest, longest)
        var zoomBitmap by remember(zoomKey) { mutableStateOf(galleryViewerCache.get(zoomKey)) }
        LaunchedEffect(zoomKey) {
            zoomBitmap = galleryViewerCache.load(image, zoomKey)
        }
        zoomBitmap ?: bitmap
    } else bitmap
}

@Composable
internal fun GalleryPhotoBadge(image: GalleryImage, modifier: Modifier = Modifier) {
    if (!image.sensitive && !image.pinned) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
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
    }
}
