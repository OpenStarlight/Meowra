package cn.starlight.meowra.browser

import android.util.JsonReader
import android.util.JsonToken
import cn.starlight.meowra.util.encodeUrlPipes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URI

internal suspend fun resolveBrowserJsonLink(url: String, key: String, userAgent: String, disableCache: Boolean): String? {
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
                        val content = connection.inputStream.use { input ->
                            val output = ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            while (true) {
                                ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                if (output.size() + count > 1024 * 1024) return@withContext null
                                output.write(buffer, 0, count)
                            }
                            output.toString(Charsets.UTF_8.name()).removePrefix("\uFEFF")
                        }
                        ensureActive()
                        // Android 的 JsonReader 要求顶层是对象或数组，包一层以兼容顶层字符串
                        return@withContext JsonReader(StringReader("[$content]")).use { reader ->
                            reader.beginArray()
                            if (!reader.hasNext()) return@use null
                            val result = reader.findBrowserJsonLink(path)
                            reader.endArray()
                            result.takeIf { reader.peek() == JsonToken.END_DOCUMENT }
                        }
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

private fun JsonReader.findBrowserJsonLink(path: List<MatchResult>?, depth: Int = 0): String? {
    if (depth >= 64) throw IOException("JSON nesting is too deep")
    val part = path?.getOrNull(depth)
    return when (peek()) {
        JsonToken.STRING -> nextString().trim().let { value ->
            if (part == null) browserJsonHttpUri(value)?.toASCIIString() else null
        }
        JsonToken.BEGIN_OBJECT -> {
            var result: String? = null
            val name = part?.groups?.get(1)?.value
            beginObject()
            while (hasNext()) {
                val next = nextName()
                if (result == null && (path == null || next == name)) result = findBrowserJsonLink(path, depth + 1)
                else skipValue()
            }
            endObject()
            result
        }
        JsonToken.BEGIN_ARRAY -> {
            var result: String? = null
            val index = part?.groups?.get(2)?.value?.toIntOrNull()
            var next = 0
            beginArray()
            while (hasNext()) {
                if (result == null && (path == null || next == index)) result = findBrowserJsonLink(path, depth + 1)
                else skipValue()
                next++
            }
            endArray()
            result
        }
        else -> {
            skipValue()
            null
        }
    }
}

private fun browserJsonHttpUri(value: String): URI? = runCatching { URI(value.encodeUrlPipes()) }.getOrNull()?.takeIf {
    (it.scheme.equals("https", true) || it.scheme.equals("http", true)) &&
        !it.host.isNullOrBlank() && it.port in -1..65535
}
