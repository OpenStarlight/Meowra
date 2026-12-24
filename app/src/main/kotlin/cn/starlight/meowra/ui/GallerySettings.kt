package cn.starlight.meowra.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cn.starlight.meowra.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class GalleryProtectionScope(val label: Int) {
    Regular(R.string.gallery_album_regular),
    Private(R.string.gallery_album_private),
    Sensitive(R.string.gallery_album_sensitive),
}

internal data class GallerySettings(
    val maskSensitiveContent: Boolean = false,
    val checkDuplicatesOnSave: Boolean = true,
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

internal class GalleryDuplicateCheck {
    class Request(val duplicates: Int, val total: Int) {
        val keepDuplicates = CompletableDeferred<Boolean>()
    }

    var pending by mutableStateOf<Request?>(null)
        private set

    suspend fun confirm(duplicates: Int, total: Int): Boolean = withContext(Dispatchers.Main.immediate) {
        val request = Request(duplicates, total)
        pending = request
        try {
            request.keepDuplicates.await()
        } finally {
            pending = null
        }
    }
}
