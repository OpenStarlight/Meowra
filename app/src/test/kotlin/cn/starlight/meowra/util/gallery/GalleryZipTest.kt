package cn.starlight.meowra.util.gallery

import cn.starlight.meowra.ui.GalleryImage
import kotlinx.coroutines.Job
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CancellationException
import java.util.zip.ZipInputStream
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.random.Random

class GalleryZipTest {
    private val photo = GalleryImage("id", "猫/图.webp", "image/webp", File("id.webp"), false, 1_700_000_000_000L)

    @Test
    fun streamsOriginalBytesInOrderWithoutSmallOutputWrites() {
        val bytes = Random(17).nextBytes(1024 * 1024 + 9)
        var writes = 0
        val output = object : ByteArrayOutputStream() {
            override fun write(b: ByteArray, off: Int, len: Int) {
                writes++
                super.write(b, off, len)
            }
        }
        GalleryZip(output, EmptyCoroutineContext).use { archive ->
            archive.add(photo, bytes.inputStream())
            archive.add(photo.copy(file = File("other.meowraenc")), "second".byteInputStream())
        }
        assertTrue(writes in 1..8)
        ZipInputStream(output.toByteArray().inputStream()).use { zip ->
            val first = zip.nextEntry
            assertEquals("猫_图.webp", first.name)
            assertEquals(photo.savedAtMillis, first.time)
            assertArrayEquals(bytes, zip.readBytes())
            assertEquals("猫_图 (2).webp", zip.nextEntry.name)
            assertArrayEquals("second".encodeToByteArray(), zip.readBytes())
            assertNull(zip.nextEntry)
        }
    }

    @Test
    fun videoKeepsItsTypeAndDurationAcrossStorageChangesAndMixedExport() {
        val video = GalleryImage("v", "片段.mp4", "video/mp4", File("v.mp4"), false, 1_700_000_000_000L, durationMillis = 87_600L)
        val moved = video.copy(file = File("v.meowraenc"))
        assertTrue(moved.isVideo && moved.encrypted && !photo.isVideo)
        assertEquals(87_600L, moved.durationMillis)
        val bytes = Random(13).nextBytes(512 * 1024 + 7)
        val output = ByteArrayOutputStream()
        GalleryZip(output, EmptyCoroutineContext).use {
            it.add(photo, "photo".byteInputStream())
            it.add(moved, bytes.inputStream())
            it.add(video, bytes.inputStream())
        }
        ZipInputStream(output.toByteArray().inputStream()).use {
            assertEquals("猫_图.webp", it.nextEntry.name)
            assertEquals("片段.mp4", it.nextEntry.name)
            assertArrayEquals(bytes, it.readBytes())
            assertEquals("片段 (2).mp4", it.nextEntry.name)
            assertArrayEquals(bytes, it.readBytes())
            assertNull(it.nextEntry)
        }
    }

    @Test
    fun skipsExistingSuffixesAndNormalizesNames() {
        val names = GalleryExportNames()
        names.reserve("A\u030A.ZIP")
        names.reserve("Å (2).zip")
        assertEquals("å (3).zip", names.unique("å", "zip", "album"))
        assertEquals("Å (4).zip", names.unique("Å", "zip", "album"))
        assertEquals("_CON.jpg", names.unique(" CON. ", "jpg", "image"))
        assertEquals("image.png", names.unique("...", "png", "image"))
        assertEquals("图.jpg", names.unique("图", "jpg", "image"))
        for (i in 2..1000) assertEquals("图 ($i).jpg", names.unique("图", "jpg", "image"))
    }

    @Test(expected = CancellationException::class)
    fun cancellationStopsReadingAnImage() {
        val job = Job()
        val input = object : ByteArrayInputStream(ByteArray(512 * 1024)) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                check(job.isActive)
                job.cancel()
                return super.read(b, off, len)
            }
        }
        GalleryZip(ByteArrayOutputStream(), job).use { it.add(photo, input) }
    }
}
