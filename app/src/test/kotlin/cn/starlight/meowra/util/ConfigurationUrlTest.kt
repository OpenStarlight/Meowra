package cn.starlight.meowra.util

import cn.starlight.meowra.browser.browserJsonHttpUri
import cn.starlight.meowra.browser.isPixivOriginal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigurationUrlTest {
    @Test
    fun acceptsPlainAndEscapedUrlsInConfigurationsAndJson() {
        val expected = "https://img.example.com/album/photo.jpg"
        for (url in listOf(
            expected,
            """https:\/\/img.example.com\/album\/photo.jpg""",
            """https:\\/\\/img.example.com\\/album\\/photo.jpg""",
        )) {
            assertEquals(expected, normalizeConfigurationUrl(url))
            assertEquals(expected, browserJsonHttpUri(url)?.toASCIIString())
        }
    }

    @Test
    fun handlesMixedSlashesWithoutDecodingPercentEscapes() {
        val url = """http:\//img.example.com:8080/a|b.jpg?next=https:\/\/example.com\/%2F%5C#x\/y"""
        val expected = "http://img.example.com:8080/a%7Cb.jpg?next=https://example.com/%2F%5C#x/y"
        assertEquals(expected, normalizeConfigurationUrl(url))
        assertEquals(expected, browserJsonHttpUri(url)?.toASCIIString())
    }

    @Test
    fun onlyConfigurationsSupplyAMissingScheme() {
        val url = """img.example.com\/photo.jpg"""
        assertEquals("https://img.example.com/photo.jpg", normalizeConfigurationUrl(url))
        assertNull(browserJsonHttpUri(url))
    }

    @Test
    fun keepsPixivOriginalRestrictionsAfterUnescaping() {
        val url = """https:\/\/i.pximg.net\/img-original\/img\/123_p0.jpg"""
        assertTrue(requireNotNull(browserJsonHttpUri(url)).isPixivOriginal())
        assertFalse(requireNotNull(browserJsonHttpUri(url.replace("i.pximg.net", "example.com"))).isPixivOriginal())
        assertFalse(requireNotNull(browserJsonHttpUri(url.replace("img-original", "img-master"))).isPixivOriginal())
    }

    @Test
    fun rejectsInvalidUrlsEvenWithEscapedSlashes() {
        for (url in listOf("""ftp:\/\/example.com\/a""", """https:\/\/example.com:65536\/a""", """https:\/\/example.com\a""")) {
            assertNull(normalizeConfigurationUrl(url))
            assertNull(browserJsonHttpUri(url))
        }
    }
}
