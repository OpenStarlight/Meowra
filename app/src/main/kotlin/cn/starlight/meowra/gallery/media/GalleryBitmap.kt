package cn.starlight.meowra.gallery.media

import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.compose.ui.unit.IntSize
import cn.starlight.meowra.gallery.GalleryImage
import cn.starlight.meowra.gallery.storage.RootGalleryFiles
import cn.starlight.meowra.gallery.storage.openGalleryImage
import cn.starlight.meowra.util.centerCrop
import cn.starlight.meowra.util.decodeImageBitmap
import cn.starlight.meowra.util.previewScale
import kotlin.math.ceil

internal fun decodeGalleryBitmap(
    image: GalleryImage, maxSize: Int = 2560, fitHeight: Int? = null, fitWidth: Boolean = false, tileSize: IntSize? = null,
    editPixels: Long? = null,
): Bitmap? {
    if (!image.isVideo) {
        return if (image.encrypted || RootGalleryFiles.contains(image.file)) {
            decodeImageBitmap(image.file, maxSize, fitHeight, fitWidth, tileSize, editPixels) { openGalleryImage(image) }
        } else decodeImageBitmap(image.file, maxSize, fitHeight, fitWidth, tileSize, editPixels)
    }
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
