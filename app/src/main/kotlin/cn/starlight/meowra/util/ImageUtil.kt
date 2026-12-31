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
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import kotlin.math.roundToInt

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

@androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
private fun decodeImageSource(
    source: ImageDecoder.Source, maxWidth: Int, maxHeight: Int, fitWidth: Boolean = false, tileSize: IntSize? = null,
): Bitmap =
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val size = info.size
        val zoom = if (fitWidth) imageFitWidthZoom(maxWidth, maxHeight, size.width.toFloat() / size.height) else 1f
        val scale = tileSize?.previewScale(size.width, size.height)
            ?: minOf(1f, maxWidth.toFloat() / size.width, maxHeight * zoom / size.height)
        val width = (size.width * scale).roundToInt().coerceAtLeast(1)
        val height = (size.height * scale).roundToInt().coerceAtLeast(1)
        if (scale < 1f) decoder.setTargetSize(width, height)
        if (tileSize != null) decoder.setCrop(tileSize.centerCrop(width, height))
    }

internal fun decodeImageBitmap(
    file: File,
    maxSize: Int = 2560,
    fitHeight: Int? = null,
    fitWidth: Boolean = false,
    tileSize: IntSize? = null,
    openStream: (() -> InputStream)? = null,
): Bitmap? {
    if (openStream == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return decodeImageSource(ImageDecoder.createSource(file), maxSize, fitHeight ?: maxSize, fitWidth && fitHeight != null, tileSize)
    }
    fun open() = openStream?.invoke() ?: file.inputStream()
    return open().buffered().use { input ->
        // 尺寸、方向和像素解码共用一次文件读取，文件头过大时再重新打开
        input.mark(256 * 1024)
        val shared = object : FilterInputStream(input) {
            override fun close() = Unit
        }
        decodeImageStream(maxSize, fitHeight, fitWidth, tileSize) { headerOnly ->
            try {
                input.reset()
                if (!headerOnly) input.mark(0)
                shared
            } catch (_: IOException) {
                input.close()
                open()
            }
        }
    }
}

internal fun decodeImageStream(
    maxSize: Int, fitHeight: Int?, fitWidth: Boolean, tileSize: IntSize? = null, open: (headerOnly: Boolean) -> InputStream?,
): Bitmap? {
    fun decode(options: BitmapFactory.Options) = open(options.inJustDecodeBounds)?.use { BitmapFactory.decodeStream(it, null, options) }

    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    decode(options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    val orientation = runCatching {
        open(true)?.buffered()?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
    }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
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
    return decode(options)?.let { bitmap ->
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
