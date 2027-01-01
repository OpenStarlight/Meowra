package cn.starlight.meowra.gallery.media

import android.content.Context
import android.os.Build
import android.system.Os
import android.system.OsConstants
import android.util.LruCache
import androidx.collection.MutableScatterMap
import androidx.collection.ScatterMap
import androidx.compose.ui.unit.IntSize
import cn.starlight.meowra.gallery.GalleryAlbum
import cn.starlight.meowra.gallery.GalleryStorageLocation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.ConcurrentHashMap

internal object GalleryThumbnailCache {
    private const val maxEntryBytes = 1024 * 1024
    private val io = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + io)

    class Target(val key: String, val file: File, val generation: Any, val size: Long, val modified: Long)
    private class Entry(val file: File, val size: Int, @Volatile var usedAt: Long)
    private val present = ConcurrentHashMap<String, Entry>()
    private val entries = object : LruCache<String, Entry>(128 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Entry) = (value.size + 4095) / 4096 * 4096

        fun add(entry: Entry) {
            val key = entry.file.name.substringBefore('~')
            present[key] = entry
            put(key, entry)
        }

        override fun entryRemoved(evicted: Boolean, key: String, oldValue: Entry, newValue: Entry?) {
            if (newValue == null) present.remove(key, oldValue)
            if (oldValue.file != newValue?.file) oldValue.file.delete()
        }
    }

    private class Index(val directory: File, val location: GalleryStorageLocation, val sources: ScatterMap<String, File>) {
        private val suffix = "_${location}_"

        fun key(source: File, tileSize: IntSize?): String? {
            val name = source.name
            if (sources[name] != source) return null
            val size = if (tileSize == null) "0" else "${tileSize.width}x${tileSize.height}"
            return "$name$suffix$size"
        }

        fun accepts(key: String): Boolean {
            val split = key.indexOf('_')
            return split > 0 && key.startsWith(suffix, split) && key.substring(0, split) in sources
        }
    }

    @Volatile private var index: Index? = null
    @Volatile private var ready = false
    @Volatile private var generation = Any()

    fun directory(context: Context) = File(context.cacheDir, "gallery-thumbnails-v1")

    suspend fun clear(context: Context) = withContext(NonCancellable + io) {
        generation = Any()
        entries.evictAll()
        present.clear()
        val folder = directory(context)
        if (folder.isDirectory && !Files.isSymbolicLink(folder.toPath())) {
            Files.newDirectoryStream(folder.toPath()).use { files ->
                for (file in files) Files.deleteIfExists(file)
            }
        }
    }

    // 只允许当前索引中的普通原图和非敏感封面落盘
    suspend fun update(context: Context, location: GalleryStorageLocation, albums: List<GalleryAlbum>, before: List<GalleryAlbum>?) {
        val previous = index
        if (previous?.location == location && before != null && before.size == albums.size && albums.indices.all {
                val old = before[it]
                val album = albums[it]
                old === album || old.imagesInStorageOrder === album.imagesInStorageOrder && old.customCover === album.customCover &&
                    old.coverImageId == album.coverImageId && old.sensitive == album.sensitive && old.isPrivate == album.isPrivate
            }) return
        val capacity = if (location == GalleryStorageLocation.Hidden) 0 else albums.sumOf {
            if (it.isPrivate || it.sensitive) 0 else it.imagesInStorageOrder.size + if (it.customCover == null) 0 else 1
        }
        val sources = MutableScatterMap<String, File>(capacity)
        if (location != GalleryStorageLocation.Hidden) {
            for (album in albums) {
                if (album.isPrivate || album.sensitive) continue
                var allowCover = true
                for (image in album.imagesInStorageOrder) {
                    if (!image.sensitive && !image.encrypted) sources[image.file.name] = image.file
                    else if (image.id == album.coverImageId) allowCover = false
                }
                album.customCover?.let { cover ->
                    if (allowCover && !cover.sensitive && !cover.encrypted) sources[cover.file.name] = cover.file
                }
            }
        }
        val current = Index(previous?.directory ?: directory(context), location, sources)
        index = current
        if (previous == null) {
            scope.launch {
                try {
                    if (!Files.isDirectory(current.directory.toPath(), LinkOption.NOFOLLOW_LINKS)) return@launch
                    val files = ArrayList<Entry>()
                    try {
                        Files.newDirectoryStream(current.directory.toPath()).use { paths ->
                            for (path in paths) {
                                val file = path.toFile()
                                if (!current.accepts(file.name)) {
                                    file.delete()
                                    continue
                                }
                                val entry = metadata(file) { size, modified ->
                                    if (size in 1L..maxEntryBytes.toLong()) Entry(file, size.toInt(), modified) else null
                                }
                                if (entry != null) files.add(entry) else file.delete()
                            }
                        }
                    } catch (_: Exception) {
                        if (files.isEmpty()) return@launch
                    }
                    files.sortWith { first, second -> first.usedAt.compareTo(second.usedAt) }
                    for (entry in files) entries.add(entry)
                } finally {
                    ready = true
                }
            }
        } else if (location != previous.location || previous.sources.any { name, file -> sources[name] != file }) {
            generation = Any()
            withContext(NonCancellable + io) {
                for (key in present.keys) {
                    val name = key.substringBefore('_')
                    if (!current.accepts(key) || previous.sources[name] != sources[name]) entries.remove(key)
                }
            }
        }
    }

    private inline fun <T> metadata(file: File, result: (Long, Long) -> T): T? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            val stat = Os.lstat(file.path)
            if (!OsConstants.S_ISREG(stat.st_mode)) null else {
                val time = stat.st_mtim
                result(stat.st_size, time.tv_sec * 1000 + time.tv_nsec / 1_000_000)
            }
        } else {
            val info = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            if (info.isRegularFile) result(info.size(), info.lastModifiedTime().toMillis()) else null
        }
    } catch (_: Exception) {
        null
    }

    fun contains(source: File, tileSize: IntSize?) = index?.key(source, tileSize)?.let(present::containsKey) == true

    fun target(source: File, tileSize: IntSize?): Target? {
        val version = generation
        val current = index ?: return null
        val key = current.key(source, tileSize) ?: return null
        return metadata(source) { size, modified ->
            val name = "$key~${size}_$modified"
            val file = present[key]?.file?.takeIf { it.name == name } ?: File(current.directory, name)
            Target(key, file, version, size, modified)
        }
    }

    fun read(target: Target): ByteArray? {
        if (generation !== target.generation) return null
        val key = target.key
        val entry = present[key]
        if (entry == null && ready || entry != null && entry.file != target.file) return null
        val bytes = try {
            val fd = Os.open(target.file.path, OsConstants.O_RDONLY or OsConstants.O_NOFOLLOW or OsConstants.O_NONBLOCK, 0)
            try {
                val info = Os.fstat(fd)
                if (!OsConstants.S_ISREG(info.st_mode) || info.st_size !in 1L..maxEntryBytes.toLong() ||
                    entry != null && info.st_size != entry.size.toLong()) throw IOException()
                val data = ByteArray(info.st_size.toInt())
                var offset = 0
                while (offset < data.size) {
                    val count = Os.read(fd, data, offset, data.size - offset)
                    if (count <= 0) throw IOException()
                    offset += count
                }
                data
            } finally {
                Os.close(fd)
            }
        } catch (_: Exception) {
            discard(target, entry)
            return null
        }
        if (generation !== target.generation) return null
        if (entry != null) {
            if (present[key] !== entry || entries.get(key) !== entry) return null
            val now = System.currentTimeMillis()
            val lastUse = entry.usedAt
            if (now - lastUse >= 6 * 60 * 60 * 1000L) {
                scope.launch {
                    if (present[key] === entry && entry.usedAt == lastUse &&
                        runCatching { entry.file.setLastModified(now) }.getOrDefault(false)) entry.usedAt = now
                }
            }
        }
        return bytes
    }

    fun discard(target: Target) {
        discard(target, present[target.key])
    }

    private fun discard(target: Target, entry: Entry?) {
        if (entry != null && entry.file == target.file && generation === target.generation) {
            scope.launch { if (present[target.key] === entry) entries.remove(target.key) }
        }
    }

    suspend fun write(target: Target, bytes: ByteArray, source: File, tileSize: IntSize?) = withContext(NonCancellable + io) {
        if (target.generation !== generation || bytes.size !in 1..maxEntryBytes) return@withContext
        try {
            val directory = target.file.parentFile ?: return@withContext
            if (!runCatching { OsConstants.S_ISDIR(Os.lstat(directory.path).st_mode) }.getOrDefault(false) &&
                !directory.mkdir()) return@withContext
            val temp = File(directory, "preview-${System.nanoTime()}.tmp")
            val fd = Os.open(temp.path, OsConstants.O_WRONLY or OsConstants.O_CREAT or OsConstants.O_EXCL or OsConstants.O_NOFOLLOW,
                OsConstants.S_IRUSR or OsConstants.S_IWUSR)
            var published = false
            try {
                try {
                    var offset = 0
                    while (offset < bytes.size) {
                        val count = Os.write(fd, bytes, offset, bytes.size - offset)
                        if (count <= 0) return@withContext
                        offset += count
                    }
                } finally {
                    Os.close(fd)
                }
                // 编码期间可能清过缓存、切换相册保护或替换过原图
                if (index?.key(source, tileSize) != target.key) return@withContext
                val unchanged = metadata(source) { size, modified -> size == target.size && modified == target.modified }
                if (unchanged != true || target.generation !== generation) return@withContext
                Os.rename(temp.path, target.file.path)
                published = true
                entries.add(Entry(target.file, bytes.size, System.currentTimeMillis()))
            } finally {
                if (!published) temp.delete()
            }
        } catch (_: Exception) {
            return@withContext
        }
    }
}
