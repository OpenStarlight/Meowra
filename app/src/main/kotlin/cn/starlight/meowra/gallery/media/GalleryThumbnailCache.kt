package cn.starlight.meowra.gallery.media

import android.content.Context
import android.system.Os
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
import java.io.DataInputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.ConcurrentHashMap

internal object GalleryThumbnailCache {
    private const val maxEntryBytes = 1024 * 1024
    private val io = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + io)

    private class Entry(val file: File, val size: Int, @Volatile var usedAt: Long)
    private val present = ConcurrentHashMap.newKeySet<String>()
    private val entries = object : LruCache<String, Entry>(128 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Entry) = (value.size + 4095) / 4096 * 4096

        fun add(entry: Entry) {
            val key = entry.file.name.substringBefore('~')
            present.add(key)
            put(key, entry)
        }

        override fun entryRemoved(evicted: Boolean, key: String, oldValue: Entry, newValue: Entry?) {
            if (newValue == null) present.remove(key)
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

    fun directory(context: Context) = File(context.cacheDir, "gallery-thumbnails-v1")

    suspend fun clear(context: Context) = withContext(NonCancellable + io) {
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
                    if (!current.directory.isDirectory) return@launch
                    val files = ArrayList<Entry>()
                    try {
                        Files.newDirectoryStream(current.directory.toPath()).use { paths ->
                            for (path in paths) {
                                val file = path.toFile()
                                if (!current.accepts(file.name)) {
                                    file.delete()
                                    continue
                                }
                                val info = runCatching {
                                    Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                                }.getOrNull() ?: continue
                                if (info.isRegularFile && info.size() in 1L..maxEntryBytes.toLong()) {
                                    files.add(Entry(file, info.size().toInt(), info.lastModifiedTime().toMillis()))
                                } else file.delete()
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
        } else if (location != previous.location || previous.sources.any { name, _ -> name !in sources }) {
            withContext(NonCancellable + io) {
                for (key in present) if (!current.accepts(key)) entries.remove(key)
            }
        }
    }

    fun contains(source: File, tileSize: IntSize?) = index?.key(source, tileSize)?.let(present::contains) == true

    fun target(source: File, tileSize: IntSize?): File? {
        val current = index ?: return null
        val key = current.key(source, tileSize) ?: return null
        return runCatching {
            val info = Files.readAttributes(source.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            if (!info.isRegularFile) return null
            File(current.directory, "$key~${info.size()}_${info.lastModifiedTime().toMillis()}")
        }.getOrNull()
    }

    fun read(file: File): ByteArray? {
        val key = file.name.substringBefore('~')
        if (index?.accepts(key) != true) return null
        val entry = entries.get(key)?.takeIf { it.file == file }
        val bytes = runCatching {
            val size = entry?.size ?: if (ready) return null else file.length().toInt()
            if (size !in 1..maxEntryBytes) return null
            DataInputStream(file.inputStream()).use { input -> ByteArray(size).also { input.readFully(it) } }
        }.getOrNull()
        if (entry != null) {
            val now = System.currentTimeMillis()
            val lastUse = entry.usedAt
            if (bytes == null) {
                scope.launch { if (entries.get(key) === entry) entries.remove(key) }
            } else if (now - lastUse >= 6 * 60 * 60 * 1000L) {
                // 重启后仍按近期访问顺序淘汰，避免每次回滑都写文件时间
                scope.launch {
                    if (entries.get(key) === entry && entry.usedAt == lastUse &&
                        runCatching { file.setLastModified(now) }.getOrDefault(false)) entry.usedAt = now
                }
            }
        }
        return bytes
    }

    fun discard(file: File) {
        val key = file.name.substringBefore('~')
        val entry = entries.get(key)?.takeIf { it.file == file } ?: return
        scope.launch { if (entries.get(key) === entry) entries.remove(key) }
    }

    suspend fun write(file: File, bytes: ByteArray, source: File, tileSize: IntSize?) = withContext(NonCancellable + io) {
        if (index?.accepts(file.name) != true || bytes.size !in 1..maxEntryBytes) return@withContext
        try {
            val directory = file.parentFile ?: return@withContext
            if (!directory.isDirectory && !directory.mkdirs()) return@withContext
            val temp = File.createTempFile("preview-", ".tmp", directory)
            var published = false
            try {
                temp.writeBytes(bytes)
                if (target(source, tileSize) == file) {
                    Os.rename(temp.path, file.path)
                    published = true
                    entries.add(Entry(file, bytes.size, System.currentTimeMillis()))
                }
            } finally {
                if (!published) temp.delete()
            }
        } catch (_: Exception) {
            return@withContext
        }
    }
}
