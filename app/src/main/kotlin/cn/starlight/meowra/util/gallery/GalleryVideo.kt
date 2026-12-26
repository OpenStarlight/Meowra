package cn.starlight.meowra.util.gallery

import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import cn.starlight.meowra.ui.GalleryImage
import java.io.Closeable
import java.io.IOException
import java.io.RandomAccessFile

internal interface GalleryVideoFile : Closeable {
    val size: Long
    fun readFully(position: Long, buffer: ByteArray, offset: Int = 0, count: Int = buffer.size)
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
