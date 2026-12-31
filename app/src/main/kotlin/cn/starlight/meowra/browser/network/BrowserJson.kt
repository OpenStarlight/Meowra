package cn.starlight.meowra.browser.network

import android.util.JsonReader
import android.util.JsonToken
import cn.starlight.meowra.util.encodeUrlPipes
import cn.starlight.meowra.util.unescapeUrlSlashes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ResponseBody
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.SequenceInputStream
import java.net.URI

private val jsonKeyPattern = Regex("""(?:[^.\[\]]+|\[\d+])(?:\.[^.\[\]]+|\[\d+])*""")
private val jsonKeyPart = Regex("""([^.\[\]]+)|\[(\d+)]""")

internal fun CoroutineScope.browserJsonInput(body: ResponseBody): BufferedInputStream =
    object : FilterInputStream(body.byteStream()) {
        private var remaining = 1024 * 1024

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            ensureActive()
            val read = super.read(buffer, offset, minOf(length, remaining + 1))
            if (read > remaining) throw IOException("JSON response is too large")
            if (read > 0) remaining -= read
            return read
        }
    }.buffered()

internal suspend fun resolveBrowserJsonLinks(
    url: String, key: String, count: Int, userAgent: String, disableCache: Boolean,
    onPreviewLink: (String) -> Unit = {},
): List<String>? {
    if (count < 1) return null
    return try {
        withTimeoutOrNull(15_000) {
            withContext(Dispatchers.IO) {
                val field = key.trim()
                val path = if (field.isEmpty()) null else {
                    if (field.length > 1024 || !jsonKeyPattern.matches(field)) return@withContext null
                    jsonKeyPart.findAll(field).toList()
                }
                var address = browserJsonHttpUri(url) ?: return@withContext null
                val visited = mutableSetOf<String>()
                repeat(6) {
                    ensureActive()
                    if (!visited.add(address.toString().substringBefore('#'))) return@withContext null
                    var redirect: String? = null
                    val links = browserGet(address, userAgent, "application/json, */*;q=0.8", disableCache) { response ->
                        when (response.code) {
                            301, 302, 303, 307, 308 -> {
                                redirect = response.header("Location")?.trim()?.takeIf { it.isNotEmpty() }
                                return@browserGet null
                            }
                            !in 200..299 -> return@browserGet null
                        }
                        browserJsonInput(response.body).use { readBrowserJsonLinks(it, path, count, onPreviewLink) }
                    }
                    val location = redirect ?: return@withContext links
                    val redirected = if (location.startsWith('?')) {
                        address.toString().substringBefore('#').substringBefore('?') + location
                    } else address.resolve(location.encodeUrlPipes()).toString()
                    address = browserJsonHttpUri(redirected) ?: return@withContext null
                }
                null
            }
        }
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        null
    }
}

private fun readBrowserJsonLinks(
    input: BufferedInputStream, path: List<MatchResult>?, count: Int, onPreviewLink: (String) -> Unit,
): List<String> {
    val links = mutableListOf<String>()
    // 去掉 UTF-8 BOM，再用数组包住响应以兼容顶层字符串
    input.mark(3)
    if (input.read() != 0xef || input.read() != 0xbb || input.read() != 0xbf) input.reset()
    val wrapped = SequenceInputStream("[".byteInputStream(), SequenceInputStream(input, "]".byteInputStream()))
    JsonReader(wrapped.reader()).use { reader ->
        fun collect(depth: Int, position: Int) {
            if (depth >= 64) throw IOException("JSON nesting is too deep")
            val part = path?.getOrNull(position)
            when (reader.peek()) {
                JsonToken.STRING -> {
                    val value = reader.nextString()
                    if (part == null) browserJsonHttpUri(value.trim())?.let {
                        links.add(it.toASCIIString())
                        if (links.size <= 2) onPreviewLink(links.last())
                    }
                }
                JsonToken.BEGIN_OBJECT -> {
                    val name = part?.groups?.get(1)?.value
                    reader.beginObject()
                    while (reader.hasNext()) {
                        val next = reader.nextName()
                        if (path == null || next == name) collect(depth + 1, position + 1) else reader.skipValue()
                        if (links.size == count) return
                    }
                    reader.endObject()
                }
                JsonToken.BEGIN_ARRAY -> {
                    val subscript = part?.groups?.get(2)?.value
                    val index = subscript?.toIntOrNull()
                    var next = 0
                    reader.beginArray()
                    while (reader.hasNext()) {
                        // 只有显式下标消耗键路径，省略下标时在每个元素里继续匹配同一段
                        when {
                            subscript == null -> collect(depth + 1, position)
                            next == index -> collect(depth + 1, position + 1)
                            else -> reader.skipValue()
                        }
                        if (links.size == count) return
                        next++
                    }
                    reader.endArray()
                }
                else -> reader.skipValue()
            }
        }
        reader.beginArray()
        if (reader.hasNext()) collect(0, 0)
        if (links.size < count) {
            reader.endArray()
            if (reader.peek() != JsonToken.END_DOCUMENT) throw IOException("Unexpected JSON content")
        }
    }
    return links
}

internal fun browserJsonHttpUri(value: String): URI? {
    if (!value.startsWith("https:", true) && !value.startsWith("http:", true)) return null
    return runCatching { URI(value.unescapeUrlSlashes().encodeUrlPipes()) }.getOrNull()
        ?.takeIf { !it.host.isNullOrBlank() && it.port in -1..65535 }
}
