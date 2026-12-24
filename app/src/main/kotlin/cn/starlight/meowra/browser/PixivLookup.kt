package cn.starlight.meowra.browser

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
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

internal fun URI.isPixivOriginal(): Boolean =
    scheme.equals("https", true) && host.equals("i.pximg.net", true) &&
        rawUserInfo == null && (port == -1 || port == 443) && rawPath?.startsWith("/img-original/") == true

internal suspend fun resolvePixivOriginalLinks(pid: String, userAgent: String): List<String>? {
    if (pid.length !in 1..19 || pid.any { it !in '0'..'9' } || (pid.toLongOrNull() ?: 0L) <= 0) return null
    return try {
        withTimeoutOrNull(15_000) {
            withContext(Dispatchers.IO) {
                val connection = URI("https://www.pixiv.net/ajax/illust/$pid/pages").toURL().openConnection() as HttpURLConnection
                try {
                    connection.instanceFollowRedirects = false
                    connection.connectTimeout = 5_000
                    connection.readTimeout = 5_000
                    connection.useCaches = false
                    connection.setRequestProperty("User-Agent", userAgent)
                    connection.setRequestProperty("Accept", "application/json")
                    connection.setRequestProperty("Referer", "https://www.pixiv.net/")
                    connection.setRequestProperty("Cache-Control", "no-cache, no-store")
                    when (connection.responseCode) {
                        HttpURLConnection.HTTP_FORBIDDEN, HttpURLConnection.HTTP_NOT_FOUND -> return@withContext emptyList()
                        HttpURLConnection.HTTP_OK -> Unit
                        else -> return@withContext null
                    }
                    val content = connection.inputStream.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (output.size() + count > 1024 * 1024) return@withContext null
                            output.write(buffer, 0, count)
                        }
                        output.toString(Charsets.UTF_8.name())
                    }
                    ensureActive()
                    val response = JSONObject(content)
                    if (response.getBoolean("error")) return@withContext null
                    val pages = response.getJSONArray("body")
                    val originals = ArrayList<String>(pages.length())
                    for (index in 0 until pages.length()) {
                        val original = pages.getJSONObject(index).getJSONObject("urls").getString("original")
                        val uri = browserJsonHttpUri(original) ?: return@withContext null
                        if (!uri.isPixivOriginal()) return@withContext null
                        originals.add(uri.toASCIIString())
                    }
                    originals
                } finally {
                    connection.disconnect()
                }
            }
        }
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        null
    }
}
