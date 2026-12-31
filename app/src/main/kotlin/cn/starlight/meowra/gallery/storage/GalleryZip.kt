package cn.starlight.meowra.gallery.storage

import cn.starlight.meowra.gallery.GalleryImage
import kotlinx.coroutines.ensureActive
import java.io.InputStream
import java.io.OutputStream
import java.text.Normalizer
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.CoroutineContext

internal class GalleryZip(output: OutputStream, private val caller: CoroutineContext) : ZipOutputStream(output.buffered(512 * 1024)) {
    private val entries = GalleryExportNames()
    private val buffer = ByteArray(128 * 1024)

    init {
        // 原图直接打包，保留流式校验，避免二次压缩和默认的 512 字节小块写入
        setLevel(Deflater.NO_COMPRESSION)
        buf = ByteArray(buffer.size)
    }

    fun add(image: GalleryImage, input: InputStream) {
        val name = entries.unique(image.name.substringBeforeLast('.'), image.originalExtension, "image")
        putNextEntry(ZipEntry(name).apply { time = image.savedAtMillis })
        while (true) {
            caller.ensureActive()
            val count = input.read(buffer)
            caller.ensureActive()
            if (count < 0) break
            write(buffer, 0, count)
        }
        closeEntry()
    }
}

internal class GalleryExportNames {
    private val nextSuffix = hashMapOf<String, Int>()
    private val reserved = Regex("(?i)CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³]")

    fun reserve(name: String) {
        nextSuffix[Normalizer.normalize(name, Normalizer.Form.NFC).lowercase()] = 2
    }

    fun unique(name: String, extension: String, fallback: String): String {
        var base = buildString {
            for (char in Normalizer.normalize(name, Normalizer.Form.NFC)) {
                append(if (char.isISOControl() || char in "\\/:*?\"<>|") '_' else char)
            }
        }.trim(' ', '.').ifEmpty { fallback }
        if (base.codePointCount(0, base.length) > 55) base = base.substring(0, base.offsetByCodePoints(0, 55)).trimEnd(' ', '.')
        if (reserved.matches(base.substringBefore('.'))) base = "_$base"
        val first = "$base.$extension"
        val key = first.lowercase()
        var number = nextSuffix.putIfAbsent(key, 2) ?: return first
        while (true) {
            val candidate = "$base (${number++}).$extension"
            if (nextSuffix.putIfAbsent(candidate.lowercase(), 2) == null) {
                nextSuffix[key] = number
                return candidate
            }
        }
    }
}
