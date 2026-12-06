package cn.starlight.meowra.browser

import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.WebView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import java.io.File
import java.util.Base64

internal data class BrowserImage(val file: File, val name: String, val mime: String)

internal suspend fun WebView.captureBrowserImage(cacheDir: File, isCurrent: () -> Boolean): BrowserImage? {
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
        val source = Uri.parse(address)
        val output = File.createTempFile("browser-", ".image", cacheDir).also { image = it }
        val mime = if (source.scheme.equals("data", true)) {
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
            try {
                saveWebArchive(snapshot.path, false) { path ->
                    if (!finished.complete(path)) snapshot.delete()
                }
                if (withTimeoutOrNull(15_000) { finished.await() } == null || !isCurrent()) return null
            } finally {
                finished.cancel()
            }
            if (selectedImage() != raw || !isCurrent()) return null
            withContext(Dispatchers.IO) {
                extractBrowserArchiveImage(snapshot, output, addresses)
            }
        } ?: return null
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
