package cn.starlight.meowra.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import cn.starlight.meowra.R

internal enum class MeowraPage(private val titleRes: Int? = null, private val fixedTitle: String? = null) {
    Home(R.string.home),
    Configurations(R.string.configurations),
    Gallery(R.string.gallery),
    Settings(R.string.settings),
    Theme(R.string.theme_settings),
    Storage(R.string.settings_storage),
    About(R.string.settings_about),
    ConfigurationEditor(R.string.config_create),
    BrowserSettings(R.string.browser_settings),
    GallerySettings(R.string.gallery_settings),
    GalleryContentProtection(R.string.gallery_content_protection),
    GalleryAlbumEditor(R.string.gallery_create),
    References(fixedTitle = "引用"),
    ExtensionSettings(R.string.extension_settings),
    HookSettings(R.string.hook_settings),
    BrowserHistory(R.string.browser_history);

    @Composable
    fun title(): String = fixedTitle ?: stringResource(checkNotNull(titleRes))
}

internal val MeowraMainPages = listOf(MeowraPage.Home, MeowraPage.Configurations, MeowraPage.Gallery, MeowraPage.Settings)
