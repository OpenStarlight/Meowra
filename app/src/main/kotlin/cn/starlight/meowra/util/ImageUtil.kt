package cn.starlight.meowra.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import androidx.compose.ui.unit.IntSize
import androidx.exifinterface.media.ExifInterface
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive

internal fun decodeImageBitmap(context: Context, uri: Uri, maxSize: Int = 2560): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return decodeImageSource(ImageDecoder.createSource(context.contentResolver, uri), maxSize, maxSize)
    }
    return decodeImageStream(maxSize, null, false) { context.contentResolver.openInputStream(uri) }
}

internal fun imageFitWidthZoom(width: Int, height: Int, aspect: Float): Float {
    if (width <= 0 || height <= 0 || aspect <= 0f) return 1f
    val landscape = width > height
    if (if (landscape) aspect <= 1f else aspect >= 1f) return 1f
    val zoom = width / (height * aspect)
    return zoom.takeIf { it in 1f..(if (landscape) 2f else 1.5f) } ?: 1f
}

// 按填满预览框需要的比例解码，超长图限制在目标长边的两倍以内
internal fun IntSize.previewScale(sourceWidth: Int, sourceHeight: Int) = minOf(
    1f, maxOf(width.toFloat() / sourceWidth, height.toFloat() / sourceHeight),
    2f * maxOf(width, height) / maxOf(sourceWidth, sourceHeight),
)

internal fun IntSize.centerCrop(sourceWidth: Int, sourceHeight: Int): Rect {
    val scale = minOf(sourceWidth.toFloat() / width, sourceHeight.toFloat() / height)
    val w = (width * scale).roundToInt().coerceIn(1, sourceWidth)
    val h = (height * scale).roundToInt().coerceIn(1, sourceHeight)
    val left = (sourceWidth - w) / 2
    val top = (sourceHeight - h) / 2
    return Rect(left, top, left + w, top + h)
}

private fun editLimit(width: Int, height: Int, pixels: Long): Int {
    val scale = sqrt(pixels.toDouble() / (width.toLong() * height)).coerceAtMost(1.0)
    return (maxOf(width, height) * scale).toInt().coerceAtLeast(1)
}

@androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
private fun decodeImageSource(
    source: ImageDecoder.Source, maxWidth: Int, maxHeight: Int, fitWidth: Boolean = false, tileSize: IntSize? = null,
    editPixels: Long? = null, job: Job? = null,
): Bitmap =
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        job?.ensureActive()
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val size = info.size
        val zoom = if (fitWidth) imageFitWidthZoom(maxWidth, maxHeight, size.width.toFloat() / size.height) else 1f
        val limit = editPixels?.let { editLimit(size.width, size.height, it) }
        val scale = tileSize?.previewScale(size.width, size.height)
            ?: minOf(1f, (limit ?: maxWidth).toFloat() / size.width, (limit ?: maxHeight) * zoom / size.height)
        val width = (size.width * scale).roundToInt().coerceAtLeast(1)
        val height = (size.height * scale).roundToInt().coerceAtLeast(1)
        if (scale < 1f) decoder.setTargetSize(width, height)
        if (tileSize != null) {
            val crop = tileSize.centerCrop(width, height)
            if (crop.width() != width || crop.height() != height) decoder.setCrop(crop)
        }
    }

internal fun decodeImageBitmap(
    file: File,
    maxSize: Int = 2560,
    fitHeight: Int? = null,
    fitWidth: Boolean = false,
    tileSize: IntSize? = null,
    editPixels: Long? = null,
    job: Job? = null,
    openStream: (() -> InputStream)? = null,
): Bitmap? {
    job?.ensureActive()
    if (openStream == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return decodeImageSource(ImageDecoder.createSource(file), maxSize, fitHeight ?: maxSize, fitWidth && fitHeight != null, tileSize, editPixels, job)
    }
    return decodeImageStream(maxSize, fitHeight, fitWidth, tileSize, editPixels, job) { openStream?.invoke() ?: file.inputStream() }
}

internal fun decodeImageStream(
    maxSize: Int, fitHeight: Int?, fitWidth: Boolean, tileSize: IntSize? = null, editPixels: Long? = null,
    job: Job? = null, open: () -> InputStream?,
): Bitmap? {
    job?.ensureActive()
    val input = BufferedInputStream(open() ?: return null)
    return input.use {
        // 历史压缩流、内容 URI 和图库流共用同一份前缀，超过窗口时才重开
        input.mark(256 * 1024)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(input, null, options)
        job?.ensureActive()
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        fun rewind(): InputStream? = try {
            input.reset()
            input
        } catch (_: IOException) {
            input.close()
            open()
        }
        val orientation = try {
            rewind()?.let { source ->
                try {
                    imageOrientation(source, options.outMimeType)
                } finally {
                    if (source !== input) source.close()
                }
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        job?.ensureActive()
        val limit = editPixels?.let { editLimit(options.outWidth, options.outHeight, it) } ?: maxSize
        val pixels = rewind() ?: return null
        if (pixels === input) input.mark(0)
        pixels.use { decodePixels(it, options, orientation, limit, fitHeight, fitWidth, tileSize) }
    }
}

private fun decodePixels(
    input: InputStream, options: BitmapFactory.Options, orientation: Int,
    maxSize: Int, fitHeight: Int?, fitWidth: Boolean, tileSize: IntSize?,
): Bitmap? {
    val swapAxes = orientation in ExifInterface.ORIENTATION_TRANSPOSE..ExifInterface.ORIENTATION_ROTATE_270
    val tile = if (swapAxes && tileSize != null) IntSize(tileSize.height, tileSize.width) else tileSize
    val targetHeight = if (fitHeight != null && fitWidth) {
        val aspect = if (swapAxes) options.outHeight.toFloat() / options.outWidth else options.outWidth.toFloat() / options.outHeight
        (fitHeight * imageFitWidthZoom(maxSize, fitHeight, aspect)).roundToInt()
    } else fitHeight ?: maxSize
    val sourceFitWidth = if (swapAxes) targetHeight else maxSize
    val sourceFitHeight = if (swapAxes) maxSize else targetHeight
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    if (fitHeight == null && tile == null) {
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > maxSize) options.inSampleSize *= 2
    } else {
        val ratio = if (tile != null) 1.0 / tile.previewScale(options.outWidth, options.outHeight)
        else maxOf(options.outWidth.toDouble() / sourceFitWidth, options.outHeight.toDouble() / sourceFitHeight)
        while (options.inSampleSize * 2L <= ratio) options.inSampleSize *= 2
    }
    return BitmapFactory.decodeStream(input, null, options)?.let { bitmap ->
        val transform = Matrix().apply {
            when (orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(90f); postScale(1f, -1f) }
                ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
            }
            if (tile != null) {
                val scale = tile.previewScale(bitmap.width, bitmap.height)
                if (scale < 1f) postScale(scale, scale)
            } else if (fitHeight != null) {
                val scale = minOf(sourceFitWidth.toFloat() / bitmap.width, sourceFitHeight.toFloat() / bitmap.height)
                if (scale < 1f) {
                    val widthScale = (bitmap.width * scale).roundToInt().coerceAtLeast(1).toFloat() / bitmap.width
                    val heightScale = (bitmap.height * scale).roundToInt().coerceAtLeast(1).toFloat() / bitmap.height
                    if (swapAxes) postScale(heightScale, widthScale) else postScale(widthScale, heightScale)
                }
            }
        }
        if (transform.isIdentity && tile == null) bitmap else {
            val crop = tile?.centerCrop(bitmap.width, bitmap.height) ?: Rect(0, 0, bitmap.width, bitmap.height)
            Bitmap.createBitmap(bitmap, crop.left, crop.top, crop.width(), crop.height(), transform, true).also {
                if (it !== bitmap) bitmap.recycle()
            }
        }
    }
}
