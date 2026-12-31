package cn.starlight.meowra.gallery

import android.content.SharedPreferences
import androidx.compose.runtime.compositionLocalOf
import androidx.core.content.edit
import cn.starlight.meowra.R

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
internal val LocalUnlockedPrivateAlbumIds = compositionLocalOf<Set<String>> { emptySet() }

internal fun SharedPreferences.readGallerySettings(): GallerySettings {
    val defaults = GallerySettings()
    return GallerySettings(
        maskSensitiveContent = getBoolean("gallery_mask_sensitive_content", defaults.maskSensitiveContent),
        checkDuplicatesOnSave = getBoolean("gallery_check_duplicates_on_save", defaults.checkDuplicatesOnSave),
        longPressSpeed = getFloat("gallery_video_long_press_speed", defaults.longPressSpeed)
            .takeIf { it in GallerySettings.longPressSpeeds } ?: defaults.longPressSpeed,
        protectionScope = getStringSet("gallery_protection_scope", null)?.let { saved ->
            GalleryProtectionScope.entries.filterTo(mutableSetOf()) { it.name in saved }
        } ?: defaults.protectionScope,
        blockScreenCapture = getBoolean("gallery_block_screen_capture", defaults.blockScreenCapture),
        hideRecentsPreview = getBoolean("gallery_hide_recents_preview", defaults.hideRecentsPreview),
        forceBlurRecentsPreview = getBoolean("gallery_force_blur_recents_preview", defaults.forceBlurRecentsPreview),
    )
}

internal fun SharedPreferences.writeGallerySettings(settings: GallerySettings) {
    edit {
        putBoolean("gallery_mask_sensitive_content", settings.maskSensitiveContent)
        putBoolean("gallery_check_duplicates_on_save", settings.checkDuplicatesOnSave)
        putFloat("gallery_video_long_press_speed", settings.longPressSpeed)
        putStringSet("gallery_protection_scope", settings.protectionScope.mapTo(mutableSetOf()) { scope -> scope.name })
        putBoolean("gallery_block_screen_capture", settings.blockScreenCapture)
        putBoolean("gallery_hide_recents_preview", settings.hideRecentsPreview)
        putBoolean("gallery_force_blur_recents_preview", settings.forceBlurRecentsPreview)
    }
}
