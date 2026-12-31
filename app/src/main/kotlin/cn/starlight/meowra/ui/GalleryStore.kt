package cn.starlight.meowra.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.FileObserver
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.system.Os
import android.util.Base64
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.collection.MutableObjectIntMap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.core.graphics.createBitmap
import cn.starlight.meowra.util.SystemUtil
import cn.starlight.meowra.util.gallery.GalleryEncryption
import cn.starlight.meowra.util.gallery.GalleryExportNames
import cn.starlight.meowra.util.gallery.GalleryFingerprints
import cn.starlight.meowra.util.gallery.GalleryFingerprints.Fingerprint
import cn.starlight.meowra.util.gallery.GallerySizeIndex
import cn.starlight.meowra.util.gallery.GalleryThumbnailCache
import cn.starlight.meowra.util.gallery.GalleryZip
import cn.starlight.meowra.util.gallery.RootGalleryFiles
import cn.starlight.meowra.util.gallery.videoDuration
import cn.starlight.meowra.util.decodeImageBitmap
import cn.starlight.meowra.util.openGalleryFile
import cn.starlight.meowra.util.openGalleryImage
import cn.starlight.meowra.util.saveImageToDocument as copyImageToDocument
import cn.starlight.meowra.util.storageBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.WeakHashMap
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal data class GalleryAlbum(
    val id: String,
    val name: String,
    val imagesInStorageOrder: List<GalleryImage>,
    val coverImageId: String? = null,
    val customCover: GalleryImage? = null,
    val imageOrder: List<String> = emptyList(),
    val randomBrowse: Boolean = false,
    val randomAlbum: Boolean = false,
    val sensitive: Boolean = false,
    val isPrivate: Boolean = false,
) {
    val images: List<GalleryImage> = if (imageOrder.isEmpty()) {
        if (imagesInStorageOrder.none { it.pinned }) imagesInStorageOrder else buildList(imagesInStorageOrder.size) {
            imagesInStorageOrder.filterTo(this) { it.pinned }
            imagesInStorageOrder.filterNotTo(this) { it.pinned }
        }
    } else {
        // 置顶和普通项分别按已有顺序计数排列，未列入顺序的新图排在各组最前面
        val positions = MutableObjectIntMap<String>(imageOrder.size)
        imageOrder.forEachIndexed { index, id -> positions[id] = index + 1 }
        val groupSize = imageOrder.size + 1
        val ends = IntArray(groupSize * 2)
        fun slot(image: GalleryImage) = (if (image.pinned) 0 else groupSize) + positions.getOrDefault(image.id, 0)
        for (image in imagesInStorageOrder) ends[slot(image)]++
        for (i in 1 until ends.size) ends[i] += ends[i - 1]
        imagesInStorageOrder.toMutableList().apply {
            for (image in imagesInStorageOrder.asReversed()) this[--ends[slot(image)]] = image
        }
    }
    val coverSource = coverImageId?.let { id -> imagesInStorageOrder.find { it.id == id } }
    val cover = customCover ?: coverSource ?: imagesInStorageOrder.lastOrNull()
}

internal const val GalleryCoverAspect = 0.65f

internal fun albumName(name: String): String? =
    name.trim().takeIf { it.isNotEmpty() && it.none { char -> char.isISOControl() } }

internal data class GalleryImage(
    val id: String,
    val name: String,
    val mime: String,
    val file: File,
    val pinned: Boolean,
    val savedAtMillis: Long,
    val sensitive: Boolean = false,
    val durationMillis: Long = 0L,
) {
    val isVideo = mime.startsWith("video/", ignoreCase = true)
    val encrypted = file.extension == GalleryEncryption.extension
    val plainSize: Long? get() = if (encrypted || RootGalleryFiles.contains(file)) null else file.length().takeIf { it > 0 }
    val originalExtension: String get() = if (encrypted) {
        name.substringAfterLast('.', "").lowercase().takeIf { it != GalleryEncryption.extension && it.matches(Regex("[a-z0-9]{1,12}")) }
            ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.lowercase()?.takeIf { it.matches(Regex("[a-z0-9]{1,12}")) }
            ?: "img"
    } else file.extension
}

internal enum class GalleryStorageLocation { App, Storage, Hidden }

internal data class GalleryTransferResult(val transferred: Int, val skipped: Int, val cleanupPending: Boolean = false)

internal data class GalleryDuplicates(val groups: List<List<String>>, val unreadable: Int)

internal enum class HiddenGalleryMoveResult { Completed, CleanupPending, Failed }

internal enum class GalleryAlbumChangeResult { Completed, CleanupPending, Failed }

internal class GalleryStore(context: Context) {
    private val application = context.applicationContext
    private val resolver = application.contentResolver
    private val preferences = application.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val privateDirectory = File(application.filesDir, "gallery")
    private val migrationJournal get() = galleryChild(application.filesDir.canonicalFile, "gallery-migration.json")
    private val storage = synchronized(states) {
        states.getOrPut(privateDirectory) {
            StoreState(GalleryStorageLocation.entries.firstOrNull {
                it.name == preferences.getString("gallery_storage_location", null)
            } ?: GalleryStorageLocation.App)
        }
    }
    private val state get() = storage.albums
    val storageLocation: GalleryStorageLocation get() = storage.location.value
    val migrating: Boolean get() = storage.migrating.value
    val albums: List<GalleryAlbum> get() = state.value.orEmpty()
    val loaded: Boolean get() = state.value != null
    private val directory get() = directory(storageLocation)
    private val imageDirectory get() = galleryChild(directory, "images")
    private val index get() = galleryChild(directory, "albums.json")

    private val initialLoad = if (!loaded && storageLocation != GalleryStorageLocation.Hidden) {
        scope.launch { access(Unit, readOnly = true) {} }
    } else null

    suspend fun awaitLoaded(): Boolean {
        initialLoad?.join()
        if (!loaded && storageLocation == GalleryStorageLocation.Hidden && SystemUtil.hasRoot()) initializeRoot(true)
        return loaded
    }

    suspend fun initializeRoot(available: Boolean) = withContext<Unit>(NonCancellable + Dispatchers.IO) {
        val firstCheck = mutex.withLock {
            if (storage.rootAvailable == null) {
                storage.rootAvailable = available
                if (!available && storageLocation == GalleryStorageLocation.Hidden) {
                    preferences.edit().putString("gallery_storage_location", GalleryStorageLocation.App.name)
                        .remove("gallery_location_before_hidden")
                        .remove("gallery_committed_migration").commit()
                    Snapshot.withMutableSnapshot {
                        storage.location.value = GalleryStorageLocation.App
                        state.value = null
                    }
                } else if (available && storageLocation == GalleryStorageLocation.Hidden && !migrationJournal.exists()) {
                    runCatching { RootGalleryFiles.prepare() }
                }
                true
            } else false
        }
        access(Unit, readOnly = true) {}
        if (firstCheck) scope.launch {
            for (location in GalleryStorageLocation.entries) {
                mutex.withLock<Unit> {
                    if (location != storageLocation && !migrationJournal.exists() &&
                        runCatching { checkStorageAccess(location) }.isSuccess
                    ) runCatching {
                        upgradePrivateFiles(location)
                    }.onFailure { Log.w("GalleryEncryption", "Storage upgrade failed for $location", it) }
                }
            }
        }
    }

    suspend fun setHiddenStorage(enabled: Boolean): HiddenGalleryMoveResult = moveWithStatus(HiddenGalleryMoveResult.Failed) {
        if (storage.rootAvailable != true) return@moveWithStatus HiddenGalleryMoveResult.Failed
        val from = storageLocation
        if ((from == GalleryStorageLocation.Hidden) != enabled) {
            val target = if (enabled) {
                RootGalleryFiles.prepare()
                GalleryStorageLocation.Hidden
            } else {
                val previous = GalleryStorageLocation.entries.firstOrNull {
                    it != GalleryStorageLocation.Hidden && it.name == preferences.getString("gallery_location_before_hidden", null)
                } ?: GalleryStorageLocation.App
                if (runCatching { checkStorageAccess(previous) }.isSuccess) previous else GalleryStorageLocation.App
            }
            if (moveAlbums(from, target, switchLocation = true).cleanupPending) {
                return@moveWithStatus HiddenGalleryMoveResult.CleanupPending
            }
        }
        HiddenGalleryMoveResult.Completed
    }

    suspend fun migrateTo(location: GalleryStorageLocation): Boolean = moveWithStatus(false) {
        if (storageLocation == GalleryStorageLocation.Hidden || location == GalleryStorageLocation.Hidden) return@moveWithStatus false
        if (storageLocation != location) moveAlbums(storageLocation, location, switchLocation = true)
        true
    }

    suspend fun transfer(from: GalleryStorageLocation): GalleryTransferResult? = moveWithStatus(null) {
        if (storageLocation == GalleryStorageLocation.Hidden || from == GalleryStorageLocation.Hidden) return@moveWithStatus null
        val target = if (from == GalleryStorageLocation.App) GalleryStorageLocation.Storage else GalleryStorageLocation.App
        moveAlbums(from, target, switchLocation = false)
    }

    private suspend fun <T> moveWithStatus(fallback: T, operation: () -> T): T {
        synchronized(storage) {
            if (migrating) return fallback
            storage.migrating.value = true
        }
        val startedAt = System.nanoTime()
        return try {
            withContext(NonCancellable) {
                access(fallback, retryMigration = true) {
                    Log.d("GalleryMigration", "Storage ready after ${(System.nanoTime() - startedAt) / 1_000_000} ms")
                    operation()
                }
            }
        } finally {
            storage.migrating.value = false
            Log.d("GalleryMigration", "Migration request finished in ${(System.nanoTime() - startedAt) / 1_000_000} ms")
        }
    }

    suspend fun createAlbum(
        name: String,
        randomBrowse: Boolean = false,
        randomAlbum: Boolean = false,
        sensitive: Boolean = false,
        isPrivate: Boolean = false,
    ): GalleryAlbum? = access(null) {
        val cleanName = albumName(name) ?: return@access null
        val current = state.value.orEmpty()
        if (current.any { it.name.equals(cleanName, ignoreCase = true) }) return@access null
        GalleryAlbum(
            UUID.randomUUID().toString(), cleanName, emptyList(),
            randomBrowse = randomBrowse, randomAlbum = randomAlbum, sensitive = sensitive, isPrivate = isPrivate,
        ).also { commit(current + it) }
    }

    suspend fun updateAlbumSettings(
        albumId: String,
        name: String,
        randomBrowse: Boolean,
        randomAlbum: Boolean,
        sensitive: Boolean,
        isPrivate: Boolean,
    ): GalleryAlbumChangeResult = access(GalleryAlbumChangeResult.Failed) {
        val cleanName = albumName(name) ?: return@access GalleryAlbumChangeResult.Failed
        val current = albums
        if (current.any { it.id != albumId && it.name.equals(cleanName, ignoreCase = true) }) return@access GalleryAlbumChangeResult.Failed
        val album = current.find { it.id == albumId } ?: return@access GalleryAlbumChangeResult.Failed
        val updated = album.copy(name = cleanName, randomBrowse = randomBrowse, randomAlbum = randomAlbum, sensitive = sensitive, isPrivate = isPrivate)
        if (album.isPrivate == isPrivate) {
            if (album != updated) commit(current.map { if (it.id == albumId) updated else it })
            GalleryAlbumChangeResult.Completed
        } else {
            val replacements = mutableMapOf<GalleryImage, GalleryImage>()
            val converted = prepareAlbumFiles(updated, imageDirectory, replacements)
            if (commitFileConversion(storageLocation, current.map { if (it.id == albumId) converted else it }, replacements)) {
                GalleryAlbumChangeResult.Completed
            } else GalleryAlbumChangeResult.CleanupPending
        }
    }

    suspend fun reorderAlbums(orderedIds: List<String>): Boolean = access(false) {
        val current = state.value.orEmpty()
        if (orderedIds.size != current.size || orderedIds.toSet().size != current.size) return@access false
        val albumsById = current.associateBy { it.id }
        val ordered = orderedIds.map { albumsById[it] ?: return@access false }
        if (ordered != current) commit(ordered)
        true
    }

    suspend fun deleteAlbum(albumId: String): Boolean = access(false) {
        val current = state.value.orEmpty()
        val album = current.firstOrNull { it.id == albumId } ?: return@access false
        commit(current.filterNot { it.id == albumId })
        album.images.forEach { deleteImageFile(it.file) }
        album.customCover?.let { deleteImageFile(it.file) }
        true
    }

    suspend fun setAlbumCover(albumId: String, imageId: String?, image: Bitmap, crop: BackgroundCrop): Boolean = access(false) {
        val album = state.value.orEmpty().find { it.id == albumId } ?: return@access false
        if (imageId != null && album.images.none { it.id == imageId }) return@access false
        val id = UUID.randomUUID().toString()
        val file = newImageFile(imageDirectory, id, "png", album.isPrivate)
        val bitmap = createBitmap((1000 * GalleryCoverAspect).toInt(), 1000)
        try {
            crop.draw(Canvas(bitmap), image, bitmap.width.toFloat(), bitmap.height.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
            writeImage(file) { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException() }
            val cover = GalleryImage(id, "${album.name}.png", "image/png", file, false, System.currentTimeMillis())
            updateAlbum(albumId) { it.copy(coverImageId = imageId, customCover = cover) }
        } catch (exception: Exception) {
            runCatching { deleteFile(file) }
            throw exception
        } finally {
            bitmap.recycle()
        }
        album.customCover?.let { deleteImageFile(it.file) }
        true
    }

    suspend fun importMedia(album: GalleryAlbum, uris: List<Uri>, check: GalleryDuplicateCheck?): Int = withContext(Dispatchers.IO) {
        data class Item(val uri: Uri, val name: String, val mime: String, val size: Long?, val duration: Long)
        val items = uris.distinct().mapNotNull { uri ->
            currentCoroutineContext().ensureActive()
            val declared = runCatching { resolver.getType(uri) }.getOrNull()?.substringBefore(';')?.trim()?.lowercase()
            var name = uri.lastPathSegment.orEmpty().substringAfterLast('/')
            var size: Long? = null
            var duration = 0L
            runCatching {
                val columns = if (declared?.startsWith("video/") == true) null else arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
                resolver.query(uri, columns, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val title = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val bytes = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (title >= 0) name = cursor.getString(title) ?: name
                        if (bytes >= 0 && !cursor.isNull(bytes)) size = cursor.getLong(bytes).takeIf { it > 0 }
                        if (columns == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val time = cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)
                            if (time >= 0 && !cursor.isNull(time)) duration = cursor.getLong(time)
                        }
                    }
                }
            }
            val mime = declared?.takeIf { (it.startsWith("image/") || it.startsWith("video/")) && !it.endsWith("/*") }
                ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
                    ?.takeIf { it.startsWith("image/") || it.startsWith("video/") } ?: return@mapNotNull null
            Item(uri, name, mime, size, duration)
        }
        checkedWrite(
            album, items, check, 0, Item::size, { readImages(it) { item -> resolver.openInputStream(item.uri) } },
            includeVideos = items.any { it.mime.startsWith("video/") },
        ) { selected ->
            appendImages(album.id) { encrypted ->
                for (item in selected) {
                    try {
                        add(copyMedia(item.name, item.mime, encrypted, item.duration) { resolver.openInputStream(item.uri) })
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (_: Exception) {}
                }
            }
        }
    }

    suspend fun addImage(album: GalleryAlbum, source: File, name: String, mime: String, check: GalleryDuplicateCheck?): Boolean {
        val type = mime.substringBefore(';').trim().lowercase()
        if (!type.startsWith("image/") || type.endsWith("/*")) return false
        return checkedWrite(album, listOf(source), check, false, File::length, { readImages(it, File::inputStream) }) {
            appendImages(album.id) { encrypted -> add(copyMedia(name, type, encrypted) { source.inputStream() }) } == 1
        }
    }

    private suspend fun <T, R> checkedWrite(
        album: GalleryAlbum, items: List<T>, check: GalleryDuplicateCheck?, failure: R,
        size: (T) -> Long?, readIncoming: GalleryFingerprints.(List<T>) -> Map<T, Fingerprint>,
        includeVideos: Boolean = false, write: (List<T>) -> R,
    ): R {
        var selected = items
        var checked: GalleryAlbum? = null
        while (true) {
            if (selected.isEmpty()) return failure
            var duplicates = emptySet<T>()
            val result = access(failure) {
                val target = albums.find { it.id == album.id && it.isPrivate == album.isPrivate } ?: return@access failure
                val caller = currentCoroutineContext()
                if (check != null && target !== checked && (selected.size > 1 || target.images.isNotEmpty())) {
                    val reader = GalleryFingerprints(caller)
                    val index = storage.sizes.index(
                        target.imagesInStorageOrder, caller,
                        readFileSize = !target.isPrivate && storageLocation != GalleryStorageLocation.Hidden,
                        exclude = if (includeVideos) null else GalleryImage::isVideo,
                    )
                    val match = reader.match(selected, index.keys, size, readIncoming) { wanted ->
                        val sizes = wanted.mapTo(hashSetOf<Long?>(null)) { it.size }
                        fingerprints(sizes.flatMap { index[it].orEmpty() }, reader, wanted).values
                    }
                    selected = match.available
                    duplicates = match.duplicates
                    checked = target
                    if (selected.isEmpty() || duplicates.isNotEmpty()) return@access failure
                }
                caller.ensureActive()
                write(selected)
            }
            if (check == null || duplicates.isEmpty()) return result
            // 弹窗期间释放图库锁，回来后只在目标相册已变化时重查
            if (!check.confirm(duplicates.size, selected.size)) selected = selected.filterNot { it in duplicates }
        }
    }

    private fun fingerprints(
        candidates: List<GalleryImage>, reader: GalleryFingerprints, wanted: Set<Fingerprint>? = null,
    ): Map<String, Fingerprint> {
        val hidden = storageLocation == GalleryStorageLocation.Hidden
        val remaining = wanted?.toMutableSet()
        val hashes = mutableMapOf<String, Fingerprint>()
        for (batch in candidates.chunked(32)) {
            reader.caller.ensureActive()
            val unread = if (remaining == null) batch else batch.filter { image ->
                val cached = storage.protectedHashes[image.file] ?: return@filter true
                if (!hidden && (image.file.lastModified() != cached.modified || image.file.length() != cached.size)) return@filter true
                hashes[image.id] = cached.hash
                remaining.remove(cached.hash)
                false
            }
            if (remaining?.isEmpty() == true) break
            if (hidden && unread.isNotEmpty()) {
                val byFile = unread.associateBy { it.file }
                try {
                    RootGalleryFiles.readFiles(byFile.keys) { file, raw ->
                        reader.caller.ensureActive()
                        val image = byFile.getValue(file)
                        hashes[image.id] = (if (image.encrypted) GalleryEncryption.open(raw) else raw).use(reader::read)
                    }
                } catch (exception: CancellationException) {
                    throw exception
                } catch (_: Exception) {
                    // 批量读取中断时，剩余图片逐张重试
                }
            }
            for (image in unread) {
                reader.caller.ensureActive()
                try {
                    val hash = hashes[image.id] ?: openGalleryImage(image).use(reader::read)
                    hashes[image.id] = hash
                    if (hidden || image.encrypted) {
                        storage.sizes.remember(image.file, hash.size)
                        storage.protectedHashes[image.file] = if (hidden) CachedFingerprint(hash)
                        else CachedFingerprint(hash, image.file.lastModified(), image.file.length())
                    }
                    if (remaining != null && remaining.remove(hash) && remaining.isEmpty()) return hashes
                } catch (exception: CancellationException) {
                    throw exception
                } catch (_: Exception) {
                    continue
                }
            }
        }
        return hashes
    }

    suspend fun addEditedImage(
        destination: GalleryAlbum, imageId: String, crop: BackgroundCrop, name: String, check: GalleryDuplicateCheck?,
    ): GalleryImage? = withContext(Dispatchers.IO) {
        val albumId = destination.id
        val caller = currentCoroutineContext()
        var temporary: File? = null
        try {
            val edited = access<GalleryImage?>(null) {
                val album = albums.find { it.id == albumId && it.isPrivate == destination.isPrivate } ?: return@access null
                val source = album.images.find { it.id == imageId && !it.isVideo } ?: return@access null
                val id = UUID.randomUUID().toString()
                val file = if (check == null) newImageFile(imageDirectory, id, "png", album.isPrivate) else {
                    val protect = album.isPrivate || album.sensitive || source.sensitive || storageLocation == GalleryStorageLocation.Hidden
                    newImageFile(application.cacheDir.canonicalFile, id, "png", protect).also { temporary = it }
                }
                var saved = false
                try {
                    try {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        openGalleryImage(source).use { BitmapFactory.decodeStream(it, null, bounds) }
                        val runtime = Runtime.getRuntime()
                        val availableBytes = runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())
                        // 给解码、裁剪输出和编码过程预留内存
                        val pixelBudget = (availableBytes - 8L * 1024 * 1024).coerceAtLeast(0) / 16
                        if (pixelBudget < 1) return@access null
                        val maxSize = if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                            val scale = sqrt(pixelBudget.toDouble() / (bounds.outWidth.toLong() * bounds.outHeight)).coerceAtMost(1.0)
                            (maxOf(bounds.outWidth, bounds.outHeight) * scale).toInt().coerceAtLeast(1)
                        } else 2560
                        val image = decodeImageBitmap(source, maxSize) ?: return@access null
                        try {
                            val aspect = crop.ratio.aspect.takeIf { it > 0f } ?: crop.imageAspect(image)
                            val area = crop.selection ?: crop.area(image, aspect)
                            val rotated = crop.turns % 2 != 0
                            val width = (area.width * if (rotated) image.height else image.width).roundToInt().coerceAtLeast(1)
                            val height = (area.height * if (rotated) image.width else image.height).roundToInt().coerceAtLeast(1)
                            val bitmap = createBitmap(width, height)
                            try {
                                crop.drawArea(Canvas(bitmap), image, width.toFloat(), height.toFloat(), area, Paint(Paint.FILTER_BITMAP_FLAG))
                                writeImage(file) { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException() }
                            } finally {
                                bitmap.recycle()
                            }
                        } finally {
                            image.recycle()
                        }
                    } catch (_: OutOfMemoryError) {
                        return@access null
                    }
                    caller.ensureActive()
                    GalleryImage(id, imageName(name, "png"), "image/png", file, false, System.currentTimeMillis(),
                        sensitive = source.sensitive).also { image ->
                        if (check == null) updateAlbum(albumId) { it.copy(imagesInStorageOrder = listOf(image) + it.imagesInStorageOrder) }
                        saved = true
                    }
                } finally {
                    if (!saved) runCatching { deleteFile(file) }
                }
            }
            if (check == null || edited == null) return@withContext edited
            checkedWrite<GalleryImage, GalleryImage?>(
                destination, listOf(edited), check, null, GalleryImage::plainSize, { readImages(it, ::openGalleryImage) },
            ) {
                val source = albums.first { it.id == albumId }.images.find { it.id == imageId } ?: return@checkedWrite null
                val file = newImageFile(imageDirectory, edited.id, "png", destination.isPrivate)
                val copy = edited.copy(file = file, sensitive = source.sensitive)
                appendImages(albumId) {
                    writeAtomically(file) { output ->
                        val input = if (copy.encrypted == edited.encrypted) edited.file.inputStream() else openGalleryImage(edited)
                        input.use { if (it.copyTo(output) == 0L) throw IOException() }
                    }
                    add(copy)
                }
                copy
            }
        } finally {
            temporary?.delete()
        }
    }

    suspend fun setImageFlags(
        albumId: String, imageIds: Set<String>, pinned: Boolean? = null, sensitive: Boolean? = null,
    ): Boolean = access(false) {
        updateAlbum(albumId) { album ->
            if (imageIds.isEmpty()) return@updateAlbum null
            var matched = 0
            val images = album.imagesInStorageOrder.map { image ->
                if (image.id !in imageIds) image else {
                    matched++
                    image.copy(pinned = pinned ?: image.pinned, sensitive = sensitive ?: image.sensitive)
                }
            }
            if (matched == imageIds.size) album.copy(imagesInStorageOrder = images) else null
        }
    }

    suspend fun reorderImages(albumId: String, orderedIds: List<String>): Boolean = access(false) {
        updateAlbum(albumId) { album ->
            if (orderedIds.size != album.images.size || orderedIds.toSet().size != album.images.size) return@updateAlbum null
            val imagesById = album.images.associateBy { it.id }
            val ordered = orderedIds.map { imagesById[it] ?: return@updateAlbum null }
            if (ordered.asSequence().zipWithNext().any { (first, second) -> !first.pinned && second.pinned }) return@updateAlbum null
            if (ordered == album.images) album else album.copy(imageOrder = orderedIds.toList())
        }
    }

    suspend fun renameImage(albumId: String, imageId: String, name: String): Boolean = access(false) {
        val cleanName = name.trim().takeIf {
            it.isNotEmpty() && it != "." && it != ".." && it.none { char -> char == '/' || char == '\\' || char.isISOControl() }
        } ?: return@access false
        updateAlbum(albumId) { album ->
            if (album.images.none { it.id == imageId }) return@updateAlbum null
            album.copy(imagesInStorageOrder = album.imagesInStorageOrder.map {
                if (it.id == imageId) it.copy(name = imageName(cleanName, it.originalExtension)) else it
            })
        }
    }

    suspend fun deleteImages(albumId: String, imageIds: Set<String>): Boolean = access(false) {
        val album = state.value.orEmpty().firstOrNull { it.id == albumId } ?: return@access false
        val images = album.images.filter { it.id in imageIds }
        if (images.isEmpty()) return@access false
        val remaining = album.withoutImages(imageIds)
        if (!updateAlbum(albumId) { remaining }) return@access false
        images.forEach { deleteImageFile(it.file) }
        if (remaining.customCover == null) album.customCover?.let { deleteImageFile(it.file) }
        true
    }

    suspend fun moveImages(
        sourceAlbumId: String, sourceImages: List<GalleryImage>, destination: GalleryAlbum, check: GalleryDuplicateCheck?,
    ): GalleryTransferResult? = checkedWrite<GalleryImage, GalleryTransferResult?>(
        destination, sourceImages, check, null,
        size = { storage.sizes.knownSize(it.file) ?: it.plainSize },
        readIncoming = { candidates ->
            val hashes = fingerprints(candidates, this)
            candidates.associateWith { hashes[it.id] ?: throw IOException() }
        },
        includeVideos = sourceImages.any { it.isVideo },
    ) { selected ->
        if (selected.isEmpty() || sourceAlbumId == destination.id) return@checkedWrite null
        val current = albums
        val source = current.find { it.id == sourceAlbumId } ?: return@checkedWrite null
        val target = current.find { it.id == destination.id } ?: return@checkedWrite null
        val ids = selected.mapTo(hashSetOf()) { it.id }
        if (ids.size != selected.size || target.imagesInStorageOrder.any { it.id in ids }) return@checkedWrite null

        // 查重弹窗期间可能发生移动或加密转换，提交前重新核对整批图片
        val byId = source.imagesInStorageOrder.asSequence().filter { it.id in ids }.associateBy { it.id }
        val directory = imageDirectory
        val hidden = storageLocation == GalleryStorageLocation.Hidden
        val moving = selected.map { original ->
            val image = byId[original.id] ?: return@checkedWrite null
            val file = galleryChild(directory, image.file.name)
            if (image.file != original.file || file != image.file || !hidden && !file.isFile) return@checkedWrite null
            image
        }
        if (hidden) {
            val files = moving.mapTo(hashSetOf()) { it.file }
            if (RootGalleryFiles.existingFiles(files) != files) return@checkedWrite null
        }

        val remaining = source.withoutImages(ids).shuffleAfterCountChange(source.imagesInStorageOrder.size)
        val replacements = mutableMapOf<GalleryImage, GalleryImage>()
        val receiving = prepareAlbumFiles(
            target.copy(imagesInStorageOrder = moving + target.imagesInStorageOrder), directory, replacements,
        ).shuffleAfterCountChange(target.imagesInStorageOrder.size)
        val updated = current.map { album ->
            when (album.id) {
                sourceAlbumId -> remaining
                destination.id -> receiving
                else -> album
            }
        }
        val oldCover = source.customCover?.file?.takeIf { file -> remaining.customCover == null && moving.none { it.file == file } }
        val cleaned = if (replacements.isEmpty()) {
            commit(updated)
            oldCover?.let { deleteImageFile(it) }
            true
        } else commitFileConversion(storageLocation, updated, replacements, listOfNotNull(oldCover))
        storage.sizes.append(
            target.imagesInStorageOrder, receiving.imagesInStorageOrder, receiving.imagesInStorageOrder.subList(0, moving.size),
        )
        GalleryTransferResult(moving.size, sourceImages.size - moving.size, cleanupPending = !cleaned)
    }

    suspend fun saveImageToDocument(albumId: String, imageId: String?, destination: Uri): Boolean = access(false, readOnly = true) {
        val source = state.value.orEmpty().find { it.id == albumId }?.images?.find { it.id == imageId } ?: return@access false
        val file = galleryChild(imageDirectory, source.file.name)
        if (file != source.file) return@access false
        copyImageToDocument(application, source, destination)
    }

    suspend fun findDuplicates(albumId: String): GalleryDuplicates? = access(null, readOnly = true) {
        val images = albums.find { it.id == albumId }?.images ?: return@access null
        val caller = currentCoroutineContext()
        val hidden = storageLocation == GalleryStorageLocation.Hidden
        // 加密分块可能不同，只对全为明文的本地相册按文件大小预筛
        val candidates = if (hidden || images.any { it.encrypted }) images else {
            val sizes = images.associateWith {
                caller.ensureActive()
                it.file.length().also { size -> storage.sizes.remember(it.file, size) }
            }
            val counts = sizes.values.groupingBy { it }.eachCount()
            images.filter { sizes.getValue(it).let { size -> size == 0L || counts.getValue(size) > 1 } }
        }
        val hashes = fingerprints(candidates, GalleryFingerprints(caller))
        if (images.isNotEmpty() && candidates.size == images.size && hashes.isEmpty()) return@access null
        val groups = hashes.keys.groupBy { hashes.getValue(it) }.values.filter { it.size > 1 }
        GalleryDuplicates(groups, candidates.size - hashes.size)
    }

    suspend fun exportAlbum(
        albumId: String, directoryUri: Uri, selectedIds: List<String>?, onProgress: (completed: Int, total: Int) -> Unit,
    ): Boolean = access(false, readOnly = true) {
        val album = albums.find { it.id == albumId } ?: return@access false
        // 整册导出为 ZIP，多选保存按显示顺序逐个写入原文件
        val images = if (selectedIds == null) album.imagesInStorageOrder else {
            val byId = album.images.associateBy { it.id }
            selectedIds.map { byId[it] ?: return@access false }
        }
        if (images.isEmpty() || !DocumentsContract.isTreeUri(directoryUri)) return@access false
        val caller = currentCoroutineContext()
        onProgress(0, images.size)
        caller.ensureActive()
        val directoryId = DocumentsContract.getTreeDocumentId(directoryUri)
        val directory = DocumentsContract.buildDocumentUriUsingTree(directoryUri, directoryId)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(directoryUri, directoryId)
        val names = GalleryExportNames()
        resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (cursor.moveToNext()) {
                caller.ensureActive()
                val name = cursor.getString(column) ?: continue
                if (selectedIds != null || name.endsWith(".zip", ignoreCase = true)) names.reserve(name)
            }
        } ?: return@access false

        fun writeDocument(name: String, mime: String, write: (OutputStream) -> Unit) {
            caller.ensureActive()
            val target = DocumentsContract.createDocument(resolver, directory, mime, name) ?: throw IOException()
            var finished = false
            try {
                caller.ensureActive()
                val output = resolver.openOutputStream(target, "w") ?: throw IOException()
                output.use(write)
                caller.ensureActive()
                finished = true
            } finally {
                if (!finished) runCatching { DocumentsContract.deleteDocument(resolver, target) }
            }
        }

        fun readImages(write: (GalleryImage, InputStream) -> Unit) {
            var completed = 0
            fun read(image: GalleryImage, input: InputStream) {
                input.use { write(image, it) }
                onProgress(++completed, images.size)
            }
            if (storageLocation == GalleryStorageLocation.Hidden) {
                RootGalleryFiles.readFiles(images.map { it.file }) { file, raw ->
                    caller.ensureActive()
                    val image = images[completed]
                    if (image.file != file) throw IOException()
                    read(image, if (image.encrypted) GalleryEncryption.open(raw) else raw)
                }
                if (completed != images.size) throw IOException()
            } else {
                val folder = imageDirectory
                for (image in images) {
                    caller.ensureActive()
                    if (galleryChild(folder, image.file.name) != image.file) throw IOException()
                    read(image, openGalleryImage(image))
                }
            }
        }

        if (selectedIds == null) {
            writeDocument(names.unique(album.name, "zip", "album"), "application/zip") { output ->
                GalleryZip(output, caller).use { archive -> readImages(archive::add) }
            }
        } else {
            val buffer = ByteArray(128 * 1024)
            readImages { image, input ->
                val name = names.unique(image.name.substringBeforeLast('.'), image.originalExtension, "image")
                writeDocument(name, image.mime) { output ->
                    var written = 0L
                    while (true) {
                        caller.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        written += count
                    }
                    if (written == 0L) throw IOException()
                }
            }
        }
        true
    }

    private suspend fun <T> access(
        fallback: T, readOnly: Boolean = false, retryMigration: Boolean = false, operation: suspend () -> T,
    ): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            val before = state.value
            try {
                val canWrite = recoverMigration(retry = retryMigration, deferCleanup = readOnly && !retryMigration && state.value == null)
                checkStorageAccess(storageLocation)
                if (storageLocation == GalleryStorageLocation.Storage) runCatching { ensureNoMedia(directory) }
                refreshSharedImages()
                val cleanupReady = try {
                    recoverFileConversion(storageLocation)
                    true
                } catch (exception: Exception) {
                    Log.w("GalleryEncryption", "Gallery encryption cleanup pending", exception)
                    false
                }
                if (cleanupReady) try {
                    if (state.value == null || storage.encryptionUpgradePending) {
                        upgradePrivateFiles(storageLocation, recover = false)
                    }
                    storage.encryptionUpgradePending = false
                } catch (exception: Exception) {
                    storage.encryptionUpgradePending = true
                    Log.w("GalleryEncryption", "Gallery encryption upgrade pending", exception)
                }
                if (state.value == null) state.value = readIndex()
                if ((canWrite && cleanupReady && !conversionJournal(storageLocation).exists()) || readOnly) operation() else fallback
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                if (retryMigration) Log.w("GalleryMigration", "Migration failed: ${exception.javaClass.simpleName}")
                fallback
            } finally {
                if (before !== state.value) {
                    if ((storageLocation == GalleryStorageLocation.Storage) != (storage.observer != null)) refreshSharedImages()
                    val indexed = storage.sizes.images
                    if (indexed != null && albums.none { it.imagesInStorageOrder === indexed }) storage.sizes.reset()
                    runCatching { GalleryThumbnailCache.update(application, storageLocation, albums, before) }
                        .onFailure { Log.w("GalleryThumbnailCache", "Thumbnail cache update failed", it) }
                }
            }
        }
    }

    private fun refreshSharedImages() {
        val observer = storage.observer
        if (observer != null) {
            val changed = if (storageLocation == GalleryStorageLocation.Storage) observer.takeChanges() else null
            if (changed != null) {
                for (file in changed) {
                    storage.sizes.refresh(file, encrypted = file.extension == GalleryEncryption.extension)
                    storage.protectedHashes.remove(file)
                }
                return
            }
            observer.stopWatching()
            storage.observer = null
            storage.sizes.reset(clearLengths = true)
            storage.protectedHashes.clear()
        }
        if (storageLocation == GalleryStorageLocation.Storage) {
            runCatching {
                val images = imageDirectory
                if (images.isDirectory) storage.observer = SharedImageObserver(images).also { it.startWatching() }
            }.onFailure { Log.w("GalleryStore", "Cannot watch shared gallery", it) }
            if (storage.observer == null) storage.sizes.reset(clearLengths = true)
        }
    }

    @Suppress("DEPRECATION")
    private fun directory(location: GalleryStorageLocation): File = when (location) {
        GalleryStorageLocation.App -> galleryChild(application.filesDir.canonicalFile, privateDirectory.name)
        GalleryStorageLocation.Storage -> galleryChild(Environment.getExternalStorageDirectory().canonicalFile, "Meowra")
        GalleryStorageLocation.Hidden -> RootGalleryFiles.directory
    }

    fun albumBytes(location: GalleryStorageLocation): Long {
        checkStorageAccess(location)
        if (location == GalleryStorageLocation.Hidden) return RootGalleryFiles.storageBytes()
        val root = directory(location)
        return galleryChild(root, "albums.json").length() + galleryChild(root, "images").storageBytes()
    }

    private fun ensureNoMedia(directory: File) {
        val marker = galleryChild(directory, MediaStore.MEDIA_IGNORE_FILENAME)
        if (!marker.isFile) writeAtomically(marker) {}
    }

    private fun galleryChild(parent: File, name: String): File {
        val file = File(parent, name)
        if (file.name != name || name.isEmpty() || name == "." || name == ".." || '\\' in name) throw IOException()
        if (!RootGalleryFiles.contains(file) && (Files.isSymbolicLink(file.toPath()) || file.canonicalFile != file.absoluteFile)) throw IOException()
        return file
    }

    private fun deleteFile(file: File): Boolean = if (RootGalleryFiles.contains(file)) RootGalleryFiles.delete(file) else file.delete()

    private fun deleteImageFile(file: File) {
        runCatching {
            val images = imageDirectory
            if (file.parentFile == images) deleteFile(galleryChild(images, file.name))
        }
    }

    private fun checkStorageAccess(location: GalleryStorageLocation) {
        if (location == GalleryStorageLocation.Hidden && storage.rootAvailable != true) throw IOException()
        if (location != GalleryStorageLocation.Storage) return
        if (!SystemUtil.hasStoragePermission(application) || Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED) {
            throw IOException()
        }
    }

    private fun moveAlbums(from: GalleryStorageLocation, targetLocation: GalleryStorageLocation, switchLocation: Boolean): GalleryTransferResult {
        var phaseStartedAt = System.nanoTime()
        fun logPhase(phase: String) {
            val now = System.nanoTime()
            Log.d("GalleryMigration", "$from -> $targetLocation: $phase in ${(now - phaseStartedAt) / 1_000_000} ms")
            phaseStartedAt = now
        }
        checkStorageAccess(from)
        checkStorageAccess(targetLocation)
        if (migrationJournal.exists()) throw IOException()
        upgradePrivateFiles(from)
        upgradePrivateFiles(targetLocation)
        val sourceDirectory = directory(from)
        if (from == GalleryStorageLocation.Storage && sourceDirectory.isDirectory) runCatching { ensureNoMedia(sourceDirectory) }
        val sourceIndex = galleryChild(sourceDirectory, "albums.json")
        val sourceContent = readIndexContent(sourceIndex)
        val sourceIndexHash = sourceContent?.let(::checksum).orEmpty()
        val source = readIndex(sourceDirectory, validateFiles = true, checkHiddenFiles = !switchLocation, bytes = sourceContent)
        val destination = directory(targetLocation)
        val targetIndex = galleryChild(destination, "albums.json")
        val targetContent = readIndexContent(targetIndex)
        val previousIndexHash = targetContent?.let(::checksum).orEmpty()
        val existing = readIndex(destination, validateFiles = true, bytes = targetContent)
        logPhase("indexes read and checked")
        val (moving, staying) = if (switchLocation) source to emptyList() else {
            val names = existing.map { it.name }.toMutableList()
            source.partition { album ->
                if (names.any { it.equals(album.name, ignoreCase = true) }) false else {
                    names.add(album.name)
                    true
                }
            }
        }
        val result = GalleryTransferResult(moving.size, staying.size)
        if (!switchLocation && moving.isEmpty()) {
            if (targetLocation == GalleryStorageLocation.Storage && destination.isDirectory) runCatching { ensureNoMedia(destination) }
            return result
        }
        val existingIds = existing.mapTo(mutableSetOf()) { it.id }
        val existingImages = existing.flatMap { album -> album.imagesInStorageOrder + listOfNotNull(album.customCover) }
        val fileNames = existingImages.mapTo(mutableSetOf()) { it.file.name }
        val names = existing.mapTo(mutableSetOf()) { it.name.lowercase() }
        val replacements = mutableMapOf<File, File>()
        val imageTarget = galleryChild(destination, "images")
        val albums = existing + moving.map { album ->
            val id = if (existingIds.add(album.id)) album.id else UUID.randomUUID().toString().also { existingIds.add(it) }
            var name = album.name
            if (switchLocation) {
                var suffix = 2
                while (!names.add(name.lowercase())) name = "${album.name} (${suffix++})"
            }
            val images = album.imagesInStorageOrder + listOfNotNull(album.customCover)
            for (image in images) {
                if (image.file in replacements) continue
                var fileName = image.file.name
                while (!fileNames.add(fileName)) fileName = "${UUID.randomUUID()}.${image.file.extension}"
                replacements[image.file] = galleryChild(imageTarget, fileName)
            }
            album.copy(
                id = id,
                name = name,
                imagesInStorageOrder = album.imagesInStorageOrder.map { it.copy(file = replacements.getValue(it.file)) },
                customCover = album.customCover?.let { it.copy(file = replacements.getValue(it.file)) },
            )
        }
        val sourceHashes = fileChecksums(replacements.keys)
        val targetHashes = fileChecksums(replacements.values)
        logPhase("checked files for ${replacements.size} planned copies")
        val newFiles = mutableSetOf<String>()
        val sourceImages = JSONObject()
        val targetImages = JSONObject()
        for ((original, target) in replacements) {
            val hash = sourceHashes[original] ?: throw IOException()
            sourceImages.put(original.name, hash)
            targetImages.put(target.name, hash)
            val targetHash = targetHashes[target]
            if (targetHash == null) newFiles.add(target.name)
            else if (hash != targetHash) throw IOException()
        }
        val content = encodeIndex(albums)
        val retainedFiles = staying.flatMap { it.imagesInStorageOrder + listOfNotNull(it.customCover) }.mapTo(mutableSetOf()) { it.file }
        val pending = JSONObject().put("id", UUID.randomUUID().toString())
            .put("from", from.name)
            .put("target", targetLocation.name)
            .put("switchLocation", switchLocation)
            .put("sourceIndexHash", sourceIndexHash)
            .put("sourceImages", sourceImages)
            .put("targetImages", targetImages)
            .put("newFiles", JSONArray(newFiles))
            .put("removedFiles", JSONArray(replacements.keys.filterNot { it in retainedFiles }.map { it.name }))
            .put("previousIndexHash", previousIndexHash)
            .put("indexHash", checksum(content))
        if (!switchLocation) pending.put("sourceRemaining", encodeIndex(staying).decodeToString())
        if (targetLocation == GalleryStorageLocation.Storage) ensureNoMedia(destination)
        // 先记录预计写入的文件，再发布目标索引，进程退出后可据此恢复迁移
        writeAtomically(migrationJournal) { it.write(pending.toString().encodeToByteArray()) }
        logPhase("journal prepared for ${replacements.size} files (${newFiles.size} new)")
        try {
            var copiedBytes = 0L
            if (targetLocation == GalleryStorageLocation.Hidden) {
                if (targetHashes.isNotEmpty() && RootGalleryFiles.checksums(targetHashes.keys) != targetHashes) throw IOException()
                val copies = replacements.filterValues { it.name in newFiles }.mapValues { (original, target) ->
                    target to sourceHashes.getValue(original)
                }
                copiedBytes = RootGalleryFiles.copyFrom(copies)
            } else {
                fun needsCopy(original: File): Boolean {
                    val target = replacements.getValue(original)
                    if (target.exists()) {
                        if (!target.isFile || checksum(target) != sourceHashes.getValue(original)) throw IOException()
                        return false
                    }
                    if (target.name !in newFiles) throw IOException()
                    return true
                }
                fun copy(original: File, input: InputStream) {
                    val target = replacements.getValue(original)
                    if (target.exists()) throw IOException()
                    writeAtomically(target) { output ->
                        val digest = MessageDigest.getInstance("SHA-256")
                        copiedBytes += DigestInputStream(input, digest).copyTo(output, 64 * 1024)
                        if (encodeHash(digest.digest()) != sourceHashes.getValue(original)) throw IOException()
                    }
                }
                if (from == GalleryStorageLocation.Hidden) {
                    RootGalleryFiles.readFiles(replacements.keys.filter(::needsCopy), ::copy)
                } else {
                    for (original in replacements.keys) {
                        if (needsCopy(original)) openGalleryFile(original).use { copy(original, it) }
                    }
                }
            }
            logPhase("files copied and verified ($copiedBytes bytes copied)")
            if (indexChecksum(sourceIndex) != sourceIndexHash || indexChecksum(targetIndex) != previousIndexHash) throw IOException()
            writeAtomically(targetIndex) { it.write(content) }
            logPhase("target index committed")
            val completed = finishMove(from, targetLocation, albums, pending)
            logPhase(if (completed) "source cleaned up" else "source cleanup pending")
            return result.copy(cleanupPending = !completed)
        } catch (exception: Exception) {
            logPhase("migration interrupted (${exception.javaClass.simpleName})")
            recoverMigration(retry = true)
            if (switchLocation && storageLocation == targetLocation) {
                return result.copy(cleanupPending = migrationJournal.exists())
            }
            throw exception
        }
    }

    private fun recoverMigration(retry: Boolean, deferCleanup: Boolean = false): Boolean {
        if (!migrationJournal.exists()) {
            storage.migrationRecovery = null
            return true
        }
        if (!retry) storage.migrationRecovery?.let { return it }
        val startedAt = System.nanoTime()
        val canWrite = try {
            val pending = JSONObject(migrationJournal.readText())
            val from = GalleryStorageLocation.valueOf(pending.getString("from"))
            val target = if (pending.has("target")) GalleryStorageLocation.valueOf(pending.getString("target"))
                else if (from == GalleryStorageLocation.App) GalleryStorageLocation.Storage else GalleryStorageLocation.App
            val hiddenMove = from == GalleryStorageLocation.Hidden || target == GalleryStorageLocation.Hidden
            if (hiddenMove) {
                when (storage.rootAvailable) {
                    null -> return false
                    false -> return migrationJournal.delete()
                    true -> Unit
                }
            }
            val switchLocation = pending.getBoolean("switchLocation")
            val migrationId = pending.optString("id")
            val locationCommitted = switchLocation && storageLocation == target &&
                (migrationId.isEmpty() || migrationId == preferences.getString("gallery_committed_migration", null))
            if (locationCommitted || pending.optBoolean("sourceCommitted")) {
                if (deferCleanup && hiddenMove) {
                    scope.launch { access(Unit, readOnly = true, retryMigration = true) {} }
                } else {
                    if (hiddenMove) runCatching { RootGalleryFiles.prepare() }
                    clearMigratedSource(from, pending)
                }
                true
            } else if (switchLocation && storageLocation != from) {
                migrationJournal.delete()
            } else {
                if (hiddenMove) RootGalleryFiles.prepare()
                checkStorageAccess(from)
                checkStorageAccess(target)
                val sourceIndex = galleryChild(directory(from), "albums.json")
                val destination = directory(target)
                val targetIndex = galleryChild(destination, "albums.json")
                val imageTarget = galleryChild(destination, "images")
                val targetImages = pending.getJSONObject("targetImages")
                val hash = indexChecksum(targetIndex)
                if (hash == pending.getString("indexHash")) {
                    if (switchLocation && indexChecksum(sourceIndex) != pending.getString("sourceIndexHash")) throw IOException()
                    val files = targetImages.keys().asSequence().map { galleryChild(imageTarget, it) }.toList()
                    val hashes = fileChecksums(files)
                    if (files.any { hashes[it] != targetImages.getString(it.name) }) throw IOException()
                    finishMove(from, target, readIndex(destination, validateFiles = true), pending)
                    true
                } else {
                    if (indexChecksum(sourceIndex) != pending.getString("sourceIndexHash")) throw IOException()
                    if (hash == pending.getString("previousIndexHash")) {
                        val newFiles = pending.getJSONArray("newFiles")
                        val files = List(newFiles.length()) { galleryChild(imageTarget, newFiles.getString(it)) }
                        val hashes = fileChecksums(files)
                        deleteFiles(files.filter { hashes[it] == targetImages.getString(it.name) })
                    }
                    migrationJournal.delete()
                }
            }
        } catch (exception: Exception) {
            Log.w("GalleryMigration", "Journal recovery failed: ${exception.javaClass.simpleName}")
            false
        } finally {
            Log.d("GalleryMigration", "Journal checked in ${(System.nanoTime() - startedAt) / 1_000_000} ms")
        }
        storage.migrationRecovery = canWrite.takeIf { migrationJournal.exists() }
        return canWrite
    }

    private fun finishMove(from: GalleryStorageLocation, target: GalleryStorageLocation, albums: List<GalleryAlbum>, pending: JSONObject): Boolean {
        checkStorageAccess(from)
        val sourceDirectory = directory(from)
        val file = galleryChild(sourceDirectory, "albums.json")
        val before = pending.getString("sourceIndexHash")
        val actual = indexChecksum(file)
        if (pending.getBoolean("switchLocation")) {
            if (actual != before) throw IOException()
            if (!preferences.edit().putString("gallery_storage_location", target.name).apply {
                    putString("gallery_committed_migration", pending.optString("id"))
                    if (target == GalleryStorageLocation.Hidden) putString("gallery_location_before_hidden", from.name)
                    if (from == GalleryStorageLocation.Hidden) remove("gallery_location_before_hidden")
                }.commit()) throw IOException()
            Snapshot.withMutableSnapshot {
                storage.location.value = target
                state.value = albums
            }
        } else {
            val remaining = pending.getString("sourceRemaining").encodeToByteArray()
            val after = checksum(remaining)
            if (actual != before && actual != after) throw IOException()
            if (actual != after) writeAtomically(file) { it.write(remaining) }
            pending.put("sourceCommitted", true)
            writeAtomically(migrationJournal) { it.write(pending.toString().encodeToByteArray()) }
            state.value = if (storageLocation == target) albums else readIndex(sourceDirectory)
        }
        val cleared = clearMigratedSource(from, pending)
        storage.migrationRecovery = if (cleared) null else true
        return cleared
    }

    private fun clearMigratedSource(location: GalleryStorageLocation, pending: JSONObject): Boolean =
        runCatching {
            checkStorageAccess(location)
            val source = directory(location)
            val sourceIndex = galleryChild(source, "albums.json")
            val switched = pending.getBoolean("switchLocation")
            val hiddenMove = location == GalleryStorageLocation.Hidden || pending.optString("target") == GalleryStorageLocation.Hidden.name
            val hash = if (switched) pending.getString("sourceIndexHash") else checksum(pending.getString("sourceRemaining").encodeToByteArray())
            val sourceImages = pending.getJSONObject("sourceImages")
            val images = galleryChild(source, "images")
            val removed = pending.getJSONArray("removedFiles")
            val files = List(removed.length()) { galleryChild(images, removed.getString(it)) }
            val hiddenHashes = if (location == GalleryStorageLocation.Hidden) fileChecksums(listOf(sourceIndex) + files) else null
            val currentHash = if (hiddenHashes != null) hiddenHashes[sourceIndex].orEmpty() else indexChecksum(sourceIndex)
            if (currentHash == hash || (switched && currentHash.isEmpty())) {
                val hashes = hiddenHashes?.minus(sourceIndex) ?: fileChecksums(files)
                if (hashes.any { (image, actual) -> actual != sourceImages.getString(image.name) } || indexChecksum(sourceIndex) != currentHash) {
                    return@runCatching !hiddenMove && migrationJournal.delete()
                }
                if (switched && currentHash.isNotEmpty() && !deleteFile(sourceIndex)) throw IOException()
                deleteFiles(hashes.keys)
            } else if (hiddenMove) {
                return@runCatching false
            }
            migrationJournal.delete()
        }.getOrDefault(false)

    private fun deleteFiles(files: Collection<File>) {
        val (hidden, local) = files.partition(RootGalleryFiles::contains)
        RootGalleryFiles.delete(hidden)
        for (file in local) if (!file.delete() && file.exists()) throw IOException()
    }

    private fun fileChecksums(files: Collection<File>): Map<File, String> {
        val (hidden, local) = files.partition(RootGalleryFiles::contains)
        return buildMap {
            putAll(RootGalleryFiles.checksums(hidden))
            for (file in local) {
                if (!file.exists()) continue
                if (!file.isFile) throw IOException()
                put(file, checksum(file))
            }
        }
    }

    private fun indexChecksum(file: File): String = fileChecksums(listOf(file))[file].orEmpty()

    private fun checksum(bytes: ByteArray): String = encodeHash(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun encodeHash(hash: ByteArray): String = Base64.encodeToString(hash, Base64.NO_WRAP)

    private fun checksum(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        openGalleryFile(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return encodeHash(digest.digest())
    }

    private fun updateAlbum(albumId: String, update: (GalleryAlbum) -> GalleryAlbum?): Boolean {
        val current = state.value.orEmpty()
        val album = current.firstOrNull { it.id == albumId } ?: return false
        val updated = update(album) ?: return false
        val changed = updated.shuffleAfterCountChange(album.imagesInStorageOrder.size)
        if (album != changed) commit(current.map { if (it.id == albumId) changed else it })
        return true
    }

    private fun GalleryAlbum.withoutImages(imageIds: Set<String>): GalleryAlbum {
        val clearCover = coverImageId?.let { it in imageIds } == true
        return copy(
            imagesInStorageOrder = imagesInStorageOrder.filterNot { it.id in imageIds },
            coverImageId = coverImageId.takeUnless { clearCover },
            customCover = customCover.takeUnless { clearCover },
            imageOrder = imageOrder.filterNot { it in imageIds },
        )
    }

    private fun GalleryAlbum.shuffleAfterCountChange(previousCount: Int): GalleryAlbum {
        if (!randomAlbum || imagesInStorageOrder.size == previousCount) return this
        val (pinned, unpinned) = imagesInStorageOrder.partition { it.pinned }
        return copy(imageOrder = (pinned.shuffled() + unpinned.shuffled()).map { it.id })
    }

    private fun appendImages(albumId: String, load: MutableList<GalleryImage>.(Boolean) -> Unit): Int {
        val album = albums.find { it.id == albumId } ?: return 0
        val images = mutableListOf<GalleryImage>()
        try {
            images.load(album.isPrivate)
            if (images.isNotEmpty()) {
                val updated = images.asReversed() + album.imagesInStorageOrder
                updateAlbum(albumId) { it.copy(imagesInStorageOrder = updated) }
                storage.sizes.append(album.imagesInStorageOrder, updated, images)
            }
        } catch (exception: Exception) {
            images.forEach { runCatching { deleteFile(it.file) } }
            throw exception
        }
        return images.size
    }

    private fun copyMedia(name: String, type: String, encrypted: Boolean, duration: Long = 0L, open: () -> InputStream?): GalleryImage {
        val map = MimeTypeMap.getSingleton()
        val originalExtension = name.substringAfterLast('.', "").lowercase()
        val originalMime = map.getMimeTypeFromExtension(originalExtension)
        val extension = (originalExtension.takeIf {
            originalMime == type || (type.startsWith("video/") && originalMime?.startsWith("video/") == true)
        } ?: map.getExtensionFromMimeType(type)?.lowercase() ?: type.substringAfter('/').removePrefix("x-"))
            .takeIf { it != GalleryEncryption.extension && it.matches(Regex("[a-z0-9]{1,12}")) }
            ?: if (type.startsWith("video/")) "video" else "img"

        val id = UUID.randomUUID().toString()
        val cleanName = name.substringAfterLast('/').substringAfterLast('\\').filterNot { it.isISOControl() }.trim()
        val file = newImageFile(imageDirectory, id, extension, encrypted)
        var size = 0L
        writeImage(file) { output ->
            (open() ?: throw IOException()).use { stream ->
                size = stream.copyTo(output, 64 * 1024)
                if (size == 0L) throw IOException()
            }
        }
        storage.sizes.remember(file, size)
        val image = GalleryImage(id, imageName(cleanName.ifEmpty { id }, extension), type, file, false, System.currentTimeMillis())
        return if (image.isVideo) image.copy(durationMillis = duration.takeIf { it > 0 } ?: image.videoDuration()) else image
    }

    private fun newImageFile(images: File, id: String, extension: String, encrypted: Boolean): File =
        galleryChild(images, "$id.${if (encrypted) GalleryEncryption.extension else extension}")

    private fun writeImage(file: File, journaled: Boolean = false, write: (OutputStream) -> Unit) {
        val encode: (OutputStream) -> Unit = { output ->
            if (file.extension == GalleryEncryption.extension) GalleryEncryption.encrypt(output, write)
            else write(output)
        }
        if (journaled && !RootGalleryFiles.contains(file)) {
            if (!file.createNewFile()) throw IOException()
            file.outputStream().use {
                encode(it)
                it.fd.sync()
            }
        } else {
            writeAtomically(file, encode)
        }
    }

    private fun prepareAlbumFiles(
        album: GalleryAlbum,
        imageDirectory: File,
        replacements: MutableMap<GalleryImage, GalleryImage>,
    ): GalleryAlbum {
        fun convert(image: GalleryImage): GalleryImage = if (image.encrypted == album.isPrivate) image else replacements.getOrPut(image) {
            image.copy(file = newImageFile(imageDirectory, UUID.randomUUID().toString(), image.originalExtension, album.isPrivate))
        }
        return album.copy(imagesInStorageOrder = album.imagesInStorageOrder.map(::convert), customCover = album.customCover?.let(::convert))
    }

    private fun upgradePrivateFiles(location: GalleryStorageLocation, recover: Boolean = true) {
        if (recover) recoverFileConversion(location)
        val directory = directory(location)
        val current = if (location == storageLocation) state.value ?: readIndex(directory) else readIndex(directory)
        val images = galleryChild(directory, "images")
        val replacements = mutableMapOf<GalleryImage, GalleryImage>()
        val updated = current.map { if (it.isPrivate) prepareAlbumFiles(it, images, replacements) else it }
        if (replacements.isNotEmpty()) commitFileConversion(location, updated, replacements)
        else if (location == storageLocation && state.value == null) state.value = current
    }

    private fun conversionJournal(location: GalleryStorageLocation): File =
        galleryChild(application.filesDir.canonicalFile, "gallery-encryption-${location.name}.json")

    private fun commitFileConversion(
        location: GalleryStorageLocation,
        albums: List<GalleryAlbum>,
        replacements: Map<GalleryImage, GalleryImage>,
        retired: List<File> = emptyList(),
    ): Boolean {
        val directory = directory(location)
        val index = galleryChild(directory, "albums.json")
        val journal = conversionJournal(location)
        if (migrationJournal.exists() || journal.exists()) throw IOException()
        val contents = encodeIndex(albums)
        if (replacements.isEmpty()) {
            writeAtomically(index) { it.write(contents) }
            if (location == storageLocation) state.value = albums
            return true
        }
        val retained = albums.flatMap { it.imagesInStorageOrder + listOfNotNull(it.customCover) }.mapTo(mutableSetOf()) { it.file }
        val before = indexChecksum(index)
        val pending = JSONObject().put("before", before).put("after", checksum(contents))
            .put("new", JSONArray(replacements.values.map { it.file.name }))
            .put("retired", JSONArray((replacements.keys.map { it.file } + retired).distinct().filterNot { it in retained }.map { it.name }))
        // 先记录新旧文件，再发布索引，退出后按索引对应的版本清理
        writeAtomically(journal) { it.write(pending.toString().encodeToByteArray()) }
        try {
            for ((original, replacement) in replacements) {
                openGalleryImage(original).use { input ->
                    writeImage(replacement.file, journaled = true) {
                        val size = input.copyTo(it, 64 * 1024)
                        if (size == 0L) throw IOException()
                        storage.sizes.remember(replacement.file, size)
                    }
                }
            }
            if (indexChecksum(index) != before) throw IOException()
            writeAtomically(index) { it.write(contents) }
            if (location == storageLocation) state.value = albums
        } catch (exception: Exception) {
            runCatching { recoverFileConversion(location) }.onFailure { exception.addSuppressed(it) }
            throw exception
        }
        return runCatching { recoverFileConversion(location) }
            .onFailure { Log.w("GalleryEncryption", "Gallery encryption cleanup pending", it) }.isSuccess
    }

    private fun recoverFileConversion(location: GalleryStorageLocation) {
        val journal = conversionJournal(location)
        if (!journal.exists()) return
        val pending = JSONObject(journal.readText())
        val directory = directory(location)
        val index = galleryChild(directory, "albums.json")
        val files = when (indexChecksum(index)) {
            pending.getString("before") -> pending.getJSONArray("new")
            pending.getString("after") -> pending.getJSONArray("retired")
            else -> throw IOException()
        }
        val images = galleryChild(directory, "images")
        deleteFiles(List(files.length()) { galleryChild(images, files.getString(it)) })
        if (!journal.delete()) throw IOException()
    }

    private fun readIndexContent(file: File): ByteArray? {
        if (RootGalleryFiles.contains(file)) return RootGalleryFiles.readIndex(file)
        if (!file.exists()) return null
        if (!file.isFile) throw IOException()
        return file.readBytes()
    }

    private fun readIndex(
        directory: File = this.directory,
        validateFiles: Boolean = false,
        checkHiddenFiles: Boolean = validateFiles,
        bytes: ByteArray? = readIndexContent(galleryChild(directory, "albums.json")),
    ): List<GalleryAlbum> {
        if (bytes == null) return emptyList()
        val imagesDirectory = galleryChild(directory, "images")
        val saved = JSONArray(bytes.decodeToString())
        val albums = List(saved.length()) { albumIndex ->
            val album = saved.getJSONObject(albumIndex)
            val savedImages = album.getJSONArray("images")
            val images = (0 until savedImages.length()).mapNotNull {
                readImage(savedImages.getJSONObject(it), imagesDirectory, validateFiles)
            }
            val cover = (album.optJSONObject("customCover") ?: album.optJSONObject("importedCover"))?.let {
                readImage(it, imagesDirectory, validateFiles)
            }
            GalleryAlbum(
                id = album.getString("id"),
                name = album.getString("name"),
                imagesInStorageOrder = images,
                coverImageId = album.optString("coverImageId").takeIf { it.isNotEmpty() },
                customCover = cover,
                imageOrder = album.optJSONArray("imageOrder")?.let { order -> List(order.length()) { order.optString(it) } }.orEmpty(),
                randomBrowse = album.optBoolean("randomBrowse"),
                randomAlbum = album.optBoolean("randomAlbum"),
                sensitive = album.optBoolean("sensitive"),
                isPrivate = album.optBoolean("private") || images.any { it.encrypted } || cover?.encrypted == true,
            )
        }
        if (checkHiddenFiles && RootGalleryFiles.contains(imagesDirectory)) {
            val files = albums.flatMap { it.imagesInStorageOrder + listOfNotNull(it.customCover) }.map { it.file }.toSet()
            if (RootGalleryFiles.existingFiles(files) != files) throw IOException()
        }
        return albums
    }

    private fun readImage(image: JSONObject, imagesDirectory: File, validateFile: Boolean): GalleryImage? {
        val name = image.getString("file")
        val file = File(imagesDirectory, name)
        var info: BasicFileAttributes? = null
        val validFile = imageFileName.matches(name) && if (RootGalleryFiles.contains(file)) {
            true
        } else {
            val regular = try {
                info = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                info.isRegularFile
            } catch (_: IOException) {
                (file.isFile || !file.exists()) && !Files.isSymbolicLink(file.toPath())
            }
            regular && file.canonicalFile == file.absoluteFile
        }
        if (!validFile) {
            if (validateFile) throw IOException()
            return null
        }
        if (info != null && file.extension != GalleryEncryption.extension) storage.sizes.remember(file, info.size())
        return GalleryImage(
            image.getString("id"),
            image.getString("name"),
            image.getString("mime"),
            file,
            image.optBoolean("pinned"),
            image.optLong("savedAtMillis").takeIf { it > 0 } ?: info?.lastModifiedTime()?.toMillis()
                ?: if (RootGalleryFiles.contains(file)) 0L else file.lastModified(),
            sensitive = image.optBoolean("sensitive"),
            durationMillis = image.optLong("durationMillis").coerceAtLeast(0L),
        )
    }

    private fun GalleryImage.toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("mime", mime).put("file", file.name)
        .put("pinned", pinned).put("savedAtMillis", savedAtMillis).put("sensitive", sensitive)
        .apply { if (isVideo) put("durationMillis", durationMillis) }

    private fun commit(albums: List<GalleryAlbum>) {
        writeAtomically(index) { it.write(encodeIndex(albums)) }
        state.value = albums
    }

    private fun encodeIndex(albums: List<GalleryAlbum>): ByteArray {
        val saved = JSONArray()
        albums.forEach { album ->
            val images = JSONArray()
            album.imagesInStorageOrder.forEach { images.put(it.toJson()) }
            saved.put(JSONObject().put("id", album.id).put("name", album.name).put("images", images)
                .put("coverImageId", album.coverImageId).put("customCover", album.customCover?.toJson())
                .put("randomBrowse", album.randomBrowse).put("randomAlbum", album.randomAlbum).put("sensitive", album.sensitive)
                .put("private", album.isPrivate)
                .put("imageOrder", album.imageOrder.takeIf { it.isNotEmpty() }?.let { JSONArray(it) }))
        }
        return saved.toString().encodeToByteArray()
    }

    private fun writeAtomically(file: File, write: (OutputStream) -> Unit) {
        if (RootGalleryFiles.contains(file)) {
            RootGalleryFiles.writeAtomically(file, write)
            return
        }
        val parent = checkNotNull(file.parentFile)
        if (galleryChild(parent.canonicalFile, file.name) != file.absoluteFile) throw IOException()
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) throw IOException()
        val temporary = File.createTempFile("gallery-", ".tmp", parent)
        try {
            temporary.outputStream().use {
                write(it)
                it.fd.sync()
            }
            Os.rename(temporary.absolutePath, file.absolutePath)
        } finally {
            temporary.delete()
        }
    }

    private fun imageName(name: String, extension: String): String {
        if (name.endsWith(".$extension", ignoreCase = true)) return name
        val previous = name.substringAfterLast('.', "").lowercase()
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(previous)
        val base = if (type?.startsWith("image/") == true || type?.startsWith("video/") == true) {
            name.substringBeforeLast('.').ifEmpty { name }
        } else name
        return "$base.$extension"
    }

    private data class CachedFingerprint(val hash: Fingerprint, val modified: Long = 0, val size: Long = 0)

    @Suppress("DEPRECATION")
    private class SharedImageObserver(private val directory: File) : FileObserver(
        directory.path,
        FileObserver.CLOSE_WRITE or FileObserver.MOVED_FROM or FileObserver.MOVED_TO or FileObserver.DELETE or
            FileObserver.MOVE_SELF or FileObserver.DELETE_SELF,
    ) {
        private var changed: MutableSet<File>? = hashSetOf()

        @Synchronized
        override fun onEvent(event: Int, path: String?) {
            if (path == null || event and (FileObserver.MOVE_SELF or FileObserver.DELETE_SELF) != 0) changed = null
            else if (imageFileName.matches(path)) changed?.add(File(directory, path))
        }

        @Synchronized
        fun takeChanges(): Set<File>? {
            val files = changed ?: return null
            if (files.isEmpty()) return emptySet()
            changed = hashSetOf()
            return files
        }
    }

    private class StoreState(location: GalleryStorageLocation) {
        var observer: SharedImageObserver? = null
        val sizes = GallerySizeIndex(GalleryImage::file)
        val protectedHashes = WeakHashMap<File, CachedFingerprint>()
        var rootAvailable: Boolean? = null
        var migrationRecovery: Boolean? = null
        var encryptionUpgradePending = false
        val location = mutableStateOf(location)
        val albums = mutableStateOf<List<GalleryAlbum>?>(null)
        val migrating = mutableStateOf(false)
    }

    private companion object {
        val imageFileName = Regex("[0-9a-f-]{36}\\.[a-z0-9]{1,12}")
        val states = mutableMapOf<File, StoreState>()
        val mutex = Mutex()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
