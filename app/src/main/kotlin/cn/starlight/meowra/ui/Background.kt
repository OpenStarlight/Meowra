package cn.starlight.meowra.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.core.graphics.withTranslation

internal enum class BackgroundSource { None, Custom, Wallpaper }

internal data class BackgroundSettings(
    val source: BackgroundSource = BackgroundSource.None,
    val image: String? = null,
    val wallpaperImage: String? = null,
    val crop: BackgroundCrop = BackgroundCrop(),
    val cardOpacity: Int = 50,
    val blur: Int = 15,
    val scrim: Int = 0,
    val showOnContentPages: Boolean = false,
)

internal enum class BackgroundCropRatio(val label: String, val aspect: Float) {
    Screen("", 0f), Square("1:1", 1f), Portrait("3:4", 3f / 4), Landscape("4:3", 4f / 3),
    Tall("9:16", 9f / 16), Wide("16:9", 16f / 9), Free("", 0f),
}

internal data class BackgroundCrop(
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val zoom: Float = 1f,
    val turns: Int = 0,
    val ratio: BackgroundCropRatio = BackgroundCropRatio.Screen,
    val selection: Rect? = null,
) {
    fun imageAspect(image: Bitmap): Float =
        if (turns % 2 == 0) image.width.toFloat() / image.height else image.height.toFloat() / image.width

    fun area(image: Bitmap, aspect: Float): Rect {
        val imageAspect = imageAspect(image)
        val halfWidth = minOf(1f, aspect / imageAspect) / (2f * zoom)
        val halfHeight = minOf(1f, imageAspect / aspect) / (2f * zoom)
        val centerX = x.coerceIn(halfWidth, 1f - halfWidth)
        val centerY = y.coerceIn(halfHeight, 1f - halfHeight)
        return Rect(centerX - halfWidth, centerY - halfHeight, centerX + halfWidth, centerY + halfHeight)
    }

    fun draw(canvas: Canvas, image: Bitmap, width: Float, height: Float, paint: Paint) {
        val aspect = width / height
        val cropAspect = ratio.aspect.takeIf { it > 0f } ?: aspect
        val area = area(image, cropAspect)
        val visibleWidth = area.width * minOf(1f, aspect / cropAspect)
        val visibleHeight = area.height * minOf(1f, cropAspect / aspect)
        drawArea(canvas, image, width, height, Rect(
            area.center.x - visibleWidth / 2, area.center.y - visibleHeight / 2,
            area.center.x + visibleWidth / 2, area.center.y + visibleHeight / 2,
        ), paint)
    }

    fun photoSelection(image: Bitmap, frame: Rect): Rect {
        val preview = area(image, imageAspect(image))
        return Rect(
            preview.left + frame.left * preview.width, preview.top + frame.top * preview.height,
            preview.left + frame.right * preview.width, preview.top + frame.bottom * preview.height,
        )
    }

    fun drawArea(canvas: Canvas, image: Bitmap, width: Float, height: Float, area: Rect, paint: Paint) {
        val scaleX = width / area.width
        val scaleY = height / area.height
        val imageCenterX = width / 2 + (0.5f - area.center.x) * scaleX
        val imageCenterY = height / 2 + (0.5f - area.center.y) * scaleY
        val halfWidth = (if (turns % 2 == 0) scaleX else scaleY) / 2
        val halfHeight = (if (turns % 2 == 0) scaleY else scaleX) / 2
        canvas.withTranslation(imageCenterX, imageCenterY) {
            rotate(turns * -90f)
            drawBitmap(image, null, RectF(-halfWidth, -halfHeight, halfWidth, halfHeight), paint)
        }
    }
}

internal val LocalBackgroundCardAlpha = compositionLocalOf { 1f }
