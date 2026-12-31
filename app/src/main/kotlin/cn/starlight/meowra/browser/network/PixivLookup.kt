package cn.starlight.meowra.browser.network

import android.util.JsonReader
import android.util.JsonToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URI

private const val pixivArtworkPath = """/(?:[a-z]{2}(?:-[a-z]{2})?/)?artworks/([0-9]+)"""
private val pixivArtworkPathInput = Regex("""$pixivArtworkPath/?(?:[?#]\S*)?""", RegexOption.IGNORE_CASE)
private val pixivArtworkLink = Regex(
    """(?:https?://|(?<![\w./@:-]))(?:www\.)?pixiv\.net$pixivArtworkPath/?(?=$|[?#\s\p{Z}\p{Pe}\p{Pf}<>"'…。，、！？；：,;!:]|\.(?=$|[\s\p{Pe}\p{Pf}]))""",
    RegexOption.IGNORE_CASE,
)

internal fun extractPixivPid(input: String): String? {
    val text = input.trim()
    val pid = if (text.all { it in '0'..'9' }) text else pixivArtworkPathInput.matchEntire(text)?.groupValues?.get(1)
    return pid?.toLongOrNull()?.takeIf { it > 0 }?.toString()
        ?: pixivArtworkLink.findAll(text).firstNotNullOfOrNull { match ->
            match.groupValues[1].toLongOrNull()?.takeIf { it > 0 }?.toString()
        }
}

internal fun pixivArtworkPidFromUrl(address: String): String? {
    val uri = runCatching { URI(address) }.getOrNull() ?: return null
    if (uri.rawUserInfo != null || !(uri.host.equals("pixiv.net", true) || uri.host.equals("www.pixiv.net", true))) return null
    if (uri.scheme.equals("https", true)) {
        if (uri.port != -1 && uri.port != 443) return null
    } else if (!uri.scheme.equals("http", true) || uri.port != -1 && uri.port != 80) return null
    val path = uri.rawPath ?: return null
    return pixivArtworkPathInput.matchEntire(path)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }?.toString()
}

internal fun URI.isPixivOriginal(): Boolean =
    scheme.equals("https", true) && host.equals("i.pximg.net", true) &&
        rawUserInfo == null && (port == -1 || port == 443) && rawPath?.startsWith("/img-original/") == true

private fun JsonReader.readPixivOriginal(): String? {
    var original: URI? = null
    beginObject()
    while (hasNext()) {
        if (nextName() != "urls") {
            skipValue()
            continue
        }
        beginObject()
        while (hasNext()) {
            if (nextName() == "original") original = browserJsonHttpUri(nextString()) else skipValue()
        }
        endObject()
    }
    endObject()
    return original?.takeIf { it.isPixivOriginal() }?.toASCIIString()
}

internal suspend fun resolvePixivOriginalLinks(
    pid: String, userAgent: String, onPreviewLink: (String) -> Unit = {},
): List<String>? {
    if (pid.length !in 1..19 || pid.any { it !in '0'..'9' } || (pid.toLongOrNull() ?: 0L) <= 0) return null
    return try {
        withTimeoutOrNull(15_000) {
            browserGet(
                URI("https://www.pixiv.net/ajax/illust/$pid/pages"), userAgent, "application/json",
                disableCache = true, referer = "https://www.pixiv.net/",
            ) { response ->
                when (response.code) {
                    403, 404 -> return@browserGet emptyList()
                    200 -> Unit
                    else -> return@browserGet null
                }
                if (response.body.contentLength() > 1024L * 1024) return@browserGet null
                JsonReader(browserJsonInput(response.body).reader()).use { reader ->
                    val originals = mutableListOf<String>()
                    var success = false
                    var hasPages = false
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "error" -> {
                                if (success) return@browserGet null
                                success = if (reader.peek() == JsonToken.STRING) reader.nextString().equals("false", true)
                                else !reader.nextBoolean()
                                if (!success) return@browserGet null
                                originals.take(2).forEach(onPreviewLink)
                            }
                            "body" -> {
                                if (hasPages) return@browserGet null
                                hasPages = true
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    ensureActive()
                                    val link = reader.readPixivOriginal() ?: return@browserGet null
                                    originals.add(link)
                                    if (success && originals.size <= 2) onPreviewLink(link)
                                }
                                reader.endArray()
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                    originals.takeIf { success && hasPages && reader.peek() == JsonToken.END_DOCUMENT }
                }
            }
        }
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        null
    }
}
