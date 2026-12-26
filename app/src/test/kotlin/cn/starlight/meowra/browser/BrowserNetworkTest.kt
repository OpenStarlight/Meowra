package cn.starlight.meowra.browser

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream

class BrowserNetworkTest {
    @get:Rule val cache = TemporaryFolder()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val origin = URI("http://127.0.0.1:${server.address.port}/")

    @After
    fun close() = server.stop(0)

    @Test
    fun imageCompletesOnceOnLastByteWithoutWaitingForClose() {
        val request = BrowserPageRequest(origin.toString(), 0)
        var completed = 0
        request.responseStream("abc".toResponseBody()) { completed++ }.use { input ->
            assertEquals('a'.code, input.read())
            assertEquals(0, completed)
            assertEquals(2, input.read(ByteArray(8)))
            assertEquals(1, completed)
            assertEquals(-1, input.read())
        }
        assertEquals(1, completed)
    }

    @Test
    fun largeImagePreservesBytesAcrossReadSizesAndOffsets() {
        val bytes = ByteArray(512 * 1024 + 17) { (it * 31 + it / 997).toByte() }
        val output = ByteArray(bytes.size)
        val request = BrowserPageRequest(origin.toString(), 0)
        var completed = 0
        request.responseStream(bytes.toResponseBody()) { completed++ }.use { input ->
            var copied = input.read(output, 0, 32 * 1024)
            assertTrue(copied in 1..8192)
            assertEquals(0, input.read(output, copied, 0))
            output[copied++] = input.read().toByte()
            while (copied < bytes.size) {
                val count = input.read(output, copied, minOf(32767, bytes.size - copied))
                assertTrue(count > 0)
                copied += count
            }
            assertEquals(1, completed)
            assertEquals(-1, input.read())
        }
        assertArrayEquals(bytes, output)
        assertEquals(1, completed)
    }

    @Test
    fun cancellationUnblocksAFullImageBuffer() {
        val full = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val source = object : ForwardingSource(Buffer().write(ByteArray(512 * 1024))) {
            var readBytes = 0L
            override fun read(sink: Buffer, byteCount: Long): Long {
                val count = super.read(sink, byteCount)
                readBytes += count
                if (readBytes > 144L * 1024) full.countDown()
                return count
            }
            override fun close() {
                super.close()
                closed.countDown()
            }
        }
        val request = BrowserPageRequest(origin.toString(), 0)
        val body = source.buffer().asResponseBody(contentLength = 512L * 1024)
        request.responseStream(body) { throw AssertionError("Cancelled image completed") }.use { input ->
            repeat(2) { assertTrue(input.read(ByteArray(32 * 1024)) > 0) }
            assertTrue(full.await(3, TimeUnit.SECONDS))
            request.cancel()
            assertTrue(closed.await(3, TimeUnit.SECONDS))
            assertThrows(IOException::class.java) { input.read() }
        }
    }

    @Test
    fun failureDuringReadAheadIsNotReportedAsEof() {
        val source = object : ForwardingSource(Buffer().write(ByteArray(16384))) {
            override fun read(sink: Buffer, byteCount: Long): Long {
                val count = super.read(sink, byteCount)
                if (count < 0) throw IOException("Interrupted image")
                return count
            }
        }
        val request = BrowserPageRequest(origin.toString(), 0)
        val body = source.buffer().asResponseBody(contentLength = 512L * 1024)
        request.responseStream(body) {}.use { input ->
            repeat(2) { assertEquals(8192, input.read(ByteArray(32 * 1024))) }
            assertThrows(IOException::class.java) { input.read() }
        }
    }

    @Test
    fun unknownLengthImageWaitsForEofAndCancellationSuppressesCompletion() {
        var completed = 0
        val request = BrowserPageRequest(origin.toString(), 0)
        request.responseStream(Buffer().writeUtf8("abc").asResponseBody()) { completed++ }.use { input ->
            assertEquals(3, input.read(ByteArray(4)))
            assertEquals(0, completed)
            assertEquals(-1, input.read())
            assertEquals(1, completed)
        }
        val cancelled = BrowserPageRequest(origin.toString(), 0)
        cancelled.responseStream("abc".toResponseBody()) { completed++ }.use { input ->
            input.read()
            cancelled.cancel()
        }
        assertEquals(1, completed)
    }

    @Test
    fun streamedJsonEnforcesTheLimitAfterDecompression() = runBlocking {
        val limit = 1024 * 1024
        server.createContext("/") { exchange ->
            exchange.use {
                it.responseHeaders.add("Content-Encoding", "gzip")
                it.sendResponseHeaders(200, 0)
                GZIPOutputStream(it.responseBody).use { output -> output.write(ByteArray(limit + 1)) }
            }
        }
        server.start()
        browserGet(origin, "Test", "application/json") { response ->
            browserJsonInput(response.body).use { input ->
                assertThrows(IOException::class.java) { input.readBytes() }
            }
        }
        assertEquals(limit, browserJsonInput(ByteArray(limit).toResponseBody()).use { it.readBytes().size })
    }

    @Test
    fun onlyCrossOriginHttp1RedirectsDrainOnAnotherThread() {
        fun closedInline(location: String, protocol: Protocol = Protocol.HTTP_1_1, size: Long = 1L): Boolean {
            val caller = Thread.currentThread()
            val closed = CountDownLatch(1)
            var inlineClose = false
            val network = Response.Builder().request(Request.Builder().url(origin.toURL()).build())
                .protocol(protocol).code(302).message("Found").header("Location", location).build()
            val body = object : ResponseBody() {
                override fun contentType() = null
                override fun contentLength() = size
                override fun source() = Buffer()
                override fun close() {
                    inlineClose = Thread.currentThread() === caller
                    closed.countDown()
                }
            }
            network.newBuilder().networkResponse(network).body(body).build().closeRedirect()
            assertTrue(closed.await(3, TimeUnit.SECONDS))
            return inlineClose
        }
        assertTrue(closedInline("/photo"))
        assertFalse(closedInline("https://img.example/photo"))
        assertTrue(closedInline("https://img.example/photo", Protocol.HTTP_2))
        assertTrue(closedInline("https://img.example/photo", size = 0))
    }

    @Test
    fun pageCacheRespectsHeadersAndSkipsPrivateResponses() {
        val requests = AtomicInteger()
        server.createContext("/") { exchange ->
            exchange.use {
                val body = requests.incrementAndGet().toString().toByteArray()
                it.responseHeaders.add("Cache-Control", "public, max-age=600")
                if (it.requestURI.path == "/login") it.responseHeaders.add("Set-Cookie", "id=1")
                if (it.requestURI.path == "/etag") {
                    it.responseHeaders.set("Cache-Control", "max-age=0")
                    it.responseHeaders.add("ETag", "\"v1\"")
                    if (it.requestHeaders.getFirst("If-None-Match") == "\"v1\"") {
                        it.sendResponseHeaders(304, -1)
                        return@use
                    }
                }
                it.sendResponseHeaders(200, body.size.toLong())
                it.responseBody.write(body)
            }
        }
        server.start()
        fun fetch(path: String, agent: String = "Test", bypass: Boolean = false, headers: Map<String, String> = emptyMap()): String {
            val url = origin.resolve(path).toString().toHttpUrl()
            return browserPageGet(cache.root, url, agent, headers, bypass, false).execute().use { it.body.string() }
        }
        try {
            assertEquals("1", fetch("/image#first"))
            assertEquals("1", fetch("/image#second"))
            assertEquals("2", fetch("/image", bypass = true))
            assertEquals("3", fetch("/image", headers = mapOf("Cookie" to "id=1")))
            assertEquals("1", fetch("/image"))
            assertEquals("4", fetch("/image", agent = "Other"))
            assertEquals("5", fetch("/login"))
            assertEquals("6", fetch("/login"))
            assertEquals("7", fetch("/etag"))
            assertEquals("7", fetch("/etag"))
            assertEquals(8, requests.get())
        } finally {
            browserPageClient(cache.root).cache?.close()
        }
    }

    @Test
    fun pageRequestsUseOnlyTheTargetRefererAndSelectedUserAgent() {
        val headers = mapOf("User-Agent" to "Old", "Referer" to "https://old.example/", "Host" to "old.example")
        fun request(url: String, fix: Boolean = true) =
            browserPageGet(cache.root, url.toHttpUrl(), "Selected", headers, true, fix).request()

        val image = request("https://i.pximg.net/file")
        assertEquals("Selected", image.header("User-Agent"))
        assertEquals("https://www.pixiv.net/", image.header("Referer"))
        assertEquals("no-cache, no-store", image.header("Cache-Control"))
        assertNull(image.header("Host"))
        assertNull(request("https://i.pximg.net/file", false).header("Referer"))
        assertNull(request("https://i.pximg.net:8443/file").header("Referer"))
        assertNull(request("https://i.pximg.net.example/file").header("Referer"))
        assertEquals("https://weibo.com/", request("https://wx1.sinaimg.cn/file").header("Referer"))
    }

    @Test
    fun redirectsKeepTheTargetOriginAndDoNotRepeatTheRandomEndpoint() {
        val hits = CopyOnWriteArrayList<String>()
        server.createContext("/") { exchange ->
            exchange.use {
                hits.add(it.requestURI.path)
                if (it.requestURI.path == "/random") it.responseHeaders.add("Location", "/photo?q=1")
                it.sendResponseHeaders(if (it.requestURI.path == "/random") 302 else 200, -1)
            }
        }
        server.start()
        val start = origin.resolve("/random#part").toString()
        val load = BrowserPageRequest(start, 25)
        fun fetch(url: String) = browserPageGet(cache.root, url.toHttpUrl(), "Test", emptyMap(), true, false).execute()
        val target = fetch(start).use { requireNotNull(load.redirect(it.header("Location"))) }
        assertEquals(origin.resolve("/photo?q=1#part").toString(), target.url)
        assertEquals(25L, target.startedAt)
        assertFalse(target.canRecord(start))
        assertFalse(target.canRecord(start.substringBefore('#')))
        assertTrue(target.canRecord(target.url))
        val last = requireNotNull(target.redirect("/image.jpg"))
        assertFalse(last.canRecord(start))
        assertFalse(last.canRecord(target.url))
        assertTrue(last.canRecord(last.url))
        fetch(target.url).use { assertEquals(200, it.code) }
        assertEquals(listOf("/random", "/photo"), hits)
        assertEquals("https://img.example/p%7Cq#x", load.redirect("https://img.example/p|q#x")?.url)
        assertNull(load.redirect("file:///tmp/file"))
        assertNull(load.redirect("https://user@img.example/"))
        assertNull(load.redirect("#another"))
        assertNull(target.redirect("/random#other"))
    }

    @Test
    fun jsonRedirectLoopStopsBeforeASecondDraw() = runBlocking {
        val hits = CopyOnWriteArrayList<String>()
        server.createContext("/") { exchange ->
            exchange.use {
                hits.add(it.requestURI.path)
                it.responseHeaders.add("Location", if (it.requestURI.path == "/") "/next" else "/#loop")
                it.sendResponseHeaders(302, -1)
            }
        }
        server.start()
        assertNull(resolveBrowserJsonLinks(origin.toString(), "", 1, "Test", false))
        assertEquals(listOf("/", "/next"), hits)
    }

    @Test
    fun reusesTheConnectionWithoutLeakingRequestHeaders() = runBlocking {
        val ports = CopyOnWriteArrayList<Int>()
        server.createContext("/") { exchange ->
            exchange.use {
                ports.add(it.remoteAddress.port)
                val headers = listOf("User-Agent", "Accept", "Cache-Control", "Referer")
                    .joinToString("|") { name -> it.requestHeaders.getFirst(name).orEmpty() }
                it.responseHeaders.add("Content-Encoding", "gzip")
                it.sendResponseHeaders(200, 0)
                GZIPOutputStream(it.responseBody).use { output -> output.write(headers.toByteArray()) }
            }
        }
        server.start()
        val json = browserGet(origin, "Test", "application/json", disableCache = true) { it.body.string() }
        val image = browserGet(
            origin, "Photo", "image/*", referer = "https://www.pixiv.net/", download = true,
        ) { it.body.string() }
        assertEquals("Test|application/json|no-cache, no-store|", json)
        assertEquals("Photo|image/*||https://www.pixiv.net/", image)
        assertEquals(2, ports.size)
        assertEquals(ports.first(), ports.last())
    }

    @Test
    fun neverAutomaticallyFollowsAnImageRedirect() = runBlocking {
        server.createContext("/") { exchange ->
            exchange.use {
                it.responseHeaders.add("Location", "/other")
                it.sendResponseHeaders(if (it.requestURI.path == "/") 302 else 200, -1)
            }
        }
        server.start()
        val code = browserGet(origin, "Test", "image/*", download = true) { it.code }
        assertEquals(302, code)
    }

    @Test
    fun doesNotRepeatARandomRequestOnImmediateRetry() = runBlocking {
        val requests = AtomicInteger()
        server.createContext("/") { exchange ->
            exchange.use {
                requests.incrementAndGet()
                it.responseHeaders.add("Retry-After", "0")
                it.sendResponseHeaders(503, -1)
            }
        }
        server.start()
        assertNull(resolveBrowserJsonLinks(origin.toString(), "", 1, "Test", false))
        assertEquals(1, requests.get())
    }

    @Test
    fun cancellationInterruptsAStalledBody() = runBlocking {
        val reading = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        server.createContext("/") { exchange ->
            exchange.use {
                it.sendResponseHeaders(200, 0)
                it.responseBody.flush()
                release.await(6, TimeUnit.SECONDS)
            }
        }
        server.start()
        try {
            val job = launch {
                browserGet(origin, "Test", "application/json") {
                    reading.complete(Unit)
                    it.body.string()
                }
            }
            withTimeout(5_000) { reading.await() }
            withTimeout(2_000) { job.cancelAndJoin() }
            assertTrue(job.isCancelled)
        } finally {
            release.countDown()
        }
    }
}
