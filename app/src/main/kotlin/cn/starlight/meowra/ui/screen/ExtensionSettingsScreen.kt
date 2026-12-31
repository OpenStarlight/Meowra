package cn.starlight.meowra.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import cn.starlight.meowra.R
import cn.starlight.meowra.gallery.GallerySettings
import cn.starlight.meowra.gallery.LocalGallerySettings
import cn.starlight.meowra.ui.widget.SettingGroup
import cn.starlight.meowra.ui.widget.SettingRow
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.RecentTasks

@Composable
internal fun ExtensionSettingsContent(
    rootAvailable: Boolean?,
    miui: Boolean?,
    hiddenGalleryStorage: Boolean,
    storageBusy: Boolean,
    highQualitySave: Boolean,
    refererFix: Boolean,
    onHiddenGalleryStorageChange: (Boolean) -> Unit,
    onGallerySettingsChange: (GallerySettings) -> Unit,
    onHighQualitySaveChange: (Boolean) -> Unit,
    onRefererFixChange: (Boolean) -> Unit,
) {
    val settings = LocalGallerySettings.current
    SettingGroup {
        SettingRow(
            R.string.gallery_hidden_storage, 0, 2,
            icon = MiuixIcons.Symbol.Lock,
            summary = stringResource(when {
                rootAvailable == null -> R.string.background_wallpaper_checking_root
                rootAvailable == false -> R.string.background_wallpaper_root_required
                storageBusy -> R.string.gallery_moving
                else -> R.string.gallery_hidden_storage_summary
            }),
            checked = hiddenGalleryStorage && rootAvailable != false,
            enabled = rootAvailable == true && !storageBusy,
            onCheckedChange = onHiddenGalleryStorageChange,
        )
        SettingRow(
            R.string.extension_force_blur_recents_preview, 1, 2,
            icon = MiuixIcons.Symbol.RecentTasks,
            summary = stringResource(when {
                miui == false -> R.string.gallery_blur_recents_preview_unavailable
                rootAvailable == false -> R.string.background_wallpaper_root_required
                miui == null || rootAvailable == null -> R.string.background_wallpaper_checking_root
                else -> R.string.extension_force_blur_recents_preview_summary
            }),
            checked = settings.forceBlurRecentsPreview && miui != false && rootAvailable != false,
            enabled = miui == true && rootAvailable == true,
            onCheckedChange = { onGallerySettingsChange(settings.copy(forceBlurRecentsPreview = it)) },
        )
    }
    SettingGroup {
        SettingRow(
            R.string.extension_high_quality_save, 0, 2,
            icon = MiuixIcons.Symbol.Download,
            summary = stringResource(R.string.extension_high_quality_save_summary),
            checked = highQualitySave,
            onCheckedChange = onHighQualitySaveChange,
        )
        SettingRow(
            R.string.extension_referer_fix, 1, 2,
            icon = MiuixIcons.Symbol.Link,
            summary = stringResource(R.string.extension_referer_fix_summary),
            checked = refererFix,
            onCheckedChange = onRefererFixChange,
        )
    }
}
