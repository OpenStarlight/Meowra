package cn.starlight.meowra.util.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CancellationException
import kotlin.coroutines.EmptyCoroutineContext

class GalleryFingerprintsTest {
    private val reader = GalleryFingerprints(EmptyCoroutineContext)

    @Test
    fun skipsFilesWithUniqueSizes() {
        val result = reader.match(listOf(1L, 2L), listOf(3L), { it }, { error("不应读取新图片") }) {
            error("不应读取相册")
        }
        assertEquals(listOf(1L, 2L), result.available)
        assertTrue(result.duplicates.isEmpty())
    }

    @Test
    fun matchesContentAcrossNamesAndKeepsFirstNewCopy() {
        val photos = linkedMapOf("new" to "abc", "renamed" to "xyz", "second" to "abc", "other" to "aaa", "third" to "abc")
        val result = reader.match(photos.keys.toList(), listOf(3L), { 3L }, { photos.getValue(it).byteInputStream() }) {
            assertEquals(3, it.size)
            assertEquals(setOf(3L), it.map { hash -> hash.size }.toSet())
            listOf(reader.read("xyz".byteInputStream()))
        }
        assertEquals(photos.keys.toList(), result.available)
        assertEquals(setOf("renamed", "second", "third"), result.duplicates)
        assertEquals(listOf("new", "other"), result.available.filterNot { it in result.duplicates })
    }

    @Test
    fun checksBatchEvenWhenAlbumIsEmptyAndOneSizeIsUnknown() {
        val result = reader.match(listOf(1, 2), emptyList(), { if (it == 1) null else 3L }, { "abc".byteInputStream() }) { emptyList() }
        assertEquals(setOf(2), result.duplicates)
    }

    @Test
    fun comparesPlaintextAcrossBufferBoundariesAndSkipsUnreadableFiles() {
        val bytes = ByteArray(128 * 1024 + 1) { it.toByte() }
        val result = reader.match(listOf(1, 2, 3, 4), null, { error("无法预知明文大小") }, {
            when (it) {
                1 -> throw IOException()
                2 -> bytes.copyOf().apply { this[lastIndex] = 1 }.inputStream()
                3 -> null
                else -> bytes.inputStream()
            }
        }) { listOf(reader.read(bytes.inputStream())) }
        assertEquals(listOf(2, 4), result.available)
        assertEquals(setOf(4), result.duplicates)
    }

    @Test(expected = CancellationException::class)
    fun cancellationAbortsTheBatch() {
        reader.match(listOf(1), null, { null }, { throw CancellationException() }) { emptyList() }
    }
}
