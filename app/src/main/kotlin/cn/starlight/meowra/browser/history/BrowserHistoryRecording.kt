package cn.starlight.meowra.browser.history

import androidx.lifecycle.ViewModel
import cn.starlight.meowra.browser.BrowserHistoryMode
import cn.starlight.meowra.browser.image.BrowserImage
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.util.zip.Deflater
import java.util.zip.GZIPOutputStream

// 配置变更只保留页面数据，WebView 和 Activity 随旧界面释放
internal class BrowserHistoryState : ViewModel() {
    class Page(
        val url: String, val recording: BrowserHistoryRecording.Page, val image: BrowserHistoryImage?, val disableCache: Boolean,
    )

    var recording: BrowserHistoryRecording? = null
    val pages = mutableListOf<Page>()
    var index = 0

    override fun onCleared() {
        recording?.save(complete = true)
    }
}

internal class BrowserHistoryRecording(
    private val history: BrowserHistory, val folder: File, val title: String, val pixiv: Boolean,
    private val mode: BrowserHistoryMode, val limit: Long,
) {
    val startedAt = System.currentTimeMillis()
    private val pages = mutableListOf<Page>()
    @Volatile private var closed = false
    private var cutoff: Page? = null
    @Volatile private var imageBytes = 0L

    internal class Entry(val url: String, val link: Boolean) {
        var image: BrowserHistoryImage? = null
        var cover: File? = null
        var size = 0L
        var overflow = false
        var streaming = false
    }

    inner class Page(private val fromJson: Boolean = false) {
        internal val entries = sortedMapOf<Int, Entry>()

        init {
            synchronized(this@BrowserHistoryRecording) { pages.add(this) }
        }

        // JSON 直链先占位，重定向和最终响应按新地址重新判断保存方式
        fun resolvedLink(address: String) {
            if (!fromJson || mode == BrowserHistoryMode.Images) return
            synchronized(this@BrowserHistoryRecording) { document(0, address) }
        }

        private fun document(index: Int, address: String): Entry? {
            // 后面的预加载可能先超限，前面尚未返回的页面仍需接收
            if (closed || cutoff?.let { pages.indexOf(this) >= pages.indexOf(it) } == true) return null
            val url = address.toHttpUrlOrNull() ?: return null
            if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
            val finalUrl = url.toString()
            entries[index]?.takeIf { it.url == finalUrl }?.let { return it }
            val link = mode == BrowserHistoryMode.Links ||
                mode == BrowserHistoryMode.Auto && url.pathSegments.last().substringAfterLast('.', "").lowercase() in imageExtensions
            if (link && finalUrl.length > 2 * 1024 * 1024) return null
            return Entry(finalUrl, link).also { entries[index] = it }
        }

        fun response(address: String, mime: String, length: Long, input: InputStream): InputStream {
            val entry = synchronized(this@BrowserHistoryRecording) {
                val entry = document(0, address) ?: return input
                if (!mime.startsWith("image/") && mime.isNotEmpty() && mime != "application/octet-stream") return input
                if (!needsImage(entry)) return input
                entry.streaming = true
                entry
            }
            return capture(entry, mime, length, input)
        }

        fun committed(index: Int, address: String, size: Int): Entry? = synchronized(this@BrowserHistoryRecording) {
            entries.keys.removeAll { it >= size }
            val entry = document(index, address) ?: return null
            entry.takeIf { !it.streaming && it.image == null && needsImage(it) }
        }

        fun discard(index: Int) {
            synchronized(this@BrowserHistoryRecording) { entries.remove(index) }
        }

        fun save(entry: Entry, image: BrowserImage) {
            if (closed || !image.mime.startsWith("image/")) return
            image.file.inputStream().buffered().use { input ->
                capture(entry, image.mime, image.file.length(), input).use { stream ->
                    val buffer = ByteArray(64 * 1024)
                    while (!closed && stream.read(buffer) >= 0) Unit
                }
            }
        }
    }

    @Synchronized
    fun arrange(ordered: List<Page>) {
        pages.clear()
        pages.addAll(ordered)
    }

    private fun needsImage(entry: Entry): Boolean {
        if (entry.image != null || entry.cover != null) return false
        if (!entry.link) return true
        for (page in pages) for (previous in page.entries.values) {
            if (previous === entry) return true
            if (previous.image != null || previous.cover != null) return false
        }
        return false
    }

    // 读取同一份主文档响应，只有读满已知长度或遇到真正的 EOF 才接纳图片
    private fun capture(entry: Entry, mime: String, length: Long, input: InputStream): InputStream {
        val file = runCatching {
            folder.mkdirs()
            File.createTempFile("page-", ".gz", folder)
        }.getOrNull() ?: return input
        val output = try {
            object : GZIPOutputStream(file.outputStream().buffered(64 * 1024), 32 * 1024) {
                init { def.setLevel(Deflater.BEST_SPEED) }
                val bytes get() = def.bytesWritten
            }
        } catch (_: Exception) {
            file.delete()
            return input
        }
        return object : FilterInputStream(input) {
            private var done = false
            private var received = 0L
            private val header = ByteArray(if (mime == "image/svg+xml") 512 else 12)

            private fun finish(complete: Boolean, overflow: Boolean = false) {
                if (done) return
                done = true
                val success = runCatching { output.close() }.isSuccess
                if (!success || !complete || closed) {
                    file.delete()
                    return
                }
                // 部分接口省略类型或给错误页也返回 image/*，按实际文件头识别
                val prefix = String(header, 0, minOf(received, header.size.toLong()).toInt(), Charsets.ISO_8859_1)
                val type = when {
                    prefix.startsWith("\u00ff\u00d8\u00ff") -> "image/jpeg"
                    prefix.startsWith("\u0089PNG\r\n\u001a\n") -> "image/png"
                    prefix.startsWith("GIF87a") || prefix.startsWith("GIF89a") -> "image/gif"
                    prefix.startsWith("RIFF") && prefix.startsWith("WEBP", 8) -> "image/webp"
                    prefix.startsWith("BM") -> "image/bmp"
                    prefix.startsWith("ftypavif", 4) || prefix.startsWith("ftypavis", 4) -> "image/avif"
                    prefix.startsWith("ftyphei", 4) || prefix.startsWith("ftypmif1", 4) -> "image/heif"
                    prefix.startsWith("\u0000\u0000\u0001\u0000") -> "image/x-icon"
                    prefix.startsWith("II*\u0000") || prefix.startsWith("MM\u0000*") -> "image/tiff"
                    prefix.startsWith("\u00ff\u000a") || prefix.startsWith("JXL ", 4) -> "image/jxl"
                    mime == "image/svg+xml" && "<svg" in prefix -> mime
                    else -> {
                        file.delete()
                        return
                    }
                }
                val size = file.length()
                val image = BrowserHistoryImage(file, type)
                synchronized(this@BrowserHistoryRecording) {
                    if (closed) {
                        file.delete()
                    } else if (entry.link) {
                        if (overflow || !needsImage(entry)) file.delete() else {
                            entry.image = image
                            history.queue.launch {
                                val cover = File(folder, "${file.name}.jpg")
                                val saved = runCatching { history.createCover(image, cover) }.getOrDefault(false)
                                synchronized(this@BrowserHistoryRecording) {
                                    if (saved) entry.cover = cover
                                    entry.image = null
                                }
                                file.delete()
                            }
                        }
                    } else {
                        if (overflow) file.delete() else entry.image = image
                        entry.size = size
                        imageBytes += size
                        if (imageBytes > limit) {
                            var available = limit
                            for (page in pages) for (candidate in page.entries.values) {
                                if (candidate.size > available) {
                                    candidate.overflow = true
                                    cutoff = page
                                    if (candidate === entry && entry.image != null) {
                                        entry.image = null
                                        file.delete()
                                    }
                                    return
                                }
                                available -= candidate.size
                            }
                        }
                    }
                }
            }

            override fun read(): Int {
                val byte = ByteArray(1)
                return if (read(byte, 0, 1) < 0) -1 else byte[0].toInt() and 255
            }

            override fun read(buffer: ByteArray, offset: Int, lengthToRead: Int): Int {
                val count = super.read(buffer, offset, lengthToRead)
                if (done) return count
                if (closed) finish(false) else if (count < 0) {
                    finish(received > 0 && (length < 0 || received == length))
                } else if (count > 0) {
                    try {
                        if (received < header.size) {
                            val start = received.toInt()
                            buffer.copyInto(header, start, offset, offset + minOf(header.size - start, count))
                        }
                        output.write(buffer, offset, count)
                        received += count
                        if (output.bytes > limit || (!entry.link && output.bytes > limit - imageBytes && exceedsLimit(entry, output.bytes))) {
                            finish(true, overflow = true)
                        } else if (received == length) finish(true)
                    } catch (_: Exception) {
                        finish(false)
                    }
                }
                return count
            }

            override fun close() {
                finish(false)
                super.close()
            }
        }
    }

    @Synchronized
    private fun exceedsLimit(entry: Entry, size: Long): Boolean {
        var remaining = limit
        for (page in pages) for (previous in page.entries.values) {
            if (previous === entry) return size > remaining
            remaining -= previous.size
        }
        return false
    }

    @Synchronized
    fun save(complete: Boolean = false) {
        if (closed) return
        if (complete) closed = true
        history.publish(this, pages.flatMap { it.entries.values }, System.currentTimeMillis(), complete)
    }

    companion object {
        private val imageExtensions = setOf(
            "jpg", "jpeg", "jpe", "jfif", "png", "apng", "gif", "webp", "bmp", "avif", "heic", "heif",
            "svg", "ico", "tif", "tiff", "jxl",
        )
    }
}
