package cn.starlight.meowra.gallery.storage

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import cn.starlight.meowra.gallery.GalleryImage
import cn.starlight.meowra.gallery.media.videoSource
import kotlinx.coroutines.Dispatchers
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.EmptyCoroutineContext

class GalleryPrivateShareProvider : ContentProvider() {
    override fun onCreate() = true

    override fun getType(uri: Uri): String? = shares[uri]?.takeIf { it.isActive }?.image?.mime

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns).apply {
            shares[uri]?.takeIf { it.isActive }?.let { share ->
                addRow(columns.map { if (it == OpenableColumns.DISPLAY_NAME) share.image.name else null })
            }
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val share = shares[uri]?.takeIf { it.isActive && mode == "r" } ?: throw FileNotFoundException()
        if (share.image.isVideo) {
            val storage = context?.getSystemService(StorageManager::class.java) ?: throw FileNotFoundException()
            val input = try {
                share.image.videoSource() ?: throw FileNotFoundException()
            } catch (error: Exception) {
                throw FileNotFoundException().apply { initCause(error) }
            }
            val thread = HandlerThread("GalleryVideoShare").apply { start() }
            val callback = object : ProxyFileDescriptorCallback() {
                override fun onGetSize() = input.size

                override fun onRead(offset: Long, size: Int, data: ByteArray): Int = try {
                    input.readAt(offset, data, 0, size).coerceAtLeast(0)
                } catch (error: Exception) {
                    throw ErrnoException("read", OsConstants.EIO, error)
                }

                override fun onRelease() {
                    runCatching { input.close() }
                    thread.quitSafely()
                }
            }
            try {
                return storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, callback, Handler(thread.looper))
            } catch (error: Exception) {
                callback.onRelease()
                throw FileNotFoundException().apply { initCause(error) }
            }
        }
        val [reader, writer] = try {
            ParcelFileDescriptor.createReliablePipe()
        } catch (error: IOException) {
            throw FileNotFoundException().apply { initCause(error) }
        }
        Dispatchers.IO.dispatch(EmptyCoroutineContext, Runnable {
            val output = ParcelFileDescriptor.AutoCloseOutputStream(writer)
            try {
                openGalleryImage(share.image).use { input -> input.copyTo(output) }
            } catch (_: Exception) {
                runCatching { writer.closeWithError("Unable to read image") }
            } finally {
                runCatching { output.close() }
            }
        })
        return reader
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    private data class Share(val image: GalleryImage, val expiresAt: Long) {
        val isActive get() = SystemClock.elapsedRealtime() < expiresAt
    }

    companion object {
        private val shares = ConcurrentHashMap<Uri, Share>()

        internal fun pruneExpired() {
            shares.entries.removeIf { !it.value.isActive }
        }

        internal fun createUri(context: Context, image: GalleryImage): Uri {
            return Uri.Builder().scheme("content").authority("${context.packageName}.gallery-private")
                .appendPath(UUID.randomUUID().toString()).build().also {
                    shares[it] = Share(image, SystemClock.elapsedRealtime() + 5 * 60 * 1000L)
                }
        }
    }
}
