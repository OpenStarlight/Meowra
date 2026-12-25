package cn.starlight.meowra.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PixivLinkTest {
    @Test
    fun acceptsOnlyTheArtworkIdFromThePath() {
        assertEquals("153630454", pixivArtworkPidFromUrl("https://www.pixiv.net/artworks/153630454"))
        assertEquals("42", pixivArtworkPidFromUrl("https://pixiv.net/en/artworks/42/?from=share#123"))
        assertEquals("42", pixivArtworkPidFromUrl("HTTPS://WWW.PIXIV.NET:443/zh-cn/artworks/00042?ref=/artworks/123"))
        assertEquals("42", pixivArtworkPidFromUrl("http://pixiv.net:80/ja/artworks/42"))
    }

    @Test
    fun rejectsOtherWebsitesAndRedirects() {
        for (link in listOf(
            "https://www.pixiv.net.example.org/artworks/123",
            "https://example.org/?url=https://www.pixiv.net/artworks/123",
            "https://www.pixiv.net@other.example/artworks/123",
            "https://other.example@www.pixiv.net/artworks/123",
            "https://pixiv.net:8443/artworks/123",
            "javascript:open('https://www.pixiv.net/artworks/123')",
            "file://pixiv.net/artworks/123",
        )) assertNull(link, pixivArtworkPidFromUrl(link))
    }

    @Test
    fun rejectsNonArtworkPagesAndInvalidIds() {
        for (path in listOf(
            "/users/123", "/novel/show.php?id=123", "/?jump=/artworks/123", "/tags/artworks/123/extra",
            "/artworks/0", "/artworks/-42", "/artworks/9223372036854775808", "/artworks/42a",
            "/artworks/42/extra", "/artworks/42%2F123", "/artworks/42…", "/artworks/%",
        )) assertNull(path, pixivArtworkPidFromUrl("https://www.pixiv.net$path"))
    }

    @Test
    fun plainIdsAndShareTextRemainExclusiveToTheTextEntry() {
        for (input in listOf("123", "/artworks/123", "Pixiv https://www.pixiv.net/artworks/123 分享")) {
            assertNull(pixivArtworkPidFromUrl(input))
            assertEquals("123", extractPixivPid(input))
        }
    }
}
