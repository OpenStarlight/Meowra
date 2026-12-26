package cn.starlight.meowra.browser

import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.WebView
import cn.starlight.meowra.util.encodeUrlPipes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import java.io.File
import java.net.URI
import java.util.Base64
import kotlin.time.TimeSource

internal data class BrowserImage(val file: File, val name: String, val mime: String)

internal suspend fun BrowserHistoryImage.copyForGallery(cacheDir: File, isCurrent: () -> Boolean): BrowserImage? {
    var temporary: File? = null
    return try {
        val image = withContext(Dispatchers.IO) {
            val output = File.createTempFile("history-", ".image", cacheDir).also { temporary = it }
            open().use { input ->
                output.outputStream().use { destination ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        destination.write(buffer, 0, count)
                    }
                }
            }
            val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: mime.substringAfter('/').substringBefore('+')
            BrowserImage(output, "history-${file.nameWithoutExtension}.$extension", mime)
        }
        if (isCurrent()) image.also { temporary = null } else null
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        null
    } finally {
        temporary?.delete()
    }
}

private val pixivMasterPath = Regex("""/(?:c/[^/]+/)?img-master(/img/(?:[^/]+/)*[^/]+)_master[0-9]+(\.[A-Za-z0-9]+)$""")

internal fun imageReferer(address: String): String? {
    val source = runCatching { URI(address) }.getOrNull() ?: return null
    if (!source.scheme.equals("https", true) || source.rawUserInfo != null || (source.port != -1 && source.port != 443)) return null
    val host = source.host?.lowercase() ?: return null
    return when {
        host == "i.pximg.net" -> "https://www.pixiv.net/"
        host == "sinaimg.cn" || host.endsWith(".sinaimg.cn") ||
            host == "sinaimg.com" || host.endsWith(".sinaimg.com") -> "https://weibo.com/"
        else -> null
    }
}

private fun pixivOriginalAddress(address: String): URI? {
    val source = runCatching { URI(address.encodeUrlPipes()) }.getOrNull() ?: return null
    if ((!source.scheme.equals("https", true) && !source.scheme.equals("http", true)) ||
        source.host.isNullOrBlank() || source.rawUserInfo != null || source.port !in -1..65535
    ) return null
    val rawPath = source.rawPath ?: return null
    val match = pixivMasterPath.find(rawPath) ?: return null
    val path = rawPath.replaceRange(match.range, "/img-original${match.groupValues[1]}${match.groupValues[2]}")
    return URI("${source.scheme}://${source.rawAuthority}$path" +
        source.rawQuery?.let { "?$it" }.orEmpty())
}

internal suspend fun downloadBrowserOriginal(
    address: URI, userAgent: String, output: File, refererFix: Boolean,
    onDownloadProgress: (Float?) -> Unit,
): String? = try {
    withTimeoutOrNull(12_000) {
        onDownloadProgress(null)
        browserGet(
            address, userAgent, "image/*", download = true,
            referer = if (refererFix) imageReferer(address.toString()) else null,
        ) { response ->
            val limit = 64L * 1024 * 1024
            if (response.code != 200) return@browserGet null
            val length = response.body.contentLength()
            if (length == 0L || length > limit) return@browserGet null
            var copied = 0L
            if (length > 0L) launch(Dispatchers.Main) { onDownloadProgress(0f) }
            var lastUpdate = TimeSource.Monotonic.markNow()
            val input = response.body.byteStream()
            output.outputStream().buffered(64 * 1024).use { file ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    copied += count
                    if (copied > limit) return@browserGet null
                    file.write(buffer, 0, count)
                    if (length > 0L && copied < length && lastUpdate.elapsedNow().inWholeMilliseconds >= 80) {
                        val progress = copied.toFloat() / length
                        launch(Dispatchers.Main) { onDownloadProgress(progress) }
                        lastUpdate = TimeSource.Monotonic.markNow()
                    }
                }
            }
            if (copied == 0L || (length >= 0L && copied != length)) return@browserGet null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(output.path, bounds)
            bounds.outMimeType?.takeIf { it.startsWith("image/") && bounds.outWidth > 0 && bounds.outHeight > 0 }
                ?.also { if (length > 0L) launch(Dispatchers.Main) { onDownloadProgress(1f) } }
        }
    }
} catch (error: Exception) {
    if (error is CancellationException) throw error
    null
}

internal suspend fun WebView.captureBrowserImage(
    cacheDir: File, highQualitySave: Boolean, refererFix: Boolean,
    onDownloadProgress: (Float?) -> Unit, onDownloadFinished: () -> Unit, knownOriginal: String? = null, isCurrent: () -> Boolean,
): BrowserImage? {
    if (!isCurrent()) return null
    var archive: File? = null
    var image: File? = null
    var captured = false
    try {
        val selectImage = """
            (function () {
                if (document.contentType.indexOf('image/') === 0) {
                    var direct = document.images[0];
                    return document.readyState === 'complete' && (!direct || (direct.complete && direct.naturalWidth))
                        ? [location.href, location.href] : [];
                }
                var viewport = window.visualViewport;
                var left = viewport ? viewport.offsetLeft : 0;
                var top = viewport ? viewport.offsetTop : 0;
                var right = left + (viewport ? viewport.width : window.innerWidth);
                var bottom = top + (viewport ? viewport.height : window.innerHeight);
                function visibleArea(element, minimum) {
                    var rect = element.getBoundingClientRect();
                    var area = Math.max(0, Math.min(rect.right, right) - Math.max(rect.left, left)) *
                               Math.max(0, Math.min(rect.bottom, bottom) - Math.max(rect.top, top));
                    if (area <= minimum || getComputedStyle(element).visibility !== 'visible') return 0;
                    var ancestor = element;
                    while (ancestor && getComputedStyle(ancestor).opacity !== '0') ancestor = ancestor.parentElement;
                    return ancestor ? 0 : area;
                }
                var images = Array.from(document.images);
                var best = null;
                var bestArea = 0;
                images.forEach(function (img) {
                    if (!img.complete || !img.naturalWidth || !img.currentSrc) return;
                    var area = visibleArea(img, bestArea);
                    if (area > 0) {
                        best = img;
                        bestArea = area;
                    }
                });
                if (best) {
                    var current = best.currentSrc;
                    var src = best.getAttribute('src') ? best.src : current;
                    function shared(address) {
                        var key = address.split('#')[0];
                        return images.some(function (img) {
                            return img !== best && img.currentSrc && img.currentSrc !== current && img.src.split('#')[0] === key;
                        });
                    }
                    var picture = best.parentElement && best.parentElement.tagName === 'PICTURE';
                    var safeSrc = shared(src) ? '' : src;
                    var safeCurrent = shared(current) ? '' : current;
                    // Chromium 对普通 img 和 picture 使用不同的归档地址
                    return picture ? [current, safeCurrent, safeSrc] : [current, safeSrc, safeCurrent];
                }
                if (document.readyState !== 'complete') return [];
                var elements = document.querySelectorAll('*');
                var background = '';
                for (var i = 0; i < elements.length; i++) {
                    var element = elements[i];
                    var style = getComputedStyle(element);
                    var match = /^url\("([^"]+)"\)$/.exec(style.backgroundImage);
                    if (!match) continue;
                    var area = visibleArea(element, bestArea);
                    if (area > 0) {
                        background = match[1];
                        bestArea = area;
                    }
                }
                return background ? [background, background] : [];
            })()
        """.trimIndent()
        suspend fun selectedImage(): String? {
            val selection = CompletableDeferred<String?>()
            evaluateJavascript(selectImage) { selection.complete(it) }
            return withTimeoutOrNull(2_000) { selection.await() }
        }
        val raw = selectedImage() ?: return null
        if (!isCurrent()) return null
        val selected = JSONArray(raw)
        val address = selected.optString(0).takeIf { it.isNotBlank() } ?: return null
        val addresses = listOf(selected.optString(1), selected.optString(2)).filter(String::isNotBlank).distinct()
        val output = File.createTempFile("browser-", ".image", cacheDir).also { image = it }
        val original = if (highQualitySave) pixivOriginalAddress(address) else null
        val originalMime = if (original == null) null else try {
            downloadBrowserOriginal(original, settings.userAgentString, output, refererFix, onDownloadProgress)
        } finally {
            onDownloadFinished()
        }
        if (original != null && (!isCurrent() || selectedImage() != raw || !isCurrent())) return null
        val source = Uri.parse(if (originalMime != null) original.toString() else address)
        val mime = originalMime ?: (if (source.scheme.equals("data", true)) {
            withContext(Dispatchers.IO) {
                val comma = address.indexOf(',')
                if (comma <= 5) return@withContext null
                val header = address.substring(5, comma)
                val type = header.substringBefore(';').lowercase().takeIf { it.startsWith("image/") }
                    ?: return@withContext null
                val payload = URLUtil.decode(address.substring(comma + 1).substringBefore('#').toByteArray())
                if (header.endsWith(";base64", ignoreCase = true)) {
                    output.writeBytes(Base64.getDecoder().decode(payload.toString(Charsets.US_ASCII).filterNot(Char::isWhitespace)))
                } else output.writeBytes(payload)
                type
            }
        } else {
            if (addresses.isEmpty()) return null
            val snapshot = File.createTempFile("browser-", ".mhtml", cacheDir).also { archive = it }
            val finished = CompletableDeferred<String?>()
            val archived = try {
                saveWebArchive(snapshot.path, false) { path ->
                    if (!finished.complete(path)) snapshot.delete()
                }
                withTimeoutOrNull(15_000) { finished.await() } != null
            } finally {
                finished.cancel()
            }
            if (!isCurrent() || (!archived && knownOriginal != address)) return null
            if (selectedImage() != raw || !isCurrent()) return null
            if (archived) withContext(Dispatchers.IO) {
                extractBrowserArchiveImage(snapshot, output, addresses)
            } else null
        }) ?: if (knownOriginal == address && isCurrent()) {
            try {
                downloadBrowserOriginal(URI(address), settings.userAgentString, output, refererFix, onDownloadProgress)
            } finally {
                onDownloadFinished()
            }
        } else null
        if (mime == null) return null
        if (!isCurrent() || output.length() == 0L) return null
        val types = MimeTypeMap.getSingleton()
        val name = source.lastPathSegment.takeIf { source.scheme in listOf("http", "https") }.orEmpty()
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(150)
        val ext = name.substringAfterLast('.', "").lowercase()
        val extension = types.getExtensionFromMimeType(mime) ?: when (mime) {
            "image/avif" -> "avif"
            "image/apng" -> "apng"
            "image/jxl" -> "jxl"
            "image/svg+xml" -> "svg"
            else -> mime.substringAfter('/').takeWhile { it.isLetterOrDigit() }.ifEmpty { "img" }
        }
        val filename = if (ext.isNotEmpty() && (types.getMimeTypeFromExtension(ext) == mime || ext == extension)) name
        else "${name.substringBeforeLast('.').trim('.').ifBlank { "image" }}.$extension"
        captured = true
        return BrowserImage(output, filename, mime)
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        return null
    } finally {
        archive?.delete()
        if (!captured) image?.delete()
    }
}
