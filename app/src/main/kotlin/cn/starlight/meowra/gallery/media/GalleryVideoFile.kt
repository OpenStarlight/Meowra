package cn.starlight.meowra.gallery.media

import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import cn.starlight.meowra.gallery.GalleryImage
import cn.starlight.meowra.gallery.privacy.GalleryEncryption
import cn.starlight.meowra.gallery.storage.RootGalleryFiles
import java.io.Closeable
import java.io.IOException
import java.io.RandomAccessFile

internal interface GalleryVideoFile : Closeable {
    val size: Long
    fun readFully(position: Long, buffer: ByteArray, offset: Int = 0, count: Int = buffer.size)
}

// 播放器常在文件头尾或相邻块之间来回读，只保留最近两块
internal abstract class BufferedGalleryVideoFile(
    final override val size: Long, private val blockSize: Int,
) : GalleryVideoFile {
    private val buffers = Array(2) { ByteArray(0) }
    private val indices = longArrayOf(-1L, -1L)
    private var recent = 0
    private var closed = false

    protected abstract fun readBlock(index: Long, length: Int, reuse: ByteArray): ByteArray

    @Synchronized
    final override fun readFully(position: Long, buffer: ByteArray, offset: Int, count: Int) {
        if (closed || position < 0 || count < 0 || position > size - count || offset < 0 || offset > buffer.size - count) throw IOException()
        var copied = 0
        while (copied < count) {
            val index = (position + copied) / blockSize
            val slot = if (indices[recent] == index) recent else 1 - recent
            if (indices[slot] != index) {
                val length = minOf(size - index * blockSize, blockSize.toLong()).toInt()
                indices[slot] = -1L
                buffers[slot] = readBlock(index, length, buffers[slot])
                if (buffers[slot].size < length) throw IOException()
                indices[slot] = index
            }
            recent = slot
            val start = ((position + copied) % blockSize).toInt()
            val bytes = minOf(count - copied, blockSize - start)
            buffers[slot].copyInto(buffer, offset + copied, start, start + bytes)
            copied += bytes
        }
    }

    @Synchronized
    override fun close() {
        closed = true
        buffers.forEach { it.fill(0) }
    }
}

// 普通文件直接交给系统播放器，私密和隐蔽文件按需读取指定位置
internal fun GalleryImage.videoSource(): MediaDataSource? {
    val raw = if (RootGalleryFiles.contains(file)) RootGalleryFiles.openVideo(file) else {
        if (!encrypted) return null
        object : GalleryVideoFile {
            private val input = RandomAccessFile(file, "r")
            override val size: Long get() = input.length()

            override fun readFully(position: Long, buffer: ByteArray, offset: Int, count: Int) {
                input.seek(position)
                input.readFully(buffer, offset, count)
            }

            override fun close() = input.close()
        }
    }
    val source = if (encrypted) GalleryEncryption.openVideo(raw) else raw
    return object : MediaDataSource() {
        private var closed = false

        override fun getSize() = source.size

        @Synchronized
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (closed || position < 0) throw IOException()
            if (size == 0) return 0
            if (position >= source.size) return -1
            val count = minOf(size.toLong(), source.size - position).toInt()
            source.readFully(position, buffer, offset, count)
            return count
        }

        @Synchronized
        override fun close() {
            if (closed) return
            closed = true
            source.close()
        }
    }
}

internal fun <T> GalleryImage.videoMetadata(read: MediaMetadataRetriever.() -> T): T = videoSource().use { source ->
    val retriever = MediaMetadataRetriever()
    try {
        if (source == null) retriever.setDataSource(file.absolutePath) else retriever.setDataSource(source)
        retriever.read()
    } finally {
        retriever.release()
    }
}

internal fun GalleryImage.videoDuration(): Long = try {
    videoMetadata { extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L }
} catch (_: Exception) {
    0L
}
