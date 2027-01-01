package cn.starlight.meowra.gallery.duplicate

import androidx.collection.MutableLongIntMap
import cn.starlight.meowra.gallery.GalleryImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext

internal class GallerySizeIndex<T>(private val file: (T) -> File) {
    private val lengths = WeakHashMap<File, Long>()
    private var groups = hashMapOf<Long?, MutableList<T>>()
    private var excluded: ((T) -> Boolean)? = null
    var images: List<T>? = null
        private set

    fun knownSize(file: File): Long? = lengths[file]?.takeIf { it > 0 }

    fun remember(file: File, size: Long) {
        val previous = lengths.put(file, size)
        if (previous != size && (previous != null || null in groups)) reset()
    }

    fun refresh(file: File, encrypted: Boolean = false) {
        if (!encrypted && file in lengths) {
            remember(file, file.length())
        } else {
            lengths.remove(file)
            reset()
        }
    }

    fun reset(clearLengths: Boolean = false) {
        images = null
        // 读取待移入的图片可能补全大小，当前查重仍要用原来的目标相册索引
        groups = hashMapOf()
        if (clearLengths) lengths.clear()
    }

    fun index(
        source: List<T>, caller: CoroutineContext, readFileSize: Boolean = true, exclude: ((T) -> Boolean)? = null,
    ): Map<Long?, List<T>> {
        if (images !== source || excluded != exclude) {
            reset()
            excluded = exclude
            for (item in source) {
                caller.ensureActive()
                if (exclude?.invoke(item) == true) continue
                val path = file(item)
                // 私密和隐蔽文件只用实际读写过的明文长度，未知大小的仍需比对
                val size = if (readFileSize) lengths.getOrPut(path) { path.length() } else lengths[path]
                groups.getOrPut(size?.takeIf { it > 0 }) { mutableListOf() }.add(item)
            }
            images = source
        }
        return groups
    }

    // 连续保存只补入本次写入的图片，其他修改按新的相册列表重建
    fun append(previous: List<T>, current: List<T>, added: List<T>) {
        if (images !== previous) return
        for (item in added) {
            if (excluded?.invoke(item) == true) continue
            val size = knownSize(file(item)) ?: return reset()
            groups.getOrPut(size) { mutableListOf() }.add(item)
        }
        images = current
    }
}

internal class GalleryFingerprints(val caller: CoroutineContext) {
    data class Fingerprint(val size: Long, val sha256: String)
    data class Match<T>(val available: List<T>, val duplicates: Set<T>)

    private val buffer by lazy(LazyThreadSafetyMode.NONE) { ByteArray(64 * 1024) }
    private val digest by lazy(LazyThreadSafetyMode.NONE) { MessageDigest.getInstance("SHA-256") }

    inline fun <T> match(
        items: List<T>, albumSizes: Collection<Long?>?, size: (T) -> Long?,
        readIncoming: GalleryFingerprints.(List<T>) -> Map<T, Fingerprint>,
        existing: (Set<Fingerprint>) -> Collection<Fingerprint>,
    ): Match<T> {
        val candidates = albumSizes?.let { sizes ->
            if (null in sizes) return@let items
            if (items.size == 1) {
                val length = size(items.first())?.takeIf { it > 0 } ?: return@let items
                if (length !in sizes) return Match(items, emptySet())
                return@let items
            }
            val lengths = items.associateWith { size(it)?.takeIf { length -> length > 0 } ?: return@let items }
            val seen = hashSetOf<Long>()
            val shared = lengths.values.filterTo(hashSetOf()) { it in sizes || !seen.add(it) }
            items.filter { lengths.getValue(it) in shared }
        } ?: items
        if (candidates.isEmpty()) return Match(items, emptySet())

        val incoming = readIncoming(candidates)
        val available = if (incoming.size == candidates.size) items else {
            val unreadable = candidates.filterTo(hashSetOf()) { it !in incoming }
            items.filterNot { it in unreadable }
        }
        if (incoming.isEmpty()) return Match(available, emptySet())
        val seen = existing(incoming.values.toSet()).toHashSet()
        val duplicates = candidates.filterTo(hashSetOf()) { item -> incoming[item]?.let { !seen.add(it) } == true }
        return Match(available, duplicates)
    }

    suspend fun candidates(images: List<GalleryImage>, sizes: GallerySizeIndex<GalleryImage>): List<GalleryImage> {
        val counts = MutableLongIntMap(images.size)
        val bytes = LongArray(images.size)
        fun measure(from: Int, end: Int) {
            for (i in from until end) {
                caller.ensureActive()
                bytes[i] = images[i].file.length()
            }
        }
        if (images.size < 128) measure(0, images.size) else coroutineScope {
            val middle = images.size / 2
            launch(Dispatchers.IO) { measure(middle, images.size) }
            measure(0, middle)
        }
        for (i in images.indices) {
            caller.ensureActive()
            val length = bytes[i]
            sizes.remember(images[i].file, length)
            counts[length] = counts.getOrDefault(length, 0) + 1
        }
        return images.filterIndexed { i, _ -> bytes[i] <= 0L || counts[bytes[i]] > 1 }
    }

    // 同时最多读两个普通文件，各自复用缓冲与摘要，按原顺序合并结果
    suspend fun readLocal(images: List<GalleryImage>, wanted: Set<Fingerprint>?): Map<String, Fingerprint> {
        val hashes = linkedMapOf<String, Fingerprint>()
        val remaining = wanted?.let { ConcurrentHashMap.newKeySet<Fingerprint>(it.size).apply { addAll(it) } }
        val second = GalleryFingerprints(caller)
        val batch = arrayOfNulls<Fingerprint>(32)
        for (start in images.indices step batch.size) {
            caller.ensureActive()
            val count = minOf(images.size - start, batch.size)
            val next = AtomicInteger()
            fun consume(reader: GalleryFingerprints) {
                while (remaining?.isEmpty() != true) {
                    val i = next.getAndIncrement()
                    if (i >= count) return
                    caller.ensureActive()
                    batch[i] = try {
                        val path = images[start + i].file.toPath()
                        Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS).use(reader::read)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        null
                    }
                    if (remaining != null) batch[i]?.let(remaining::remove)
                }
            }
            coroutineScope {
                if (count > 1) launch(Dispatchers.IO) { consume(second) }
                consume(this@GalleryFingerprints)
            }
            for (i in 0 until minOf(next.get(), count)) {
                val hash = batch[i] ?: continue
                hashes[images[start + i].id] = hash
            }
            if (remaining?.isEmpty() == true) break
        }
        return hashes
    }

    fun <T> readImages(items: List<T>, open: (T) -> InputStream?): Map<T, Fingerprint> = buildMap {
        for (item in items) {
            caller.ensureActive()
            try {
                open(item)?.use(::read)?.let { put(item, it) }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                continue
            }
        }
    }

    fun read(input: InputStream): Fingerprint {
        digest.reset()
        var size = 0L
        while (true) {
            caller.ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
            size += count
        }
        if (size == 0L) throw IOException()
        return Fingerprint(size, digest.digest().toHexString())
    }
}
