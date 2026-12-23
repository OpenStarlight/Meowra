package cn.starlight.meowra.ui

import androidx.compose.runtime.compositionLocalOf
import cn.starlight.meowra.R

internal enum class GalleryProtectionScope(val label: Int) {
    Regular(R.string.gallery_album_regular),
    Private(R.string.gallery_album_private),
    Sensitive(R.string.gallery_album_sensitive),
}

internal data class GallerySettings(
    val maskSensitiveContent: Boolean = false,
    val protectionScope: Set<GalleryProtectionScope> = setOf(GalleryProtectionScope.Private),
    val blockScreenCapture: Boolean = true,
    val hideRecentsPreview: Boolean = false,
    val forceBlurRecentsPreview: Boolean = false,
) {
    fun protects(album: GalleryAlbum): Boolean = (blockScreenCapture || hideRecentsPreview) && protectionScope.any {
        when (it) {
            GalleryProtectionScope.Regular -> !album.isPrivate && !album.sensitive
            GalleryProtectionScope.Private -> album.isPrivate
            GalleryProtectionScope.Sensitive -> album.sensitive
        }
    }
}

internal val LocalGallerySettings = compositionLocalOf { GallerySettings() }
