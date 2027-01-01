package cn.starlight.meowra.gallery.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Process
import android.util.LruCache
import androidx.collection.MutableScatterMap
import androidx.compose.ui.unit.IntSize
import cn.starlight.meowra.gallery.GalleryImage
import cn.starlight.meowra.gallery.media.GalleryThumbnailCache.Target
import cn.starlight.meowra.gallery.storage.RootGalleryFiles
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class GalleryBitmapKey(
    val file: File, val encrypted: Boolean, val width: Int, val height: Int? = null,
    val fitWidth: Boolean = false, val tileSize: IntSize? = null,
) {
    private val cache: GalleryBitmapCache get() = if (height == null) galleryPreviewCache else galleryViewerCache
    val cached: Bitmap? get() = cache.get(this)
    val smallPreview: Bitmap? get() = gallerySmallPreviews.get(this)
    val needsOriginal get() = galleryPackedPreviews.get(this) == null && !onDisk
    val diskEligible get() = height == null && width > 96 && !encrypted
    val onDisk get() = diskEligible && GalleryThumbnailCache.contains(file, tileSize)

    suspend fun load(image: GalleryImage, visible: () -> Boolean): Bitmap? = cache.load(image, this, visible)

    fun retain(bitmap: Bitmap) {
        if (cached == null) cache.put(this, bitmap)
    }
}

internal class GalleryDecodeQueue(var available: Int, val reserveVisible: Boolean = false) {
    private val workers = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    class Request(val queue: GalleryDecodeQueue, val cost: Int = 2) {
        val ready = CompletableDeferred<Unit>()
        val lock = Mutex()
        val viewers = ArrayList<() -> Boolean>(1)
        var packedOnly = false
        var warmed: Pair<Bitmap, Target?>? = null
        var prefetch = 0
        var users = 0
        private var released = false
        private var original: Deferred<Bitmap?>? = null

        // 持锁的订阅者共享从读缓存到解码的同一个任务，只有单纯预热字节后才需要再恢复位图
        suspend fun decode(block: suspend CoroutineScope.() -> Bitmap?): Bitmap? {
            currentCoroutineContext().ensureActive()
            original?.let {
                val result = it.await()
                if (!packedOnly) return result
            }
            currentCoroutineContext().ensureActive()
            packedOnly = false
            return queue.workers.async(block = block).also { original = it }.await()
        }

        suspend fun unsubscribe(remove: () -> Unit) {
            if (--users != 0) return
            remove()
            val worker = original
            if (worker != null && !worker.isCompleted) {
                withContext(NonCancellable) { worker.cancelAndJoin() }
            }
            release()
        }

        fun release() {
            if (released) return
            released = true
            if (!ready.isCompleted) queue.waiting.remove(this) else {
                queue.available++
                queue.startNext()
            }
        }
    }

    val waiting = ArrayList<Request>()
    private var overtook = false
    @Volatile var newestFirst = false
        set(value) {
            field = value
            if (!value) overtook = false
        }

    fun startNext() {
        if (available == 0 || waiting.isEmpty()) return
        // 最多比较新入屏附近八项，发生让行后下一次直接取最新可见项
        var visible: Request? = null
        if (newestFirst) {
            var newest = -1
            for (index in waiting.indices.reversed()) {
                if (newest - index >= 8) break
                val candidate = waiting[index]
                if (visible != null && candidate.cost >= visible.cost) continue
                if (!candidate.viewers.any { it() }) continue
                if (newest == -1) newest = index
                visible = candidate
                if (candidate.cost == 0 || overtook) break
            }
            overtook = newest >= 0 && visible !== waiting[newest]
        } else visible = waiting.firstOrNull { request -> request.viewers.any { it() } }
        val next = visible ?: run {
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
private val galleryViewerQueue = GalleryDecodeQueue(2, reserveVisible = true)
private val galleryRestoreQueue = GalleryDecodeQueue(2)

internal fun prioritizeGalleryViewer() = galleryViewerQueue.startNext()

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

// 只在单线程编码器中复用普通缩略图的缓冲，受保护内容单独分配
private var previewBuffer = ByteArrayOutputStream(64 * 1024)

private suspend fun packPreview(key: GalleryBitmapKey, photo: Bitmap, target: Target?) {
    if (galleryPackedPreviews.get(key) != null) return
    val format = if (photo.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
    val bytes = if (target == null) ByteArrayOutputStream(32 * 1024) else previewBuffer
    val packed = try {
        if (!photo.compress(format, 95, bytes)) return
        bytes.toByteArray()
    } finally {
        if (bytes === previewBuffer) {
            if (bytes.size() > 256 * 1024) previewBuffer = ByteArrayOutputStream(64 * 1024)
            else bytes.reset()
        }
    }
    galleryPackedPreviews.put(key, packed)
    if (target != null) GalleryThumbnailCache.write(target, packed, key.file, key.tileSize)
}

// 预热和正常编码共用一个低优先级线程，不修改协程共享线程的优先级
private val previewEncoding = Executors.newSingleThreadExecutor { task ->
    Thread({
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        } catch (_: SecurityException) {
            // 系统限制调优时沿用默认优先级
        }
        task.run()
    }, "Meowra-PreviewEncoder")
}.asCoroutineDispatcher()

private class PendingPreview(val key: GalleryBitmapKey, photo: Bitmap, val target: Target?) : WeakReference<Bitmap>(photo) {
    val queuedAt = System.nanoTime()
}

private val galleryPreviewEncoder = Channel<PendingPreview>(64, BufferOverflow.DROP_OLDEST).apply {
    CoroutineScope(previewEncoding).launch {
        var lastStart = 0L
        for (preview in this@apply) {
            val photo = preview.get() ?: continue
            val key = preview.key
            runCatching {
                if (gallerySmallPreviews.get(key) == null) {
                    val scale = 96f / maxOf(photo.width, photo.height)
                    val small = if (scale >= 1f) photo else Bitmap.createScaledBitmap(
                        photo, (photo.width * scale).roundToInt().coerceAtLeast(1),
                        (photo.height * scale).roundToInt().coerceAtLeast(1), true,
                    )
                    gallerySmallPreviews.put(key, small)
                }
                // 快滑时短暂让出 CPU，已排队接近 100 ms 的任务立即追赶
                if (galleryPreviewQueue.newestFirst && !photo.hasAlpha() && lastStart != 0L) {
                    val now = System.nanoTime()
                    val wait = minOf(10 - (now - lastStart) / 1_000_000, 100 - (now - preview.queuedAt) / 1_000_000)
                    if (wait > 0) delay(wait)
                }
                lastStart = System.nanoTime()
                packPreview(key, photo, preview.target)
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
            val cost = when {
                queue !== galleryPreviewQueue || !key.diskEligible || key.tileSize == null ||
                    image.sensitive || image.previewBytes <= 0 -> 2
                image.mime.equals("image/webp", ignoreCase = true) -> when {
                    image.previewBytes <= 128L * 1024 -> 1
                    image.previewBytes <= 512L * 1024 -> 2
                    else -> 3
                }
                image.mime.equals("image/png", ignoreCase = true) && image.previewBytes <= 512L * 1024 -> 1
                !image.mime.equals("image/jpeg", ignoreCase = true) -> if (image.previewBytes >= 1024L * 1024) 3 else 2
                image.previewBytes <= 512L * 1024 -> 0
                image.previewBytes <= 1024L * 1024 -> 1
                image.previewBytes > 2L * 1024 * 1024 -> 3
                else -> 2
            }
            GalleryDecodeQueue.Request(queue, cost).also { queue.waiting.add(it) }
        }
        val queue = request.queue
        request.users++
        if (visible != null) request.viewers.add(visible)
        else if (!packOnly) request.prefetch++
        try {
            if (!request.ready.isCompleted && (visible != null || !queue.reserveVisible || queue.available > 1)) queue.startNext()
            request.ready.await()
            val result = request.lock.withLock {
                get(key) ?: request.decode {
                    val memory = if (key.height == null) galleryPackedPreviews.get(key) else null
                    var target = if (memory == null && key.diskEligible) {
                        GalleryThumbnailCache.target(key.file, key.tileSize)
                    } else null
                    val bytes = memory ?: target?.let(GalleryThumbnailCache::read)
                    ensureActive()
                    if (packOnly && bytes != null) {
                        if (memory == null) galleryPackedPreviews.put(key, bytes)
                        request.packedOnly = true
                        return@decode null
                    }
                    val restored = bytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
                    if (bytes != null) {
                        if (restored == null) {
                            galleryPackedPreviews.remove(key)
                            target?.let(GalleryThumbnailCache::discard)
                            if (target == null && key.diskEligible) target = GalleryThumbnailCache.target(key.file, key.tileSize)
                        } else if (memory == null) galleryPackedPreviews.put(key, bytes)
                    }
                    ensureActive()
                    val photo = restored ?: run {
                        try {
                            if (target != null && key.tileSize != null && !image.sensitive && !image.encrypted &&
                                !RootGalleryFiles.contains(image.file) && image.mime.equals("image/jpeg", ignoreCase = true)) {
                                JpegThumbnail.decode(image.file, key.tileSize)?.let { return@run it }
                            }
                            ensureActive()
                            decodeGalleryBitmap(image, key.width, fitHeight = key.height, fitWidth = key.fitWidth,
                                tileSize = key.tileSize, job = coroutineContext[Job])
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: OutOfMemoryError) {
                            null
                        } catch (_: Exception) {
                            null
                        }
                    } ?: return@decode null
                    ensureActive()
                    if (packOnly) {
                        request.warmed = photo to target
                        return@decode photo
                    }
                    photo.prepareToDraw()
                    if (photo.allocationByteCount <= maxSize()) put(key, photo)
                    if (key.height == null && restored == null) {
                        if (key.width <= 96) gallerySmallPreviews.put(key, photo)
                        else galleryPreviewEncoder.trySend(PendingPreview(key, photo, target))
                    }
                    photo
                }?.also { photo ->
                    if (!packOnly && request.warmed != null) withContext(Dispatchers.IO) {
                        photo.prepareToDraw()
                        if (photo.allocationByteCount <= maxSize()) put(key, photo)
                    }
                }
            }
            // 位图可复用后立即让出解码名额，压缩和写盘不阻塞可见项
            if (packOnly) request.warmed?.let { (photo, target) ->
                request.release()
                withContext(previewEncoding) { packPreview(key, photo, target) }
                return null
            }
            return result
        } finally {
            if (visible != null) request.viewers.remove(visible)
            if (visible == null && !packOnly) request.prefetch--
            request.unsubscribe { if (pending[key] === request) pending.remove(key) }
        }
    }
}

private val galleryCacheBytes = Runtime.getRuntime().maxMemory() / 10
private val galleryPreviewCache = GalleryBitmapCache(galleryCacheBytes.coerceIn(6L * 1024 * 1024, 32L * 1024 * 1024).toInt())
private val galleryViewerCache = GalleryBitmapCache(galleryCacheBytes.coerceIn(4L * 1024 * 1024, 40L * 1024 * 1024).toInt())

private const val previewSize = 384

internal fun GalleryImage.previewKey(masked: Boolean, tileSize: IntSize?) = GalleryBitmapKey(
    file.absoluteFile, encrypted, if (masked) 12 else tileSize?.height ?: previewSize,
    tileSize = tileSize.takeUnless { masked },
)

internal fun CoroutineScope.preloadGalleryPhoto(image: GalleryImage, masked: Boolean, tileSize: IntSize? = null): Job? {
    val key = image.previewKey(masked, tileSize)
    if (key.cached != null) return null
    if (key.smallPreview != null && key.needsOriginal) return null
    return launch { galleryPreviewCache.load(image, key) }
}

internal suspend fun <T> CoroutineScope.prefetchGalleryPhotos(
    entries: List<T>,
    tileSize: IntSize?,
    photo: (T) -> GalleryImage?,
    masked: (T) -> Boolean,
    viewport: Flow<Triple<IntRange, Boolean, Boolean>>,
) {
    val firstPhoto = entries.firstNotNullOfOrNull(photo) ?: return
    val pixels = if (tileSize == null) previewSize * previewSize else tileSize.width * tileSize.height
    val limit = galleryPreviewCache.maxSize() / 2 / (pixels * 4)
    val pending = mutableMapOf<Int, Job?>()
    var warming: Job? = null
    var previousFirst = 0
    var movedAt = 0L
    var fast = false
    viewport.onCompletion { galleryPreviewQueue.newestFirst = false }.collect { (visible, backward, scrolling) ->
        warming?.cancel()
        if (visible.isEmpty()) {
            pending.values.forEach { it?.cancel() }
            pending.clear()
            galleryPreviewQueue.newestFirst = false
            movedAt = 0L
            return@collect
        }
        val count = visible.last - visible.first + 1
        // 预计半秒内划过一屏时，只预取前方约四分之一屏
        if (!scrolling || movedAt == 0L || visible.first != previousFirst) {
            val now = System.nanoTime()
            fast = scrolling && movedAt != 0L &&
                abs(visible.first - previousFirst) * 500_000_000L > (now - movedAt) * count
            movedAt = if (scrolling) now else 0L
            previousFirst = visible.first
        }
        galleryPreviewQueue.newestFirst = fast
        val step = if (backward && visible.first > 0) -1 else 1
        val edge = if (step == 1) visible.last else visible.first
        val remaining = if (step == 1) entries.lastIndex - edge else edge
        val near = minOf(limit, if (fast) (count + 3) / 4 else count * 2, remaining.coerceAtLeast(0))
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
