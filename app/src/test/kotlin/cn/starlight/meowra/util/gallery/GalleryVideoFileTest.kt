package cn.starlight.meowra.util.gallery

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class GalleryVideoFileTest {
    private val data = ByteArray(67) { (it + 1).toByte() }
    private val reads = mutableListOf<Long>()
    private val allocated = mutableSetOf<ByteArray>()
    private var fail = false
    private val file = object : BufferedGalleryVideoFile(data.size.toLong(), 16) {
        override fun readBlock(index: Long, length: Int, reuse: ByteArray): ByteArray {
            reads.add(index)
            val buffer = if (reuse.isEmpty()) ByteArray(16).also(allocated::add) else reuse
            val start = index.toInt() * 16
            data.copyInto(buffer, 0, start, start + length)
            if (fail) throw IOException()
            return buffer
        }
    }

    @Test
    fun alternatingEndsReuseBothBuffersAndClearOnClose() {
        file.use {
            val result = ByteArray(6)
            repeat(100) {
                file.readFully(0, result, 0, 3)
                file.readFully(64, result, 3, 3)
                assertArrayEquals(byteArrayOf(1, 2, 3, 65, 66, 67), result)
            }
            assertEquals(listOf(0L, 4L), reads)
            file.readFully(0, ByteArray(1))
            file.readFully(15, result)
            assertArrayEquals(data.copyOfRange(15, 21), result)
            assertEquals(listOf(0L, 4L, 1L), reads)
            assertEquals(2, allocated.size)
        }
        assertTrue(allocated.all { buffer -> buffer.all { it == 0.toByte() } })
    }

    @Test
    fun readsAcrossMultipleBlocksAndShortTail() {
        val result = ByteArray(data.size)
        file.readFully(0, result)
        assertArrayEquals(data, result)
        file.readFully(data.size.toLong(), ByteArray(0))
        assertThrows(IOException::class.java) { file.readFully(65, ByteArray(3)) }
        assertThrows(IOException::class.java) { file.readFully(-1, ByteArray(1)) }
        assertEquals(listOf(0L, 1L, 2L, 3L, 4L), reads)
    }

    @Test
    fun failedRefillInvalidatesOnlyOverwrittenBlock() {
        val result = ByteArray(16)
        file.readFully(0, result)
        file.readFully(16, result)
        fail = true
        assertThrows(IOException::class.java) { file.readFully(32, result) }
        fail = false
        file.readFully(16, result)
        assertArrayEquals(data.copyOfRange(16, 32), result)
        file.readFully(0, result)
        assertArrayEquals(data.copyOfRange(0, 16), result)
        assertEquals(listOf(0L, 1L, 2L, 0L), reads)
    }
}
