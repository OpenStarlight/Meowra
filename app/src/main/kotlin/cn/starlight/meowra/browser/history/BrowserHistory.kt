package cn.starlight.meowra.browser.history

import android.content.Context
import android.graphics.Bitmap
import cn.starlight.meowra.browser.BrowserHistoryMode
import cn.starlight.meowra.browser.BrowserSettings
import cn.starlight.meowra.util.decodeImageStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal data class BrowserHistorySession(
    val directory: File, val title: String, val pixiv: Boolean,
    val startedAt: Long, val endedAt: Long, val pageCount: Int, val size: Long,
) {
    val id get() = directory.name
    val cover get() = File(directory, "cover.jpg")
}

internal data class BrowserHistoryImage(val file: File, val mime: String) {
    fun open() = file.openCompressed()
}

private fun File.openCompressed(): GZIPInputStream {
    val stream = inputStream().buffered()
    return try {
        GZIPInputStream(stream, 32 * 1024)
    } catch (error: IOException) {
        stream.close()
        throw error
    }
}

internal data class BrowserHistoryPage(val url: String, val image: BrowserHistoryImage? = null)

internal class BrowserHistory(private val root: File, limit: Int) {
    internal val queue = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    val sessions = MutableStateFlow<List<BrowserHistorySession>?>(null)
    private var count = limit
    private val active = mutableSetOf<String>()

    init {
        queue.launch {
            val saved = root.listFiles().orEmpty().mapNotNull { directory ->
                if (!directory.name.startsWith(".")) return@mapNotNull runCatching { read(directory) }.getOrNull()
                if (synchronized(active) { directory.name in active }) return@mapNotNull null
                // 进程在后台被系统回收时，只恢复上一次完整提交的索引
                runCatching {
                    val pages = mutableListOf<BrowserHistoryPage>()
                    read(directory, pages)
                    commit(directory, pages.mapNotNullTo(mutableSetOf()) { it.image?.file?.name })
                }.onFailure { directory.deleteRecursively() }.getOrNull()
            }
            update(saved)
        }
    }

    fun setLimit(limit: Int) {
        queue.launch {
            count = limit
            update(sessions.value.orEmpty())
        }
    }

    private fun update(saved: List<BrowserHistorySession>) {
        val ordered = saved.sortedByDescending { it.startedAt }
        sessions.value = ordered.take(count)
        ordered.drop(count).forEach { it.directory.deleteRecursively() }
    }

    fun delete(session: BrowserHistorySession) {
        queue.launch {
            sessions.value = sessions.value.orEmpty().filterNot { it.id == session.id }
            session.directory.deleteRecursively()
        }
    }

    fun clear() {
        queue.launch {
            val saved = sessions.value.orEmpty()
            sessions.value = emptyList()
            saved.forEach { it.directory.deleteRecursively() }
        }
    }

    fun record(settings: BrowserSettings, title: String, pixiv: Boolean): BrowserHistoryRecording? {
        if (settings.historyMode == BrowserHistoryMode.Off) return null
        val folder = File(root, ".${UUID.randomUUID()}")
        synchronized(active) { active.add(folder.name) }
        val limit = if (settings.historyLimitMb == 0) Long.MAX_VALUE else settings.historyLimitMb * 1024L * 1024
        return BrowserHistoryRecording(this, folder, title, pixiv, settings.historyMode, limit)
    }

    suspend fun restore(id: String): Pair<BrowserHistorySession, List<BrowserHistoryPage>>? {
        val saved = sessions.filterNotNull().first().find { it.id == id } ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val pages = mutableListOf<BrowserHistoryPage>()
                read(saved.directory, pages) to pages
            }.getOrNull()
        }
    }

    private fun read(directory: File, pages: MutableList<BrowserHistoryPage>? = null): BrowserHistorySession {
        val index = File(directory, "index.gz")
        return DataInputStream(index.openCompressed()).use { input ->
            require(input.readInt() == 1)
            val start = input.readLong()
            val end = input.readLong()
            val title = input.readUTF()
            val pixiv = input.readBoolean()
            val count = input.readInt()
            val size = input.readLong() + index.length()
            require(count > 0 && size > 0)
            if (pages != null) {
                repeat(count) { position ->
                    val mime = input.readUTF()
                    if (mime.isEmpty()) {
                        val length = input.readInt()
                        require(length in 1..(2 * 1024 * 1024))
                        val url = ByteArray(length).also(input::readFully).decodeToString()
                        require(url.toHttpUrlOrNull() != null)
                        pages.add(BrowserHistoryPage(url))
                    } else {
                        val name = input.readUTF()
                        require(name.startsWith("page-") && name.endsWith(".gz") && '/' !in name && '\\' !in name)
                        val image = File(directory, name)
                        require(mime.startsWith("image/") && image.isFile)
                        pages.add(BrowserHistoryPage("https://history.invalid/${directory.name}/$position", BrowserHistoryImage(image, mime)))
                    }
                }
                require(input.read() == -1)
            }
            BrowserHistorySession(directory, title, pixiv, start, end, count, size)
        }
    }

    private fun commit(folder: File, images: Set<String>): BrowserHistorySession {
        for (file in folder.listFiles() ?: throw IOException()) {
            if (file.name != "index.gz" && file.name != "cover.jpg" && file.name !in images &&
                !file.delete() && file.exists()
            ) throw IOException()
        }
        val destination = File(root, folder.name.drop(1))
        if (!folder.renameTo(destination)) throw IOException()
        return read(destination)
    }

    internal fun publish(
        recording: BrowserHistoryRecording, entries: List<BrowserHistoryRecording.Entry>, end: Long, complete: Boolean,
    ) {
        val folder = recording.folder
        queue.launch {
            try {
                val pages = mutableListOf<BrowserHistoryRecording.Entry>()
                var bytes = 0L
                for (entry in entries) {
                    if (entry.overflow) break
                    if (!entry.link && entry.image == null) continue
                    val size = if (entry.link) 0L else entry.size
                    if (size > recording.limit - bytes) break
                    pages.add(entry)
                    bytes += size
                }
                val manifest = File(folder, "index.gz")
                if (pages.isEmpty()) {
                    manifest.delete()
                    return@launch
                }
                folder.mkdirs()
                val cover = File(folder, ".cover.jpg")
                cover.delete()
                for (page in pages) {
                    if (page.link) {
                        val preview = page.cover ?: continue
                        if (runCatching { preview.copyTo(cover, overwrite = true) }.isSuccess) break
                    } else {
                        val image = page.image ?: continue
                        if (runCatching { createCover(image, cover) }.getOrDefault(false)) break
                    }
                    cover.delete()
                }
                bytes += cover.length()
                val index = File(folder, ".index.gz")
                // 图片只压缩一次，切到后台时仅更新封面和索引
                while (pages.isNotEmpty()) {
                    DataOutputStream(GZIPOutputStream(index.outputStream().buffered()).buffered()).use { output ->
                        output.writeInt(1)
                        output.writeLong(recording.startedAt)
                        output.writeLong(end)
                        output.writeUTF(recording.title.take(16_384))
                        output.writeBoolean(recording.pixiv)
                        output.writeInt(pages.size)
                        output.writeLong(bytes)
                        for (entry in pages) {
                            if (entry.link) {
                                output.writeUTF("")
                                val link = entry.url.encodeToByteArray()
                                output.writeInt(link.size)
                                output.write(link)
                            } else {
                                val image = checkNotNull(entry.image)
                                output.writeUTF(image.mime)
                                output.writeUTF(image.file.name)
                            }
                        }
                    }
                    if (index.length() <= recording.limit - bytes) break
                    val last = pages.removeAt(pages.lastIndex)
                    if (!last.link) bytes -= last.size
                }
                if (pages.isEmpty()) {
                    manifest.delete()
                    return@launch
                }
                val preview = File(folder, "cover.jpg")
                if (cover.isFile) Files.move(cover.toPath(), preview.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                else preview.delete()
                Files.move(index.toPath(), manifest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                if (complete) {
                    val images = pages.mapNotNullTo(mutableSetOf()) { if (it.link) null else it.image?.file?.name }
                    update(listOf(commit(folder, images)) + sessions.value.orEmpty())
                }
            } catch (_: Exception) {
                // 未完整写入的会话不出现在历史列表中
            } finally {
                if (complete) {
                    folder.deleteRecursively()
                    synchronized(active) { active.remove(folder.name) }
                }
            }
        }
    }

    internal fun createCover(image: BrowserHistoryImage, destination: File): Boolean {
        val bitmap = decodeImageStream(240, null, false) { image.open() } ?: return false
        return try {
            destination.outputStream().buffered().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        } finally {
            bitmap.recycle()
        }
    }

    companion object {
        private var instance: BrowserHistory? = null

        @Synchronized
        fun get(context: Context, limit: Int): BrowserHistory =
            instance ?: BrowserHistory(File(context.noBackupFilesDir, "browser-history"), limit).also { instance = it }
    }
}
