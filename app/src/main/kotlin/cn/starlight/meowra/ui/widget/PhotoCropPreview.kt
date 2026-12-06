package cn.starlight.meowra.ui.widget

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.ui.BackgroundCrop
import cn.starlight.meowra.ui.BackgroundCropRatio
import kotlin.math.abs

@Composable
internal fun PhotoCropPreview(
    image: Bitmap,
    crop: BackgroundCrop,
    frame: Rect,
    saving: Boolean,
    description: String,
    modifier: Modifier,
    onChange: (BackgroundCrop) -> Unit,
) {
    val currentCrop by rememberUpdatedState(crop)
    val currentFrame by rememberUpdatedState(frame)
    val changeCrop by rememberUpdatedState(onChange)
    Box(
        modifier.background(Color.Black).semantics { contentDescription = description }
            .pointerInput(image, crop.turns, crop.ratio, saving) {
                if (saving) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val width = size.width.toFloat()
                    val height = size.height.toFloat()
                    if (width <= 0f || height <= 0f) return@awaitEachGesture
                    val start = currentFrame
                    val corners = listOf(start.topLeft, start.topRight, start.bottomLeft, start.bottomRight)
                    val touched = Offset(down.position.x / width, down.position.y / height)
                    val handle = corners.minBy { point ->
                        Offset((point.x - touched.x) * width, (point.y - touched.y) * height).getDistance()
                    }
                    val fixed = corners[3 - corners.indexOf(handle)]
                    val directionX = if (handle.x < fixed.x) -1f else 1f
                    val directionY = if (handle.y < fixed.y) -1f else 1f
                    val maxWidth = if (directionX < 0) fixed.x else 1f - fixed.x
                    val maxHeight = if (directionY < 0) fixed.y else 1f - fixed.y
                    val minWidth = minOf(start.width, maxWidth, 36.dp.toPx() / width)
                    val minHeight = minOf(start.height, maxHeight, 36.dp.toPx() / height)
                    val ratio = start.width * width / (start.height * height)
                    val resize = abs(handle.x - touched.x) * width <= 24.dp.toPx() &&
                        abs(handle.y - touched.y) * height <= 24.dp.toPx()
                    var multiTouch = false
                    var imagePosition = currentCrop
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.any { it.isConsumed }) break
                        if (event.changes.count { it.pressed } > 1) multiTouch = true
                        val pointer = event.changes.firstOrNull { it.id == down.id && it.pressed }
                        if (resize && !multiTouch && pointer != null) {
                            val dx = start.width + (pointer.position.x - down.position.x) / width * directionX
                            val dy = start.height + (pointer.position.y - down.position.y) / height * directionY
                            val next = if (imagePosition.ratio == BackgroundCropRatio.Free) {
                                Offset(fixed.x + dx.coerceIn(minWidth, maxWidth) * directionX,
                                    fixed.y + dy.coerceIn(minHeight, maxHeight) * directionY)
                            } else {
                                val projectedHeight = (dx * width * ratio + dy * height) / (ratio * ratio + 1f)
                                val maxPixels = minOf(maxHeight * height, maxWidth * width / ratio)
                                val minPixels = maxOf(minHeight * height, minWidth * width / ratio).coerceAtMost(maxPixels)
                                val h = projectedHeight.coerceIn(minPixels, maxPixels)
                                Offset(fixed.x + h * ratio / width * directionX, fixed.y + h / height * directionY)
                            }
                            imagePosition = imagePosition.copy(selection = Rect(
                                minOf(fixed.x, next.x).coerceAtLeast(0f), minOf(fixed.y, next.y).coerceAtLeast(0f),
                                maxOf(fixed.x, next.x).coerceAtMost(1f), maxOf(fixed.y, next.y).coerceAtMost(1f),
                            ))
                            changeCrop(imagePosition)
                        } else if (!resize || multiTouch) {
                            val pan = event.calculatePan()
                            val scale = event.calculateZoom()
                            if (pan != Offset.Zero || scale != 1f) {
                                val center = event.calculateCentroid(useCurrent = false)
                                val zoom = (imagePosition.zoom * scale).coerceIn(1f, 6f)
                                val oldSpan = 1f / imagePosition.zoom
                                val span = 1f / zoom
                                imagePosition = imagePosition.copy(
                                    x = (imagePosition.x + (center.x / width - 0.5f) * (oldSpan - span) - pan.x / width * span)
                                        .coerceIn(span / 2f, 1f - span / 2f),
                                    y = (imagePosition.y + (center.y / height - 0.5f) * (oldSpan - span) - pan.y / height * span)
                                        .coerceIn(span / 2f, 1f - span / 2f),
                                    zoom = zoom,
                                )
                                changeCrop(imagePosition)
                            }
                        }
                        event.changes.forEach { if (it.position != it.previousPosition) it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
            .drawWithCache {
                val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                onDrawBehind {
                    if (size.width <= 0f || size.height <= 0f) return@onDrawBehind
                    val shownCrop = currentCrop
                    val shownFrame = currentFrame
                    val bounds = shownCrop.area(image, shownCrop.imageAspect(image))
                    drawIntoCanvas { shownCrop.drawArea(it.nativeCanvas, image, size.width, size.height, bounds, paint) }
                    val left = shownFrame.left * size.width
                    val top = shownFrame.top * size.height
                    val right = shownFrame.right * size.width
                    val bottom = shownFrame.bottom * size.height
                    val width = right - left
                    val height = bottom - top
                    val dim = Color.Black.copy(alpha = 0.55f)
                    drawRect(dim, size = Size(size.width, top))
                    drawRect(dim, Offset(0f, bottom), Size(size.width, size.height - bottom))
                    drawRect(dim, Offset(0f, top), Size(left, height))
                    drawRect(dim, Offset(right, top), Size(size.width - right, height))
                    drawRect(Color.White.copy(alpha = 0.7f), Offset(left, top), Size(width, height), style = Stroke(1.dp.toPx()))
                    val grid = Color.White.copy(alpha = 0.35f)
                    for (step in 1..2) {
                        val x = left + width * step / 3
                        val y = top + height * step / 3
                        drawLine(grid, Offset(x, top), Offset(x, bottom), 1.dp.toPx())
                        drawLine(grid, Offset(left, y), Offset(right, y), 1.dp.toPx())
                    }
                    val length = minOf(18.dp.toPx(), width / 3, height / 3)
                    for (x in listOf(left, right)) for (y in listOf(top, bottom)) {
                        val corner = Offset(x, y)
                        drawLine(Color.White, corner, Offset(x + if (x == left) length else -length, y), 3.dp.toPx())
                        drawLine(Color.White, corner, Offset(x, y + if (y == top) length else -length), 3.dp.toPx())
                    }
                }
            },
    )
}
