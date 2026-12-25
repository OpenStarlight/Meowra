package cn.starlight.meowra.util.gallery

import android.content.Context
import android.system.Os
import android.util.LruCache
import androidx.compose.ui.unit.IntSize
import cn.starlight.meowra.ui.GalleryAlbum
import cn.starlight.meowra.ui.GalleryStorageLocation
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

internal object GalleryThumbnailCache {
    private const val maxEntryBytes = 1024 * 1024
    private val io = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + io)

    private class Entry(val file: File, val size: Int)
    private val entries = object : LruCache<String, Entry>(128 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Entry) = (value.size + 4095) / 4096 * 4096

        override fun entryRemoved(evicted: Boolean, key: String, oldValue: Entry, newValue: Entry?) {
            if (oldValue.file != newValue?.file) oldValue.file.delete()
        }
    }

    private class Index(val directory: File, val location: GalleryStorageLocation, val sources: Map<String, File>) {
        fun key(source: File, tileSize: IntSize?): String? {
            if (sources[source.name] != source) return null
            val size = if (tileSize == null) "0" else "${tileSize.width}x${tileSize.height}"
            return "${source.name}_${location}_$size"
        }

        fun accepts(key: String) = key.substringBefore('_') in sources && key.substringAfter('_').substringBefore('_') == location.name
    }

    @Volatile private var index: Index? = null
    @Volatile private var ready = false

    // 只允许当前索引中的普通原图和非敏感封面落盘
    suspend fun update(context: Context, location: GalleryStorageLocation, albums: List<GalleryAlbum>) {
        val sources = HashMap<String, File>()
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
        val previous = index
        val current = Index(previous?.directory ?: File(context.cacheDir, "gallery-thumbnails-v1"), location, sources)
        index = current
        if (previous == null) {
            scope.launch {
                try {
                    val files = current.directory.listFiles().orEmpty().mapNotNull { file ->
                        val info = runCatching {
                            Files.readAttributes(file.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                        }.getOrNull() ?: return@mapNotNull null
                        if (current.accepts(file.name) && info.isRegularFile && info.size() in 1L..maxEntryBytes.toLong()) {
                            Entry(file, info.size().toInt()) to info.lastModifiedTime()
                        } else {
                            file.delete()
                            null
                        }
                    }
                    for ((entry, _) in files.sortedBy { it.second }) entries.put(entry.file.name.substringBefore('~'), entry)
                } finally {
                    ready = true
                }
            }
        } else if (location != previous.location || previous.sources.keys.any { it !in sources }) {
            withContext(NonCancellable + io) {
                for (key in entries.snapshot().keys) if (!current.accepts(key)) entries.remove(key)
            }
        }
    }

    fun contains(source: File, tileSize: IntSize?) = index?.key(source, tileSize)?.let(entries::get) != null

    fun target(source: File, tileSize: IntSize?): File? {
        val current = index ?: return null
        val key = current.key(source, tileSize) ?: return null
        return runCatching {
            val info = Files.readAttributes(source.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
            if (!info.isRegularFile) return null
            File(current.directory, "$key~${info.size()}_${info.lastModifiedTime().toMillis()}")
        }.getOrNull()
    }

    fun read(file: File): ByteArray? = runCatching {
        val entry = entries.get(file.name.substringBefore('~'))
        val size = entry?.takeIf { it.file == file }?.size ?: if (ready) return null else file.length().toInt()
        if (size !in 1..maxEntryBytes) return null
        DataInputStream(file.inputStream()).use { input -> ByteArray(size).also { input.readFully(it) } }
    }.getOrNull()

    suspend fun write(file: File, bytes: ByteArray) = withContext(NonCancellable + io) {
        if (index?.accepts(file.name) != true || bytes.size !in 1..maxEntryBytes) return@withContext
        runCatching {
            val directory = file.parentFile ?: return@runCatching
            if (!directory.isDirectory && !directory.mkdirs()) return@runCatching
            val temp = File.createTempFile("preview-", ".tmp", directory)
            try {
                temp.writeBytes(bytes)
                if (index?.accepts(file.name) == true) {
                    Os.rename(temp.path, file.path)
                    entries.put(file.name.substringBefore('~'), Entry(file, bytes.size))
                }
            } finally {
                temp.delete()
            }
        }
        Unit
    }
}
