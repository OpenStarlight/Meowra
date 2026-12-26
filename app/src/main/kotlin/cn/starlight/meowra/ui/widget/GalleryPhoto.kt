package cn.starlight.meowra.ui.widget

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.format.DateUtils
import android.util.LruCache
import androidx.collection.MutableScatterMap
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
import androidx.compose.runtime.compositionLocalOf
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
import cn.starlight.meowra.ui.GalleryAlbum
import cn.starlight.meowra.ui.GalleryImage
import cn.starlight.meowra.ui.LocalGallerySettings
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.util.decodeImageBitmap
import cn.starlight.meowra.util.gallery.GalleryThumbnailCache
import cn.starlight.meowra.util.gallery.RootGalleryFiles
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.ref.WeakReference
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Pin
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.symbol.Symbol

internal val LocalUnlockedPrivateAlbumIds = compositionLocalOf<Set<String>> { emptySet() }

private data class GalleryBitmapKey(
    val file: File, val encrypted: Boolean, val width: Int, val height: Int? = null,
    val fitWidth: Boolean = false, val tileSize: IntSize? = null,
) {
    val diskEligible get() = height == null && width > 96 && !encrypted
    val onDisk get() = diskEligible && GalleryThumbnailCache.contains(file, tileSize)
}

private class GalleryDecodeQueue(var available: Int, val reserveVisible: Boolean = false) {
    class Request(val queue: GalleryDecodeQueue) {
        val ready = CompletableDeferred<Unit>()
        val lock = Mutex()
        val viewers = ArrayList<() -> Boolean>(1)
        var bitmap: Bitmap? = null
        var prefetch = 0
        var users = 0
        private var released = false

        fun release() {
            if (released) return
            released = true
            if (!ready.isCompleted) queue.waiting.remove(this) else {
                queue.available++
                queue.startNext()
            }
        }
    }

    val waiting = linkedSetOf<Request>()

    fun startNext() {
        if (available == 0 || waiting.isEmpty()) return
        val next = waiting.firstOrNull { request -> request.viewers.any { it() } } ?: run {
            if (reserveVisible && available == 1) return
            waiting.firstOrNull { it.prefetch > 0 } ?: waiting.firstOrNull { it.viewers.isNotEmpty() } ?: waiting.first()
        }
        waiting.remove(next)
        available--
        next.ready.complete(Unit)
    }
}

private val galleryPreviewQueue = GalleryDecodeQueue(4, reserveVisible = true)
private val galleryProtectedQueue = GalleryDecodeQueue(2, reserveVisible = true)
private val galleryVideoQueue = GalleryDecodeQueue(2, reserveVisible = true)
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

private suspend fun packPreview(key: GalleryBitmapKey, photo: Bitmap, target: File?) {
    if (galleryPackedPreviews.get(key) != null) return
    val format = if (photo.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
    val bytes = ByteArrayOutputStream(32 * 1024)
    if (photo.compress(format, 95, bytes)) {
        val packed = bytes.toByteArray()
        galleryPackedPreviews.put(key, packed)
        if (target != null) GalleryThumbnailCache.write(target, packed, key.file, key.tileSize)
    }
}

// 只压缩从原图生成的缩略图，回滑复用时不反复转码
private val galleryPreviewEncoder = Channel<Triple<GalleryBitmapKey, WeakReference<Bitmap>, File?>>(64, BufferOverflow.DROP_OLDEST).apply {
    CoroutineScope(Dispatchers.Default).launch {
        for ((key, reference, target) in this@apply) {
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
                packPreview(key, photo, target)
            }
        }
    }
}

private class GalleryBitmapCache(capacity: Int) : LruCache<GalleryBitmapKey, Bitmap>(capacity) {
    private val pending = MutableScatterMap<GalleryBitmapKey, GalleryDecodeQueue.Request>()
    override fun sizeOf(key: GalleryBitmapKey, value: Bitmap) = value.allocationByteCount

    // 请求只在主线程排队，空出名额时按当前可见范围重新挑选
    suspend fun load(
        image: GalleryImage, key: GalleryBitmapKey, visible: (() -> Boolean)? = null, packOnly: Boolean = false,
    ): Bitmap? {
        get(key)?.let { return it }
        if (key.height == null && key.width <= 96) gallerySmallPreviews.get(key)?.let { return it }
        if (packOnly && (key in pending || galleryPackedPreviews.get(key) != null)) return null
        val request = pending.getOrPut(key) {
            val queue = when {
                key.height != null -> galleryViewerQueue
                galleryPackedPreviews.get(key) != null || key.onDisk -> galleryRestoreQueue
                image.isVideo -> galleryVideoQueue
                key.encrypted || RootGalleryFiles.contains(key.file) -> galleryProtectedQueue
                else -> galleryPreviewQueue
            }
            GalleryDecodeQueue.Request(queue).also { queue.waiting.add(it) }
        }
        val queue = request.queue
        request.users++
        if (visible != null) request.viewers.add(visible)
        else if (!packOnly) request.prefetch++
        try {
            if (!request.ready.isCompleted && (visible != null || !queue.reserveVisible || queue.available > 1)) queue.startNext()
            request.ready.await()
            var warmed: Pair<Bitmap, File?>? = null
            val result = request.lock.withLock {
                get(key) ?: withContext(Dispatchers.IO) {
                    request.bitmap?.let {
                        if (packOnly) return@withContext null
                        it.prepareToDraw()
                        if (it.allocationByteCount <= maxSize()) put(key, it)
                        return@withContext it
                    }
                    val memory = if (key.height == null) galleryPackedPreviews.get(key) else null
                    var target = if (memory == null && key.diskEligible) {
                        GalleryThumbnailCache.target(key.file, key.tileSize)
                    } else null
                    val bytes = memory ?: target?.let(GalleryThumbnailCache::read)
                    ensureActive()
                    if (packOnly && bytes != null) {
                        if (memory == null) galleryPackedPreviews.put(key, bytes)
                        return@withContext null
                    }
                    val restored = bytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
                    if (bytes != null) {
                        if (restored == null) {
                            galleryPackedPreviews.remove(key)
                            target?.let(GalleryThumbnailCache::discard)
                            if (target == null && key.diskEligible) target = GalleryThumbnailCache.target(key.file, key.tileSize)
                        } else if (memory == null) galleryPackedPreviews.put(key, bytes)
                    }
                    val photo = restored ?: runCatching {
                        decodeImageBitmap(image, key.width, fitHeight = key.height, fitWidth = key.fitWidth, tileSize = key.tileSize)
                    }.getOrNull() ?: return@withContext null
                    request.bitmap = photo
                    ensureActive()
                    if (packOnly) {
                        warmed = photo to target
                        return@withContext null
                    }
                    photo.prepareToDraw()
                    if (photo.allocationByteCount <= maxSize()) put(key, photo)
                    if (key.height == null && restored == null) {
                        if (key.width <= 96) gallerySmallPreviews.put(key, photo)
                        else galleryPreviewEncoder.trySend(Triple(key, WeakReference(photo), target))
                    }
                    photo
                }
            }
            // 位图可复用后立即让出解码名额，压缩和写盘不阻塞可见项
            warmed?.let { (photo, target) ->
                request.release()
                withContext(Dispatchers.Default) { packPreview(key, photo, target) }
            }
            return result
        } finally {
            if (visible != null) request.viewers.remove(visible)
            if (visible == null && !packOnly) request.prefetch--
            if (--request.users == 0) {
                pending.remove(key)
                request.release()
            }
        }
    }
}

private val galleryCacheBytes = Runtime.getRuntime().maxMemory() / 10
private val galleryPreviewCache = GalleryBitmapCache(galleryCacheBytes.coerceIn(6L * 1024 * 1024, 32L * 1024 * 1024).toInt())
private val galleryViewerCache = GalleryBitmapCache(galleryCacheBytes.coerceIn(4L * 1024 * 1024, 40L * 1024 * 1024).toInt())

private const val previewSize = 384

private fun GalleryImage.previewKey(masked: Boolean, tileSize: IntSize?) = GalleryBitmapKey(
    file.absoluteFile, encrypted, if (masked) 12 else tileSize?.height ?: previewSize,
    tileSize = tileSize.takeUnless { masked },
)

internal fun CoroutineScope.preloadGalleryPhoto(image: GalleryImage, masked: Boolean, tileSize: IntSize? = null): Job? {
    val key = image.previewKey(masked, tileSize)
    if (galleryPreviewCache.get(key) != null) return null
    if (gallerySmallPreviews.get(key) != null && galleryPackedPreviews.get(key) == null && !key.onDisk) return null
    return launch { galleryPreviewCache.load(image, key) }
}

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
        val firstPhoto = entries.firstNotNullOfOrNull(photo) ?: return@LaunchedEffect
        val pixels = if (tileSize == null) previewSize * previewSize else tileSize.width * tileSize.height
        val limit = galleryPreviewCache.maxSize() / 2 / (pixels * 4)
        val pending = mutableMapOf<Int, Job?>()
        var warming: Job? = null
        snapshotFlow {
            val items = grid.layoutInfo.visibleItemsInfo
            val range = if (items.isEmpty()) IntRange.EMPTY else (items.first().index - offset)..(items.last().index - offset)
            Triple(range, grid.lastScrolledBackward, grid.isScrollInProgress)
        }.collect { (visible, backward, scrolling) ->
            warming?.cancel()
            val count = visible.last - visible.first + 1
            val step = if (backward && visible.first > 0) -1 else 1
            val edge = if (step == 1) visible.last else visible.first
            val remaining = if (step == 1) entries.lastIndex - edge else edge
            val near = minOf(limit, count * 2, remaining.coerceAtLeast(0))
            val window = if (step == 1) visible.first..(edge + near) else (edge - near)..visible.last
            // 保留重叠区域的请求，快速划过或换向时取消远处的预读
            pending.entries.removeAll { (index, job) ->
                if (index in window) false else {
                    job?.cancel()
                    true
                }
            }
            // 已预组合的项进入屏幕时不会重新发起请求
            galleryPreviewQueue.startNext()
            galleryProtectedQueue.startNext()
            galleryVideoQueue.startNext()
            for (distance in 1..near) {
                val index = edge + distance * step
                if (index in pending) continue
                val entry = entries.getOrNull(index) ?: continue
                pending[index] = preloadGalleryPhoto(photo(entry) ?: continue, masked(entry), tileSize)
            }
            // 停稳后再向前准备压缩缩略图，不占用刚看过的位图缓存
            if (!scrolling && tileSize != null && tileSize.width == tileSize.height && !firstPhoto.encrypted && count > 0 && remaining > near) {
                warming = launch {
                    delay(200)
                    val extra = minOf(count * 2, remaining - near, galleryPackedPreviews.maxSize() / (128 * 1024))
                    for (distance in (near + 1)..(near + extra)) {
                        ensureActive()
                        val entry = entries.getOrNull(edge + distance * step) ?: continue
                        val image = photo(entry) ?: continue
                        if (image.encrypted || masked(entry)) continue
                        val key = image.previewKey(false, tileSize)
                        if (gallerySmallPreviews.get(key) == null) galleryPreviewCache.load(image, key, packOnly = true)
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
    val cached = remember(key) { galleryPreviewCache.get(key) }
    val small = remember(key) { if (cached == null) gallerySmallPreviews.get(key) else null }
    var bitmap by remember(key) { mutableStateOf(cached) }
    var opacity by remember(key) { mutableFloatStateOf(if (cached == null) 0f else 1f) }
    var failed by remember(key) { mutableStateOf(false) }
    // 退出网格保留区时刷新缓存顺序，避免预取挤掉刚看过的图片
    DisposableEffect(key) {
        onDispose {
            bitmap?.let { if (galleryPreviewCache.get(key) == null) galleryPreviewCache.put(key, it) }
        }
    }
    if (cached == null) {
        val itemId = coverAlbumId ?: image.id
        LaunchedEffect(key, grid, itemId) {
            val visible = { grid == null || grid.layoutInfo.visibleItemsInfo.any { it.key == itemId } }
            if (small != null && grid != null && key.width > 96 && galleryPackedPreviews.get(key) == null && !key.onDisk) {
                snapshotFlow { !grid.isScrollInProgress && visible() }.first { it }
            }
            bitmap = galleryPreviewCache.load(image, key, visible)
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
    var loaded by remember(key.file, key.encrypted) { mutableStateOf(galleryViewerCache.get(key)?.let { key to it }) }
    val bitmap = loaded?.second
    if (viewport.width <= 0 || viewport.height <= 0) return bitmap
    if (loaded?.first != key) {
        LaunchedEffect(key) {
            if (!current) yield()
            galleryViewerCache.load(image, key, visible = { current })?.let { loaded = key to it }
        }
    }
    if (!zoomed) return bitmap
    val longest = maxOf(3072, viewport.width, viewport.height)
    // 两边都小于视口时已经是原尺寸，放大时也不换成更小的位图
    if (bitmap != null && loaded?.first == key && (maxOf(bitmap.width, bitmap.height) >= longest ||
            bitmap.width < viewport.width && bitmap.height < viewport.height)) return bitmap
    val zoomKey = remember(key, longest) { GalleryBitmapKey(key.file, key.encrypted, longest, longest) }
    var zoomBitmap by remember(zoomKey) { mutableStateOf(galleryViewerCache.get(zoomKey)) }
    if (zoomBitmap == null) LaunchedEffect(zoomKey) {
        zoomBitmap = galleryViewerCache.load(image, zoomKey, visible = { current })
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
