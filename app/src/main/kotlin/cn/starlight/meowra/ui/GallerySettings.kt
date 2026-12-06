package cn.starlight.meowra.ui

import androidx.compose.runtime.compositionLocalOf

internal data class GallerySettings(
    val maskSensitiveContent: Boolean = false,
)

internal val LocalGallerySettings = compositionLocalOf { GallerySettings() }
