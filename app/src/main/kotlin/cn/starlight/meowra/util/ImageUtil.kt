package cn.starlight.meowra.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.compose.ui.unit.IntSize
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import cn.starlight.meowra.ui.GalleryImage
import cn.starlight.meowra.util.gallery.GalleryEncryption
import cn.starlight.meowra.util.gallery.GalleryPrivateShareProvider
import cn.starlight.meowra.util.gallery.RootGalleryFiles
import cn.starlight.meowra.util.gallery.videoMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import kotlin.math.ceil
import kotlin.math.roundToInt

class GalleryFileProvider : FileProvider()

internal fun openGalleryFile(file: File): InputStream =
    if (RootGalleryFiles.contains(file)) RootGalleryFiles.inputStream(file) else file.inputStream()

internal fun openGalleryImage(image: GalleryImage): InputStream =
    if (image.encrypted) GalleryEncryption.open(openGalleryFile(image.file)) else openGalleryFile(image.file)

internal fun pruneGalleryShares(context: Context) {
    val cutoff = System.currentTimeMillis() - 60 * 60 * 1000L
    File(context.cacheDir, "gallery-share").listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
}

internal suspend fun galleryShareIntent(context: Context, images: List<GalleryImage>): Intent = withContext(Dispatchers.IO) {
    val first = images.first()
    val multiple = images.size > 1
    val authority = "${context.packageName}.gallery"
    GalleryPrivateShareProvider.pruneExpired()
    val uris = images.mapTo(ArrayList<Uri>(images.size)) { image ->
        ensureActive()
        when {
            image.encrypted -> GalleryPrivateShareProvider.createUri(context, image)
            !RootGalleryFiles.contains(image.file) -> FileProvider.getUriForFile(context, authority, image.file, image.name)
            multiple || image.isVideo -> GalleryPrivateShareProvider.createUri(context, image)
            else -> shareHiddenImage(context, authority, image)
        }
    }
    Intent(if (multiple) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).apply {
        type = when {
            images.all { it.mime == first.mime } -> first.mime
            images.all { it.isVideo } -> "video/*"
            images.none { it.isVideo } -> "image/*"
            else -> "*/*"
        }
        if (multiple) putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) else putExtra(Intent.EXTRA_STREAM, uris.first())
        clipData = ClipData.newRawUri(first.name, uris.first()).apply {
            for (i in 1 until uris.size) addItem(ClipData.Item(uris[i]))
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

private suspend fun shareHiddenImage(context: Context, authority: String, image: GalleryImage): Uri {
    val file = image.file
    val directory = File(context.cacheDir, "gallery-share")
    if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) throw IOException()
    pruneGalleryShares(context)
    val copy = File.createTempFile("image-", ".${file.extension}", directory)
    try {
        openGalleryFile(file).use { input ->
            copy.outputStream().use { if (input.copyTo(it) == 0L) throw IOException() }
        }
        currentCoroutineContext().ensureActive()
        return FileProvider.getUriForFile(context, authority, copy, image.name)
    } catch (error: Exception) {
        copy.delete()
        throw error
    }
}

internal suspend fun saveImageToDocument(context: Context, source: GalleryImage?, destination: Uri): Boolean =
    withContext(Dispatchers.IO) {
        if (source == null) return@withContext false
        try {
            openGalleryImage(source).use { input ->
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
    return decodeImageStream(maxSize, null, false) { context.contentResolver.openInputStream(uri) }
}

internal fun galleryFitWidthZoom(width: Int, height: Int, aspect: Float): Float {
    if (width <= 0 || height <= 0 || aspect <= 0f) return 1f
    val landscape = width > height
    if (if (landscape) aspect <= 1f else aspect >= 1f) return 1f
    val zoom = width / (height * aspect)
    return zoom.takeIf { it in 1f..(if (landscape) 2f else 1.5f) } ?: 1f
}

// 按填满预览框需要的比例解码，超长图限制在目标长边的两倍以内
private fun IntSize.previewScale(sourceWidth: Int, sourceHeight: Int) = minOf(
    1f, maxOf(width.toFloat() / sourceWidth, height.toFloat() / sourceHeight),
    2f * maxOf(width, height) / maxOf(sourceWidth, sourceHeight),
)

private fun IntSize.centerCrop(sourceWidth: Int, sourceHeight: Int): Rect {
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
        val zoom = if (fitWidth) galleryFitWidthZoom(maxWidth, maxHeight, size.width.toFloat() / size.height) else 1f
        val scale = tileSize?.previewScale(size.width, size.height)
            ?: minOf(1f, maxWidth.toFloat() / size.width, maxHeight * zoom / size.height)
        val width = (size.width * scale).roundToInt().coerceAtLeast(1)
        val height = (size.height * scale).roundToInt().coerceAtLeast(1)
        if (scale < 1f) decoder.setTargetSize(width, height)
        if (tileSize != null) decoder.setCrop(tileSize.centerCrop(width, height))
    }

internal fun decodeImageBitmap(
    image: GalleryImage, maxSize: Int = 2560, fitHeight: Int? = null, fitWidth: Boolean = false, tileSize: IntSize? = null,
): Bitmap? {
    if (!image.isVideo) return decodeImageBitmap(image.file, maxSize, fitHeight, fitWidth, image.takeIf { it.encrypted }, tileSize)
    return image.videoMetadata {
        val edge = if (tileSize == null) maxOf(maxSize, fitHeight ?: 0) else 2 * maxOf(tileSize.width, tileSize.height)
        val time = if (fitWidth && tileSize == null) 0L else -1L
        val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            // 按填满卡片需要的长边抽帧，缺少尺寸信息时沿用原上限
            val target = if (tileSize == null) edge else runCatching {
                val width = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return@runCatching edge
                val height = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return@runCatching edge
                if (width <= 0 || height <= 0) return@runCatching edge
                val rotated = tileSize.width != tileSize.height && when (extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)) {
                    "90", "270" -> true
                    else -> false
                }
                val scale = if (rotated) tileSize.previewScale(height, width) else tileSize.previewScale(width, height)
                ceil(maxOf(width, height) * scale).toInt().coerceIn(1, edge)
            }.getOrDefault(edge)
            getScaledFrameAtTime(time, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, target, target)
        } else getFrameAtTime(time, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        if (frame == null) return@videoMetadata null
        val scale = tileSize?.previewScale(frame.width, frame.height)
            ?: minOf(1f, edge.toFloat() / maxOf(frame.width, frame.height))
        val area = tileSize?.centerCrop(frame.width, frame.height)
        if (scale == 1f && (area == null || area.width() == frame.width && area.height() == frame.height)) return@videoMetadata frame
        val bitmap = Bitmap.createBitmap(
            frame, area?.left ?: 0, area?.top ?: 0, area?.width() ?: frame.width, area?.height() ?: frame.height,
            Matrix().apply { setScale(scale, scale) }, true,
        )
        if (bitmap !== frame) frame.recycle()
        bitmap
    }
}

internal fun decodeImageBitmap(
    file: File,
    maxSize: Int = 2560,
    fitHeight: Int? = null,
    fitWidth: Boolean = false,
): Bitmap? = decodeImageBitmap(file, maxSize, fitHeight, fitWidth, null)

private fun decodeImageBitmap(
    file: File, maxSize: Int, fitHeight: Int?, fitWidth: Boolean, encryptedImage: GalleryImage?, tileSize: IntSize? = null,
): Bitmap? {
    if (encryptedImage == null && !RootGalleryFiles.contains(file) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return decodeImageSource(ImageDecoder.createSource(file), maxSize, fitHeight ?: maxSize, fitWidth && fitHeight != null, tileSize)
    }
    fun open() = if (encryptedImage != null) openGalleryImage(encryptedImage) else openGalleryFile(file)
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
        (fitHeight * galleryFitWidthZoom(maxSize, fitHeight, aspect)).roundToInt()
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
