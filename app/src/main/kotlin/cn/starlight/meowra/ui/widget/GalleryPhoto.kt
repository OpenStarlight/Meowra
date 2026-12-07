package cn.starlight.meowra.ui.widget

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.GalleryImage
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.util.RootGalleryFiles
import cn.starlight.meowra.util.decodeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Pin
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.symbol.Symbol
import java.io.File

private val galleryDecodeDispatcher = Dispatchers.IO.limitedParallelism(2)

private data class GalleryBitmapKey(val file: File, val width: Int, val height: Int? = null, val fitWidth: Boolean = false)

private class GalleryBitmapCache(capacity: Int) : LruCache<GalleryBitmapKey, Bitmap>(capacity) {
    override fun sizeOf(key: GalleryBitmapKey, value: Bitmap) = value.allocationByteCount

    suspend fun load(key: GalleryBitmapKey, thumbnail: Boolean): Bitmap? =
        get(key) ?: withContext(if (thumbnail && !RootGalleryFiles.contains(key.file)) Dispatchers.IO else galleryDecodeDispatcher) {
            val (file, width, height, fitWidth) = key
            get(key) ?: runCatching {
                decodeImageBitmap(file, width, fitHeight = height, fitWidth = fitWidth)
            }.getOrNull()?.also {
                if (!thumbnail) it.prepareToDraw()
                if (it.allocationByteCount <= maxSize()) put(key, it)
            }
        }
}

private val galleryCacheBytes = (Runtime.getRuntime().maxMemory() / 8).coerceIn(8L * 1024 * 1024, 48L * 1024 * 1024).toInt()
private val galleryPreviewCache = GalleryBitmapCache((galleryCacheBytes / 4).coerceIn(4 * 1024 * 1024, 8 * 1024 * 1024))
private val galleryViewerCache = GalleryBitmapCache(galleryCacheBytes - galleryPreviewCache.maxSize())

@Composable
internal fun GalleryPhoto(
    image: GalleryImage,
    modifier: Modifier = Modifier,
    masked: Boolean = false,
) {
    val photo = rememberGalleryBitmap(image, thumbnail = true, masked = masked)
    if (photo != null) {
        Image(
            remember(photo) { photo.asImageBitmap() }, image.name,
            if (masked) modifier.blur(14.dp) else modifier, contentScale = ContentScale.Crop,
        )
    } else {
        val style = LocalMeowraStyle.current
        Box(modifier.background(style.surface), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_background_image), image.name, Modifier.size(24.dp), tint = style.secondaryText)
        }
    }
}

@Composable
internal fun rememberGalleryBitmap(
    image: GalleryImage,
    thumbnail: Boolean,
    viewport: IntSize = IntSize.Zero,
    zoomed: Boolean = false,
    masked: Boolean = false,
): Bitmap? {
    val file = image.file.absoluteFile
    val cache = if (thumbnail) galleryPreviewCache else galleryViewerCache
    val key = if (thumbnail) GalleryBitmapKey(file, if (masked) 12 else 384)
        else GalleryBitmapKey(file, viewport.width, viewport.height, fitWidth = true)
    var bitmap by remember(file, thumbnail, masked) { mutableStateOf(cache.get(key)) }
    if (thumbnail || (viewport.width > 0 && viewport.height > 0)) {
        LaunchedEffect(key, thumbnail) {
            cache.load(key, thumbnail)?.let { bitmap = it }
        }
    }
    return if (!thumbnail && zoomed && viewport.width > 0 && viewport.height > 0) {
        val longest = maxOf(3072, viewport.width, viewport.height)
        val zoomKey = GalleryBitmapKey(file, longest, longest)
        var zoomBitmap by remember(zoomKey) { mutableStateOf(cache.get(zoomKey)) }
        LaunchedEffect(zoomKey) {
            zoomBitmap = cache.load(zoomKey, thumbnail = false)
        }
        zoomBitmap ?: bitmap
    } else bitmap
}

@Composable
internal fun GalleryPhotoBadge(image: GalleryImage, modifier: Modifier = Modifier) {
    if (!image.sensitive && !image.pinned) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        if (image.sensitive) {
            Box(Modifier.size(19.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
                Symbol(MiuixIcons.Symbol.Prohibit, stringResource(R.string.gallery_image_sensitive), Modifier.size(12.dp), tint = Color.White)
            }
        }
        if (image.pinned) {
            Box(Modifier.size(19.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
                Symbol(MiuixIcons.Symbol.Pin, stringResource(R.string.gallery_image_pinned), Modifier.size(12.dp), tint = Color.White)
            }
        }
    }
}
