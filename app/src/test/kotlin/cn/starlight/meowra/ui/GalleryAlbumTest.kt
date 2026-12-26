package cn.starlight.meowra.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.io.File
import kotlin.random.Random

class GalleryAlbumTest {
    @Test
    fun unmodifiedAlbumKeepsStorageOrderWithoutCopying() {
        val photos = List(50) { GalleryImage("$it", "$it.jpg", "image/jpeg", File("$it.jpg"), false, it.toLong()) }
        assertSame(photos, GalleryAlbum("album", "album", photos).images)
    }

    @Test
    fun pinnedAndUnlistedPhotosKeepStableOrder() {
        val random = Random(713)
        repeat(300) {
            val photos = List(random.nextInt(180)) { index ->
                GalleryImage(random.nextInt(150).toString(), "$index.png", "image/png", File("$index.png"), random.nextBoolean(), index.toLong())
            }
            val order = List(random.nextInt(220)) { random.nextInt(150).toString() }
            val ranks = order.withIndex().associate { it.value to it.index }
            val expected = photos.sortedWith(compareByDescending<GalleryImage> { it.pinned }.thenBy { ranks[it.id] ?: -1 })
            val album = GalleryAlbum("album", "album", photos, imageOrder = order)
            assertEquals(expected, album.images)
            assertEquals(photos.sortedByDescending { it.pinned }, album.copy(imageOrder = emptyList()).images)
        }
    }
}
