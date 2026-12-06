package cn.starlight.meowra.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

class GalleryFileProvider : FileProvider()

internal suspend fun saveImageToDocument(context: Context, source: File?, destination: Uri): Boolean =
    withContext(Dispatchers.IO) {
        if (source == null) return@withContext false
        try {
            source.inputStream().use { input ->
                val output = context.contentResolver.openOutputStream(destination, "wt") ?: return@withContext false
                output.use { input.copyTo(it) > 0L }
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            false
        }
    }

internal fun decodeImageBitmap(context: Context, uri: Uri, maxSize: Int = 2560): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return decodeImageSource(ImageDecoder.createSource(context.contentResolver, uri), maxSize, maxSize)
    }
    val file = File.createTempFile("gallery-cover-", ".img", context.cacheDir)
    return try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { input.copyTo(it) }
            decodeImageBitmap(file, maxSize)
        }
    } finally {
        file.delete()
    }
}

internal fun galleryFitWidthZoom(width: Int, height: Int, aspect: Float): Float {
    if (width <= 0 || height <= 0 || aspect <= 0f) return 1f
    val landscape = width > height
    if (if (landscape) aspect <= 1f else aspect >= 1f) return 1f
    val zoom = width / (height * aspect)
    return zoom.takeIf { it in 1f..(if (landscape) 2f else 1.5f) } ?: 1f
}

@androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
private fun decodeImageSource(source: ImageDecoder.Source, maxWidth: Int, maxHeight: Int, fitWidth: Boolean = false): Bitmap =
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val size = info.size
        val zoom = if (fitWidth) galleryFitWidthZoom(maxWidth, maxHeight, size.width.toFloat() / size.height) else 1f
        val scale = minOf(maxWidth.toFloat() / size.width, maxHeight * zoom / size.height)
        if (scale < 1f) {
            decoder.setTargetSize((size.width * scale).roundToInt().coerceAtLeast(1), (size.height * scale).roundToInt().coerceAtLeast(1))
        }
    }

internal fun decodeImageBitmap(file: File, maxSize: Int = 2560, fitHeight: Int? = null, fitWidth: Boolean = false): Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
    decodeImageSource(ImageDecoder.createSource(file), maxSize, fitHeight ?: maxSize, fitWidth && fitHeight != null)
} else {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, options)
    val orientation = runCatching {
        ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val swapAxes = orientation in ExifInterface.ORIENTATION_TRANSPOSE..ExifInterface.ORIENTATION_ROTATE_270
    val targetHeight = if (fitHeight != null && fitWidth) {
        val aspect = if (swapAxes) options.outHeight.toFloat() / options.outWidth else options.outWidth.toFloat() / options.outHeight
        (fitHeight * galleryFitWidthZoom(maxSize, fitHeight, aspect)).roundToInt()
    } else fitHeight ?: maxSize
    val sourceFitWidth = if (swapAxes) targetHeight else maxSize
    val sourceFitHeight = if (swapAxes) maxSize else targetHeight
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    if (fitHeight == null) {
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > maxSize) options.inSampleSize *= 2
    } else {
        val ratio = maxOf(options.outWidth.toDouble() / sourceFitWidth, options.outHeight.toDouble() / sourceFitHeight)
        while (options.inSampleSize * 2L <= ratio) options.inSampleSize *= 2
    }
    BitmapFactory.decodeFile(file.path, options)?.let { bitmap ->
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
            if (fitHeight != null) {
                val scale = minOf(sourceFitWidth.toFloat() / bitmap.width, sourceFitHeight.toFloat() / bitmap.height)
                if (scale < 1f) {
                    val widthScale = (bitmap.width * scale).roundToInt().coerceAtLeast(1).toFloat() / bitmap.width
                    val heightScale = (bitmap.height * scale).roundToInt().coerceAtLeast(1).toFloat() / bitmap.height
                    if (swapAxes) postScale(heightScale, widthScale) else postScale(widthScale, heightScale)
                }
            }
        }
        if (transform.isIdentity) bitmap else {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, transform, true).also {
                if (it !== bitmap) bitmap.recycle()
            }
        }
    }
}

@Suppress("DEPRECATION")
internal suspend fun saveImageToAlbum(context: Context, source: File, name: String, mime: String): Boolean =
    withContext(Dispatchers.IO) {
        val filename = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim()
        if (filename.isBlank() || filename == "." || filename == ".." || !mime.startsWith("image/")) return@withContext false
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Meowra")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }) ?: return@withContext false
                var saved = false
                try {
                    val output = resolver.openOutputStream(uri) ?: return@withContext false
                    output.use { source.inputStream().use { input -> input.copyTo(it) } }
                    saved = resolver.update(uri, ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }, null, null) > 0
                    saved
                } finally {
                    if (!saved) resolver.delete(uri, null, null)
                }
            } else {
                val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Meowra")
                if (!folder.isDirectory && !folder.mkdirs() && !folder.isDirectory) return@withContext false
                var destination = File(folder, filename)
                val base = filename.substringBeforeLast('.')
                val extension = filename.substringAfterLast('.', "").let { if (it.isNotEmpty()) ".$it" else "" }
                var copy = 1
                while (!destination.createNewFile()) destination = File(folder, "$base (${copy++})$extension")
                try {
                    destination.outputStream().use { source.inputStream().use { input -> input.copyTo(it) } }
                    MediaScannerConnection.scanFile(context, arrayOf(destination.path), arrayOf(mime), null)
                    true
                } catch (error: Exception) {
                    destination.delete()
                    throw error
                }
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            false
        }
    }
