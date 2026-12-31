package cn.starlight.meowra.util

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class StorageUsageTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun onlyAlbumsOutsideAppDataIncreaseTotal() {
        val gib = 1L shl 30
        val storage = StorageUsage(
            device = 256 * gib, app = gib, data = 12 * gib,
            internalAlbums = 8 * gib, additionalAlbums = 24 * gib, cache = gib, incomplete = false,
        )
        assertEquals(32 * gib, storage.albums)
        assertEquals(3 * gib, storage.other)
        assertEquals(37 * gib, storage.total)
    }

    @Test
    fun anOutdatedSystemSizeCannotMakeOtherNegative() {
        val storage = StorageUsage(1024, 10, 4, 6, 0, 2, true)
        assertEquals(0L, storage.other)
        assertEquals(18L, storage.total)
    }

    @Test
    fun diskUsageCountsNestedFilesAndHandlesMissingDirectories() {
        val root = temporary.newFolder("gallery")
        assertEquals(0L, File(root, "images").storageBytes())
        File(root, "albums.json").writeBytes(ByteArray(23))
        File(temporary.newFolder("gallery", "images"), "photo.jpg").writeBytes(ByteArray(120))
        assertEquals(143L, root.storageBytes())
    }

    @Test
    fun cleanupLeavesFreshTransfersAndManagedDirectoriesAlone() {
        val cache = temporary.newFolder("cache")
        val old = System.currentTimeMillis() - 7200000L
        val stale = File(cache, "browser-1.image").apply { writeText("expired"); setLastModified(old) }
        val shares = temporary.newFolder("cache", "gallery-share")
        val expired = File(shares, "image-1.jpg").apply { writeText("expired"); setLastModified(old) }
        File(shares, "image-2.jpg").writeText("active")
        File(cache, "pixiv-1.image").writeText("active")
        File(temporary.newFolder("cache", "browser-http"), "journal").apply { writeText("index"); setLastModified(old) }
        assertEquals(setOf(stale, expired), cache.expiredCacheFiles().toSet())
    }

    @Test
    fun linksOutsideCacheAreNotCountedOrCleared() {
        val cache = temporary.newFolder("cache")
        val history = temporary.newFolder("browser-history")
        File(history, "index.gz").apply { writeText("saved"); setLastModified(System.currentTimeMillis() - 7200000L) }
        runCatching { Files.createSymbolicLink(File(cache, "gallery-share").toPath(), history.toPath()) }
            .onFailure { org.junit.Assume.assumeNoException(it) }
        assertEquals(0L, cache.storageBytes())
        assertEquals(emptyList<File>(), cache.expiredCacheFiles())
        File(temporary.newFolder("browser-history", "gallery-share"), "shared.jpg").apply {
            writeText("saved")
            setLastModified(System.currentTimeMillis() - 7200000L)
        }
        assertEquals(emptyList<File>(), File(cache, "gallery-share").expiredCacheFiles())
    }
}
