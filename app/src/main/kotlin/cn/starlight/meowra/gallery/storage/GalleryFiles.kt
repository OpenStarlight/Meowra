package cn.starlight.meowra.gallery.storage

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import cn.starlight.meowra.gallery.GalleryImage
import cn.starlight.meowra.gallery.privacy.GalleryEncryption
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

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

internal suspend fun copyImageToDocument(context: Context, source: GalleryImage?, destination: Uri): Boolean =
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
