package cn.starlight.meowra.util

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.storage.StorageManager
import android.webkit.WebView
import cn.starlight.meowra.browser.network.browserPageCache
import cn.starlight.meowra.gallery.GalleryStorageLocation
import cn.starlight.meowra.gallery.GalleryStore
import cn.starlight.meowra.gallery.media.GalleryThumbnailCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

internal class StorageUsage(
    val device: Long, val app: Long, data: Long, internalAlbums: Long, additionalAlbums: Long,
    val cache: Long, val incomplete: Boolean,
) {
    val albums = internalAlbums + additionalAlbums
    // 系统数据量已经包含内部相册和缓存，共享与隐蔽图库单独计入
    val other = (data - internalAlbums - cache).coerceAtLeast(0L)
    val total = app + albums + cache + other
}

internal fun File.storageBytes(): Long {
    var bytes = 0L
    Files.walkFileTree(toPath(), object : SimpleFileVisitor<Path>() {
        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            if (attrs.isRegularFile) bytes += attrs.size()
            return FileVisitResult.CONTINUE
        }

        override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
            if (exc !is NoSuchFileException) throw exc
            return FileVisitResult.CONTINUE
        }
    })
    return bytes
}

// 保留正在下载、编辑和分享的文件，沿用图库分享的一小时有效期
internal fun File.expiredCacheFiles(): List<File> {
    val cutoff = System.currentTimeMillis() - 60 * 60 * 1000L
    return buildList {
        for (folder in listOf(this@expiredCacheFiles, File(this@expiredCacheFiles, "gallery-share"))) {
            if (Files.isSymbolicLink(folder.toPath())) break
            for (file in folder.listFiles().orEmpty()) {
                if (!Files.isSymbolicLink(file.toPath()) && file.isFile && file.lastModified() < cutoff) add(file)
            }
        }
    }
}

internal suspend fun readStorageUsage(context: Context, gallery: GalleryStore): StorageUsage = withContext(Dispatchers.IO) {
    val info = context.applicationInfo
    val manager = context.getSystemService(StorageStatsManager::class.java)
    val capacity = runCatching { manager?.getTotalBytes(StorageManager.UUID_DEFAULT) }.getOrNull()
        ?.takeIf { it > 0 } ?: context.dataDir.totalSpace
    val stats = runCatching { manager?.queryStatsForUid(info.storageUuid, info.uid) }.getOrNull()
    val app = stats?.appBytes?.takeIf { it > 0 } ?: (File(info.sourceDir).length() +
        info.splitSourceDirs.orEmpty().sumOf { File(it).length() } + (info.nativeLibraryDir?.let { File(it).storageBytes() } ?: 0L))
    val data = stats?.dataBytes?.takeIf { it > 0 } ?: context.dataDir.storageBytes()
    val internal = gallery.albumBytes(GalleryStorageLocation.App)
    val shared = runCatching { gallery.albumBytes(GalleryStorageLocation.Storage) }.getOrNull()
    val hidden = if (gallery.storageLocation == GalleryStorageLocation.Hidden) {
        runCatching { gallery.albumBytes(GalleryStorageLocation.Hidden) }.getOrNull()
    } else 0L
    val cache = context.cacheDir
    val cacheBytes = GalleryThumbnailCache.directory(context).storageBytes() +
        (browserPageCache(cache)?.size() ?: 0L) + File(cache, "WebView").storageBytes() +
        cache.expiredCacheFiles().sumOf { it.length() }
    StorageUsage(capacity, app, data, internal, (shared ?: 0L) + (hidden ?: 0L), cacheBytes,
        incomplete = hidden == null || shared == null && gallery.storageLocation == GalleryStorageLocation.Storage)
}

internal suspend fun clearStorageCache(context: Context) = withContext(Dispatchers.IO) {
    val cache = context.cacheDir
    GalleryThumbnailCache.clear(context)
    browserPageCache(cache)?.evictAll()
    for (file in cache.expiredCacheFiles()) Files.deleteIfExists(file.toPath())
    if (File(cache, "WebView").isDirectory) {
        withContext(Dispatchers.Main.immediate) {
            val view = WebView(context)
            try {
                view.clearCache(true)
            } finally {
                view.destroy()
            }
        }
        // WebView 的磁盘清理是异步的
        delay(300)
    }
}
