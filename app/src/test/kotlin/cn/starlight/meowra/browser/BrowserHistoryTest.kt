package cn.starlight.meowra.browser

import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64
import java.util.zip.GZIPInputStream
import kotlin.random.Random

class BrowserHistoryTest {
    @get:Rule val temporary = TemporaryFolder()
    private val png = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
    )

    private fun BrowserHistoryRecording.Page.receive(url: String, bytes: ByteArray = png, length: Long = bytes.size.toLong()) {
        val input = response(url, "image/png", length, bytes.inputStream())
        assertArrayEquals(bytes, input.use { it.readBytes() })
    }

    @Test
    fun defaultsAndDisabledMode() = runBlocking {
        val settings = BrowserSettings()
        assertEquals(BrowserHistoryMode.Auto, settings.historyMode)
        assertEquals(5, settings.historyCount)
        assertEquals(512, settings.historyLimitMb)
        assertEquals(listOf(64, 128, 256, 512, 1024, 2048, 4096, 0), BrowserSettings.historyLimits)
        val history = BrowserHistory(temporary.root, 5)
        assertNull(history.record(settings.copy(historyMode = BrowserHistoryMode.Off), "off", false))
        history.queue.launch {}.join()
        assertTrue(temporary.root.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun linksPreserveOrderDuplicatesAndCommittedNavigation() = runBlocking {
        val history = BrowserHistory(temporary.root, 5)
        val recorder = history.record(BrowserSettings(historyMode = BrowserHistoryMode.Links), "A · B · C · …", false)!!
        val first = recorder.Page()
        val second = recorder.Page()
        val third = recorder.Page()
        val link = "https://example.org/random.php?x=3"
        second.receive(link)
        third.receive("https://example.org/third.png")
        first.receive(link)
        first.committed(0, link, 1)
        first.committed(1, "https://example.org/discard", 2)
        first.committed(2, "https://example.org/next", 3)
        first.discard(1)
        recorder.arrange(listOf(first, third, second))
        recorder.save(complete = true)
        recorder.save(complete = true)
        history.queue.launch {}.join()
        val saved = history.sessions.value!!.single()
        assertEquals(4, saved.pageCount)
        assertTrue(saved.endedAt >= saved.startedAt)
        assertEquals("A · B · C · …", saved.title)
        assertEquals(saved.directory.listFiles()!!.sumOf { it.length() }, saved.size)
        assertTrue(saved.directory.listFiles()!!.all { it.name in setOf("index.gz", "cover.jpg") })
        val restored = BrowserHistory(temporary.root, 5).restore(saved.id)!!.second
        assertEquals(listOf(link, "https://example.org/next", "https://example.org/third.png", link), restored.map { it.url })
        assertTrue(restored.all { it.image == null })
    }

    @Test
    fun jsonLinksAreAvailableBeforeImagesAndRedirectsReplaceTheOriginalPage() = runBlocking {
        val history = BrowserHistory(temporary.root, 5)
        val recorder = history.record(BrowserSettings(historyMode = BrowserHistoryMode.Links), "json", false)!!
        val links = List(5) { "https://example.org/image-$it.jpg" }
        val pages = links.map { recorder.Page(fromJson = true).apply { resolvedLink(it) } }
        pages.first().receive(links.first())
        pages[1].resolvedLink("https://example.org/hop")
        pages[1].receive("https://img.example.org/final.jpg")
        pages[2].resolvedLink("https://img.example.org/loading.jpg")
        recorder.Page().resolvedLink("https://example.org/random.php")
        recorder.save(complete = true)
        history.queue.launch {}.join()

        val saved = history.sessions.value!!.single()
        assertEquals(5, saved.pageCount)
        assertEquals(
            listOf(links[0], "https://img.example.org/final.jpg", "https://img.example.org/loading.jpg", links[3], links[4]),
            history.restore(saved.id)!!.second.map { it.url },
        )
    }

    @Test
    fun autoKeepsPendingJsonImageLinksAndRechecksEachRedirect() = runBlocking {
        val history = BrowserHistory(temporary.root, 5)
        val recorder = history.record(BrowserSettings(historyMode = BrowserHistoryMode.Auto), "auto", false)!!
        val links = listOf(
            "https://example.org/first.JPG?size=large#view",
            "https://example.org/random.php?name=photo.jpg",
            "https://example.org/redirect.png",
            "https://example.org/old.webp",
            "https://example.org/random.php",
            "https://example.org/final.avif",
        )
        val pages = links.map { recorder.Page(fromJson = true).apply { resolvedLink(it) } }
        pages[2].resolvedLink("https://example.org/still-loading.php")
        pages[3].resolvedLink("https://example.org/local.php")
        pages[3].receive("https://example.org/local.php")
        pages[4].resolvedLink("https://img.example.org/photo.png")
        recorder.save(complete = true)
        history.queue.launch {}.join()

        val saved = history.sessions.value!!.single()
        val restored = history.restore(saved.id)!!.second
        assertEquals(4, restored.size)
        assertEquals(listOf(links[0], "https://img.example.org/photo.png", links[5]), restored.filter { it.image == null }.map { it.url })
        assertArrayEquals(png, restored[1].image!!.open().use { it.readBytes() })
        val index = GZIPInputStream(File(saved.directory, "index.gz").inputStream()).use { it.readBytes().decodeToString() }
        assertFalse(".php" in index)
        assertFalse(links[2] in index)
        assertFalse(links[3] in index)
    }

    @Test
    fun imagesOnlyIgnoresPendingJsonLinks() = runBlocking {
        val history = BrowserHistory(temporary.root, 5)
        val recorder = history.record(BrowserSettings(historyMode = BrowserHistoryMode.Images), "images", false)!!
        recorder.Page(fromJson = true).resolvedLink("https://example.org/not-loaded.jpg")
        recorder.save(complete = true)
        history.queue.launch {}.join()
        assertTrue(history.sessions.value!!.isEmpty())
    }

    @Test
    fun imagesOnlyRequireCompleteBodiesAndRoundTripWithoutSourceUrls() = runBlocking {
        val history = BrowserHistory(temporary.root, 5)
        val recorder = history.record(BrowserSettings(historyMode = BrowserHistoryMode.Images), "Images", false)!!
        val direct = "https://example.org/low.png?private=1"
        recorder.Page().receive(direct)
        recorder.Page().receive("https://example.org/unknown", length = -1)
        recorder.Page().receive("https://example.org/short", length = png.size + 10L)
        recorder.Page().response("https://example.org/partial", "image/png", -1, png.inputStream()).use { it.read() }
        recorder.Page().response("https://example.org/empty", "text/html", 0, "".byteInputStream()).close()
        recorder.save(complete = true)
        history.queue.launch {}.join()
        val saved = history.sessions.value!!.single()
        val index = GZIPInputStream(File(saved.directory, "index.gz").inputStream()).use { it.readBytes().decodeToString() }
        assertFalse("example.org" in index)
        val restored = history.restore(saved.id)!!.second
        assertEquals(2, restored.size)
        for (page in restored) {
            assertEquals("image/png", page.image!!.mime)
            assertArrayEquals(png, page.image.open().use { it.readBytes() })
            assertFalse("example.org" in page.url)
        }
    }

    @Test
    fun imageBytesDetermineTheTypeEvenWithMissingOrMisleadingHeaders() = runBlocking {
        val history = BrowserHistory(temporary.root, 5)
        val recorder = history.record(BrowserSettings(historyMode = BrowserHistoryMode.Images), "formats", false)!!
        val error = "<html>Denied</html>".encodeToByteArray()
        recorder.Page().receive("https://example.org/error", error)
        for (type in listOf("", "application/octet-stream", "image/jpeg")) {
            val stream = recorder.Page().response("https://example.org/image", type, -1, png.inputStream())
            stream.use {
                for (byte in png) assertEquals(byte.toInt() and 255, it.read())
                assertEquals(-1, it.read())
            }
        }
        recorder.save(complete = true)
        history.queue.launch {}.join()
        val restored = history.restore(history.sessions.value!!.single().id)!!.second
        assertEquals(listOf("image/png", "image/png", "image/png"), restored.map { it.image?.mime })
    }

    @Test
    fun automaticUsesOnlyTheFinalPathExtension() = runBlocking {
        val history = BrowserHistory(temporary.root, 5)
        val recorder = history.record(BrowserSettings(historyMode = BrowserHistoryMode.Auto), "Mixed", false)!!
        val urls = listOf(
            "https://example.org/cover.JPEG?token=one#top",
            "https://example.org/random.php?image=cover.jpg",
            "https://example.org/album.png/original",
            "https://example.org/photo.avif",
        )
        urls.forEach { recorder.Page().receive(it) }
        recorder.save(complete = true)
        history.queue.launch {}.join()
        val saved = history.sessions.value!!.single()
        val restored = history.restore(saved.id)!!.second
        assertEquals(4, restored.size)
        assertEquals(listOf(urls[0], urls[3]), restored.filter { it.image == null }.map { it.url })
        assertEquals(listOf(false, true, true, false), restored.map { it.image != null })
        val index = GZIPInputStream(File(saved.directory, "index.gz").inputStream()).use { it.readBytes().decodeToString() }
        assertFalse("random.php" in index)
        assertFalse("album.png" in index)
    }

    @Test
    fun truncationUsesPageOrderAndIsIndependentPerSession() = runBlocking {
        val history = BrowserHistory(temporary.root, 5)
        val settings = BrowserSettings(historyMode = BrowserHistoryMode.Images, historyLimitMb = 1)
        val first = history.record(settings, "first", false)!!
        val a = first.Page()
        val b = first.Page()
        val c = first.Page()
        val large = png + Random(123).nextBytes(670_000)
        b.receive("https://example.org/b", large)
        c.receive("https://example.org/c")
        a.receive("https://example.org/a", large)
        first.Page().receive("https://example.org/after")
        first.save(complete = true)
        val second = history.record(settings, "second", false)!!
        second.Page().receive("https://example.org/d", large)
        second.Page().receive("https://example.org/e")
        second.save(complete = true)
        history.queue.launch {}.join()
        val saved = history.sessions.value!!.associateBy { it.title }
        assertEquals(1, saved.getValue("first").pageCount)
        assertEquals(2, saved.getValue("second").pageCount)
        for (session in saved.values) {
            assertTrue(session.size <= 1024 * 1024)
            assertEquals(session.size, session.directory.listFiles()!!.sumOf { it.length() })
            assertArrayEquals(large, history.restore(session.id)!!.second.first().image!!.open().use { it.readBytes() })
        }
        val overflow = history.record(settings, "over", false)!!
        overflow.Page().receive("https://example.org/over", large + large)
        overflow.Page().receive("https://example.org/skipped")
        overflow.save(complete = true)
        history.queue.launch {}.join()
        assertEquals(2, history.sessions.value!!.size)
        assertEquals(2, temporary.root.listFiles()!!.size)
    }

    @Test
    fun capacityStopsTheArchiveButWebViewStillGetsTheWholeImage() = runBlocking {
        val history = BrowserHistory(temporary.root, 5)
        val settings = BrowserSettings(historyMode = BrowserHistoryMode.Images, historyLimitMb = 1)
        val recorder = history.record(settings, "limited", false)!!
        recorder.Page().receive("https://example.org/first", png + Random(4).nextBytes(800_000))
        recorder.Page().receive("https://example.org/second", png + Random(5).nextBytes(2_000_000))
        recorder.Page().receive("https://example.org/last")
        assertEquals(1, recorder.folder.listFiles()!!.size)
        recorder.save(complete = true)
        history.queue.launch {}.join()
        assertEquals(1, history.sessions.value!!.single().pageCount)

        val unlimited = history.record(settings.copy(historyLimitMb = 0), "unlimited", false)!!
        unlimited.Page().receive("https://example.org/first", png + Random(6).nextBytes(2_000_000))
        unlimited.Page().receive("https://example.org/last")
        unlimited.save(complete = true)
        history.queue.launch {}.join()
        val saved = history.sessions.value!!.first()
        assertTrue(saved.size > 1_048_576L)
        assertEquals(2, saved.pageCount)
    }

    @Test
    fun aLargePreloadedPageDoesNotBlockAnEarlierResponse() = runBlocking {
        val history = BrowserHistory(temporary.root, 5)
        val recorder = history.record(BrowserSettings(historyMode = BrowserHistoryMode.Auto, historyLimitMb = 1), "order", false)!!
        val first = recorder.Page()
        val second = recorder.Page()
        val third = recorder.Page()
        second.receive("https://example.org/large", png + Random(9).nextBytes(1_100_000))
        third.receive("https://example.org/after.png")
        first.receive("https://example.org/small")
        recorder.save(complete = true)
        history.queue.launch {}.join()
        val saved = history.sessions.value!!.single()
        val page = history.restore(saved.id)!!.second.single()
        assertArrayEquals(png, page.image!!.open().use { it.readBytes() })
    }

    @Test
    fun onlyTheLastCompleteBackgroundSnapshotIsRecovered() = runBlocking {
        val history = BrowserHistory(temporary.root, 5)
        val recorder = history.record(BrowserSettings(historyMode = BrowserHistoryMode.Auto), "snapshot", false)!!
        recorder.Page().receive("https://example.org/random")
        recorder.save()
        history.queue.launch {}.join()
        recorder.Page().receive("https://example.org/second.png")
        recorder.save()
        history.queue.launch {}.join()
        assertTrue(history.sessions.value!!.isEmpty())
        recorder.Page().receive("https://example.org/unfinished")
        File(recorder.folder, ".index.gz").writeText("unfinished")
        val reopened = BrowserHistory(temporary.root, 5)
        reopened.queue.launch {}.join()
        val saved = reopened.sessions.value!!.single()
        val pages = reopened.restore(saved.id)!!.second
        assertEquals(2, pages.size)
        assertArrayEquals(png, pages.first().image!!.open().use { it.readBytes() })
        assertEquals("https://example.org/second.png", pages.last().url)
        assertEquals(saved.directory.listFiles()!!.sumOf { it.length() }, saved.size)
        assertEquals(1, temporary.root.listFiles()!!.size)
    }

    @Test
    fun aResumedSessionReplacesItsSnapshotWithoutDuplicates() = runBlocking {
        val history = BrowserHistory(temporary.root, 5)
        val recorder = history.record(BrowserSettings(), "resume", false)!!
        recorder.Page().receive("https://example.org/first.png")
        recorder.save()
        history.queue.launch {}.join()
        recorder.Page().receive("https://example.org/last.png")
        recorder.save(complete = true)
        history.queue.launch {}.join()
        val saved = history.sessions.value!!.single()
        assertEquals(2, saved.pageCount)
        assertEquals(1, temporary.root.listFiles()!!.size)
        assertEquals(saved.directory.listFiles()!!.sumOf { it.length() }, saved.size)
    }

    @Test
    fun clearRemovesSavedSessionsAndLeavesActiveRecordingAlone() = runBlocking {
        val history = BrowserHistory(temporary.root, 5)
        for (mode in listOf(BrowserHistoryMode.Links, BrowserHistoryMode.Images)) {
            val recorder = history.record(BrowserSettings(historyMode = mode), mode.name, false)!!
            recorder.Page().receive("https://example.org/saved.png")
            recorder.save(complete = true)
        }
        val active = history.record(BrowserSettings(historyMode = BrowserHistoryMode.Images), "active", false)!!
        active.Page().receive("https://example.org/active.png")
        active.save()
        history.queue.launch {}.join()
        val saved = history.sessions.value!!
        assertEquals(2, saved.size)

        history.clear()
        history.queue.launch {}.join()
        assertTrue(history.sessions.value!!.isEmpty())
        for (session in saved) {
            assertNull(history.restore(session.id))
            assertFalse(session.directory.exists())
        }
        assertEquals(active.folder, temporary.root.listFiles()!!.single())

        active.save(complete = true)
        history.queue.launch {}.join()
        val reopened = BrowserHistory(temporary.root, 5)
        reopened.queue.launch {}.join()
        assertEquals("active", reopened.sessions.value!!.single().title)
    }

    @Test
    fun oldestSessionsArePrunedAndDeletionRemovesResources() = runBlocking {
        val history = BrowserHistory(temporary.root, 2)
        repeat(3) {
            val recorder = history.record(BrowserSettings(historyMode = BrowserHistoryMode.Images), "album-$it", false)!!
            recorder.Page().receive("https://example.org/$it.png")
            recorder.save(complete = true)
            history.queue.launch {}.join()
        }
        assertEquals(listOf("album-2", "album-1"), history.sessions.value!!.map { it.title })
        assertEquals(2, temporary.root.listFiles()!!.size)
        history.setLimit(1)
        history.queue.launch {}.join()
        val saved = history.sessions.value!!.single()
        assertEquals("album-2", saved.title)
        history.delete(saved)
        history.queue.launch {}.join()
        assertFalse(saved.directory.exists())
        assertNull(history.restore(saved.id))
        assertTrue(temporary.root.listFiles()!!.isEmpty())
    }
}
