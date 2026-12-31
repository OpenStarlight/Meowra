package cn.starlight.meowra.browser.image

import java.io.File
import java.io.IOException
import java.util.Base64

internal fun extractBrowserArchiveImage(archive: File, image: File, addresses: List<String>): String? {
    val keys = addresses.map { it.substringBefore('#') }
    if (keys.isEmpty()) return null
    return try {
        archive.bufferedReader().use { input ->
            val contentType = generateSequence(input::readLine).takeWhile { it.isNotEmpty() }.toList()
                .dropWhile { !it.startsWith("Content-Type:", ignoreCase = true) }
                .let { lines -> lines.firstOrNull().orEmpty() + lines.drop(1).takeWhile { it.first().isWhitespace() }.joinToString(" ") }
            val boundary = Regex("\\bboundary\\s*=\\s*\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(contentType)
                ?.groupValues?.get(1)?.let { "--$it" } ?: return null
            val end = "$boundary--"
            var bestIndex = keys.size
            var bestMime: String? = null
            var line = input.readLine()
            while (line != null && line != end) {
                if (line != boundary) {
                    line = input.readLine()
                    continue
                }
                val headers = generateSequence(input::readLine).takeWhile { it.isNotEmpty() }.associate {
                    it.substringBefore(':').lowercase() to it.substringAfter(':').trim()
                }
                val mime = headers["content-type"].orEmpty().substringBefore(';').trim().lowercase()
                val index = headers["content-location"]?.let { keys.indexOf(it.substringBefore('#')) } ?: -1
                val encoding = headers["content-transfer-encoding"]?.lowercase()
                line = input.readLine()
                if (!mime.startsWith("image/") || index !in 0 until bestIndex ||
                    (encoding != "base64" && encoding != "quoted-printable")
                ) continue

                val decoder = Base64.getDecoder()
                image.outputStream().buffered().use { output ->
                    var hardBreak = false
                    while (true) {
                        val body = line ?: break
                        if (body == boundary || body == end) break
                        if (encoding == "base64") {
                            // Chromium 的 Base64 每行都在完整编码组后换行
                            output.write(decoder.decode(body))
                        } else {
                            if (hardBreak) output.write(byteArrayOf(13, 10))
                            hardBreak = !body.endsWith('=')
                            var offset = 0
                            while (offset < body.length) {
                                val ch = body[offset++]
                                if (ch != '=') output.write(ch.code)
                                else if (offset < body.length) {
                                    val first = body.getOrNull(offset++)?.digitToIntOrNull(16) ?: return null
                                    val second = body.getOrNull(offset++)?.digitToIntOrNull(16) ?: return null
                                    output.write(first * 16 + second)
                                }
                            }
                        }
                        line = input.readLine()
                    }
                }
                if (line == null || image.length() == 0L) return null
                if (index == 0) return mime
                bestIndex = index
                bestMime = mime
            }
            bestMime
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
