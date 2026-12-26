package cn.starlight.meowra.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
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
    val longPressSpeed: Float = 2f,
    val protectionScope: Set<GalleryProtectionScope> = setOf(GalleryProtectionScope.Private),
    val blockScreenCapture: Boolean = true,
    val hideRecentsPreview: Boolean = false,
    val forceBlurRecentsPreview: Boolean = false,
) {
    companion object {
        val longPressSpeeds = listOf(0f, 1.5f, 2f, 2.5f, 3f)
    }

    fun protects(album: GalleryAlbum): Boolean = (blockScreenCapture || hideRecentsPreview) && protectionScope.any {
        when (it) {
            GalleryProtectionScope.Regular -> !album.isPrivate && !album.sensitive
            GalleryProtectionScope.Private -> album.isPrivate
            GalleryProtectionScope.Sensitive -> album.sensitive
        }
    }
}

internal val LocalGallerySettings = compositionLocalOf { GallerySettings() }

internal class GalleryVideoSound(muted: Boolean = true, volume: Float = 1f) {
    var muted by mutableStateOf(muted)
    var volume by mutableFloatStateOf(volume)
    val level get() = if (muted) 0f else volume

    companion object {
        val Saver = listSaver<GalleryVideoSound, Any>(
            save = { listOf(it.muted, it.volume) },
            restore = { GalleryVideoSound(it[0] as Boolean, it[1] as Float) },
        )
    }
}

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
