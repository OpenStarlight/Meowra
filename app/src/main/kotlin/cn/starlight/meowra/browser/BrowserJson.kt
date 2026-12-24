package cn.starlight.meowra.browser

import android.util.JsonReader
import android.util.JsonToken
import cn.starlight.meowra.util.encodeUrlPipes
import cn.starlight.meowra.util.unescapeUrlSlashes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.SequenceInputStream
import java.net.HttpURLConnection
import java.net.URI

internal suspend fun resolveBrowserJsonLinks(
    url: String, key: String, count: Int, userAgent: String, disableCache: Boolean,
): List<String>? {
    if (count < 1) return null
    val field = key.trim()
    val path = if (field.isEmpty()) null else {
        if (field.length > 1024 || !Regex("""(?:[^.\[\]]+|\[\d+])(?:\.[^.\[\]]+|\[\d+])*""").matches(field)) return null
        Regex("""([^\.\[\]]+)|\[(\d+)]""").findAll(field).toList()
    }
    return try {
        withTimeoutOrNull(15_000) {
            withContext(Dispatchers.IO) {
                var address = browserJsonHttpUri(url) ?: return@withContext null
                repeat(6) {
                    ensureActive()
                    val connection = address.toURL().openConnection() as HttpURLConnection
                    try {
                        connection.instanceFollowRedirects = false
                        connection.connectTimeout = 5_000
                        connection.readTimeout = 5_000
                        connection.useCaches = !disableCache
                        connection.setRequestProperty("User-Agent", userAgent)
                        connection.setRequestProperty("Accept", "application/json, */*;q=0.8")
                        if (disableCache) connection.setRequestProperty("Cache-Control", "no-cache, no-store")
                        val status = connection.responseCode
                        if (status in listOf(301, 302, 303, 307, 308)) {
                            val location = connection.getHeaderField("Location")?.trim()?.takeIf { it.isNotEmpty() }
                                ?: return@withContext null
                            val redirected = if (location.startsWith('?')) {
                                address.toString().substringBefore('#').substringBefore('?') + location
                            } else address.resolve(location.encodeUrlPipes()).toString()
                            address = browserJsonHttpUri(redirected) ?: return@withContext null
                            return@repeat
                        }
                        if (status !in 200..299) return@withContext null
                        val input = object : FilterInputStream(connection.inputStream) {
                            private var remaining = 1024 * 1024

                            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                                ensureActive()
                                val read = super.read(buffer, offset, minOf(length, remaining + 1))
                                if (read > remaining) throw IOException("JSON response is too large")
                                if (read > 0) remaining -= read
                                return read
                            }
                        }
                        return@withContext input.buffered().use { readBrowserJsonLinks(it, path, count) }
                    } finally {
                        connection.disconnect()
                    }
                }
                null
            }
        }
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        null
    }
}

private fun readBrowserJsonLinks(input: BufferedInputStream, path: List<MatchResult>?, count: Int): List<String> {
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
                    if (part == null) browserJsonHttpUri(value.trim())?.let { links.add(it.toASCIIString()) }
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

internal fun browserJsonHttpUri(value: String): URI? = runCatching {
    URI(value.unescapeUrlSlashes().encodeUrlPipes())
}.getOrNull()?.takeIf {
    (it.scheme.equals("https", true) || it.scheme.equals("http", true)) &&
        !it.host.isNullOrBlank() && it.port in -1..65535
}
