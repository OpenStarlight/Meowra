package cn.starlight.meowra.ui

import android.app.Activity
import android.os.Build
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.compose.runtime.compositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import cn.starlight.meowra.R
import cn.starlight.meowra.util.MiuiRecentsBlur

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

internal class GalleryWindowProtection(
    private val activity: Activity,
    private val lifecycle: Lifecycle,
    private val settings: GallerySettings,
    canBlurRecents: Boolean,
) {
    private val blurRecents = canBlurRecents && settings.hideRecentsPreview && settings.forceBlurRecentsPreview

    // 相册和单图在转场时可能同时可见
    private var visiblePages = 0
    private var hidingPreview = false
    private val legacyObserver = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
        settings.hideRecentsPreview && !settings.blockScreenCapture
    ) {
        LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> activity.window.addFlags(FLAG_SECURE)
                Lifecycle.Event.ON_RESUME -> activity.window.clearFlags(FLAG_SECURE)
                else -> Unit
            }
        }
    } else null

    fun enter() {
        if (++visiblePages != 1) return
        if (settings.blockScreenCapture) activity.window.addFlags(FLAG_SECURE)
        if (settings.hideRecentsPreview) {
            if (blurRecents) MiuiRecentsBlur.enable(activity, ::hidePreview) else hidePreview()
        }
    }

    private fun hidePreview() {
        if (hidingPreview || visiblePages == 0) return
        hidingPreview = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.setRecentsScreenshotEnabled(false)
        } else if (legacyObserver != null) {
            if (lifecycle.currentState != Lifecycle.State.RESUMED) activity.window.addFlags(FLAG_SECURE)
            lifecycle.addObserver(legacyObserver)
        }
    }

    fun leave() {
        if (--visiblePages != 0) return
        if (blurRecents) MiuiRecentsBlur.restore(activity)
        if (settings.blockScreenCapture) activity.window.clearFlags(FLAG_SECURE)
        if (hidingPreview) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.setRecentsScreenshotEnabled(true)
            } else if (legacyObserver != null) {
                lifecycle.removeObserver(legacyObserver)
                activity.window.clearFlags(FLAG_SECURE)
            }
            hidingPreview = false
        }
    }
}
