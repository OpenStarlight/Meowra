package cn.starlight.meowra.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.BackgroundCrop
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

internal fun Context.backgroundFile(name: String): File = File(File(filesDir, "backgrounds"), name)

internal suspend fun importBackground(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    var target: File? = null
    try {
        val directory = File(context.filesDir, "backgrounds").apply { mkdirs() }
        val file = File.createTempFile("image_", ".img", directory).also { target = it }
        checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        checkNotNull(decodeImageBitmap(file, 256)).recycle()
        ensureActive()
        file.name
    } catch (error: Exception) {
        target?.delete()
        if (error is CancellationException) throw error
        null
    }
}

internal data class BackgroundImage(val bitmap: Bitmap? = null, val failed: Boolean = false)

@Composable
internal fun rememberBackgroundBitmap(name: String?): BackgroundImage {
    val context = LocalContext.current.applicationContext
    return key(name) {
        val result by produceState(BackgroundImage()) {
            if (name != null) value = withContext(Dispatchers.IO) {
                val bitmap = runCatching { decodeImageBitmap(context.backgroundFile(name)) }.getOrNull()
                BackgroundImage(bitmap, failed = bitmap == null)
            }
        }
        result
    }
}

internal fun backgroundColor(image: Bitmap, crop: BackgroundCrop, viewport: IntSize): Int? {
    if (viewport.width <= 0 || viewport.height <= 0) return null
    val scale = 112f / maxOf(viewport.width, viewport.height)
    val width = (viewport.width * scale).roundToInt().coerceAtLeast(1)
    val height = (viewport.height * scale).roundToInt().coerceAtLeast(1)
    val sample = createBitmap(width, height)
    val pixels = IntArray(width * height)
    try {
        crop.draw(Canvas(sample), image, width.toFloat(), height.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
        sample.getPixels(pixels, 0, width, 0, 0, width, height)
    } finally {
        sample.recycle()
    }
    val opaque = pixels.filter { (it ushr 24) >= 128 }.map { it or 0xFF000000.toInt() }.toIntArray()
    return if (opaque.isEmpty()) null else Score.score(QuantizerCelebi.quantize(opaque, 32), desired = 1, filter = false).firstOrNull()
}

internal fun Modifier.backgroundPicture(image: Bitmap, crop: () -> BackgroundCrop): Modifier = drawWithCache {
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val transform = crop()
    onDrawBehind {
        if (size.width > 0f && size.height > 0f) {
            drawIntoCanvas { transform.draw(it.nativeCanvas, image, size.width, size.height, paint) }
        }
    }
}

