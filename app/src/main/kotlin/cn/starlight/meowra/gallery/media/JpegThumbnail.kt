package cn.starlight.meowra.gallery.media

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.annotation.Keep
import androidx.compose.ui.unit.IntSize
import androidx.exifinterface.media.ExifInterface
import cn.starlight.meowra.util.centerCrop
import cn.starlight.meowra.util.exifOrientation
import cn.starlight.meowra.util.previewScale
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine

@Keep
internal class JpegThumbnail private constructor(private val tile: IntSize) {
    @Volatile private var cancelled = false
    private var pixels: Bitmap? = null
    private var scaledWidth = 0
    private var scaledHeight = 0

    private external fun decodeNative(fd: Int): Boolean

    // 原生解码器回调，按目标尺寸准备位图
    private fun prepare(width: Int, height: Int, exif: ByteArray?): Int {
        if (cancelled) return 0
        if (exif != null && exifOrientation(exif, thumbnail = true) != ExifInterface.ORIENTATION_NORMAL) return 0
        val scale = tile.previewScale(width, height)
        val w = (width * scale).roundToInt().coerceAtLeast(1)
        val h = (height * scale).roundToInt().coerceAtLeast(1)
        val numerator = maxOf((w - 1) * 8 / width, (h - 1) * 8 / height) + 1
        val decodedWidth = (width * numerator + 7) / 8
        val decodedHeight = (height * numerator + 7) / 8
        if (cancelled || decodedWidth.toLong() * decodedHeight > 2L * 1024 * 1024) return 0
        val crop = tile.centerCrop(w, h)
        scaledWidth = w
        scaledHeight = h
        pixels = Bitmap.createBitmap(crop.width(), crop.height(), Bitmap.Config.ARGB_8888, false)
        return numerator
    }

    companion object {
        suspend fun decode(file: File, tile: IntSize): Bitmap? {
            val context = currentCoroutineContext()
            context.ensureActive()
            if (tile.width <= 0 || tile.height <= 0) return null
            val request = JpegThumbnail(tile)
            try {
                val decoded = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                    suspendCancellableCoroutine { continuation ->
                        continuation.invokeOnCancellation { request.cancelled = true }
                        continuation.resumeWith(runCatching { !request.cancelled && request.decodeNative(descriptor.fd) })
                    }
                }
                context.ensureActive()
                if (!decoded) return null
                return request.pixels.also { request.pixels = null }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                return null
            } finally {
                request.pixels?.recycle()
            }
        }
    }
}
