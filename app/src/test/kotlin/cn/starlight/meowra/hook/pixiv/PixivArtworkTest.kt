package cn.starlight.meowra.hook.pixiv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PixivArtworkTest {
    private val loader = javaClass.classLoader!!
    private val first = "https://i.pximg.net/img-original/img/2026/01/02/03/04/05/123_p0.png"
    private val second = first.replace("_p0.png", "_p1_variant.jpg?size=full")
    private val thumb = "https://i.pximg.net/c/540x540/img-master/img/2026/01/02/03/04/05/123_p0_master1200.jpg"

    private class Links(private val small: String, private val full: String?)
    private class Page(private val payload: Links)
    private class Work(private val stamp: Long, private val pages: List<Page>, private val number: Long, private val cover: Links)
    private class Event(private val selected: Int, private val artwork: Any, private val flag: Boolean = true)
    private class Callback(private val event: Any, private val other: Any? = null)
    private val work = Work(456, listOf(Page(Links(thumb, first)), Page(Links(thumb, second))), 123, Links(thumb, null))

    @Test
    fun followsSaveItemAcrossMenuReorderingAndResourceChanges() {
        assertEquals(0, pixivSaveIndex(listOf("保存画像", "分享"), null))
        assertEquals(2, pixivSaveIndex(listOf("分享", "其他", "保存图片"), "保存图片"))
        assertEquals(1, pixivSaveIndex(listOf("共有", "画像を保存", "非表示"), null))
        assertNull(pixivSaveIndex(listOf("分享", "保存失败"), "保存画像"))
        assertNull(pixivSaveIndex(listOf("Save image", "Save image"), null))
    }

    @Test
    fun renamedSingleImageFields() {
        class Details(private val path: String)
        class Record(private val original: Details, private val identifier: Long)
        class Action(private val record: Record, private val index: Int)
        val action = Action(Record(Details(first), 123), 0)
        assertEquals(PixivArtwork(123, 0, first), pixivArtwork(action, loader))
    }

    @Test
    fun usesPressedPageAndIgnoresFirstPagePreview() {
        assertEquals(PixivArtwork(123, 0, first), pixivArtwork(Callback(Event(0, work), work), loader))
        assertEquals(PixivArtwork(123, 1, second), pixivArtwork(Callback(Event(1, work), work), loader))
    }

    @Test
    fun syntheticCallbackNumberIsNotThePage() {
        class Merged(private val tag: Int, private val record: Any, private val argument: Any)
        assertEquals(PixivArtwork(123, 0, first), pixivArtwork(Merged(1, work, Event(0, work)), loader))
        assertNull(pixivArtwork(Merged(0, work, Event(8, work)), loader))
    }

    @Test
    fun previewOnlyFallsBackToPidLookup() {
        val previewOnly = Work(456, emptyList(), 123, Links(thumb, null))
        assertEquals(PixivArtwork(123, 0, null), pixivArtwork(Callback(Event(0, previewOnly)), loader))
    }

    @Test
    fun ignoresWrongPageWrongWorkAndUnrelatedLinks() {
        for (link in listOf(second, first.replace("123_", "999_"), first.replace("i.pximg.net", "i.pximg.net.example.org"))) {
            val unrelated = Work(456, emptyList(), 123, Links("", link))
            assertNull(pixivArtwork(Callback(Event(0, unrelated)), loader))
        }
        assertNull(pixivArtwork(Callback(Event(-1, work)), loader))
        assertNull(pixivArtwork(Callback(Event(2, work)), loader))
    }

    @Test
    fun refusesConflictingPageEventsAndOriginals() {
        assertNull(pixivArtwork(Callback(Event(0, work), Event(1, work)), loader))
        val conflict = Work(456, emptyList(), 123, Links(first, first.replace(".png", ".jpg")))
        assertNull(pixivArtwork(Callback(Event(0, conflict)), loader))
    }
}
