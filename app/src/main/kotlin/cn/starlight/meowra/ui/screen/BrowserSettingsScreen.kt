package cn.starlight.meowra.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import cn.starlight.meowra.R
import cn.starlight.meowra.browser.BrowserSettings
import cn.starlight.meowra.browser.BrowserUserAgent
import cn.starlight.meowra.ui.widget.SettingCombo
import cn.starlight.meowra.ui.widget.SettingGroup
import cn.starlight.meowra.ui.widget.SettingRow
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppData
import top.yukonga.miuix.kmp.icon.symbol.Document

@Composable
internal fun BrowserSettingsContent(
    settings: BrowserSettings,
    glassBackdrop: Backdrop?,
    onSettingsChange: (BrowserSettings) -> Unit,
) {
    SettingGroup {
        SettingRow(
            R.string.settings_swap_browser_buttons, 0, 3,
            iconRes = R.drawable.ic_settings_browser_swap,
            summary = stringResource(R.string.settings_swap_browser_buttons_summary),
            checked = settings.swapButtons,
            onCheckedChange = { onSettingsChange(settings.copy(swapButtons = it)) },
        )
        SettingRow(
            R.string.browser_settings_disable_cache, 1, 3,
            icon = MiuixIcons.Symbol.AppData,
            summary = stringResource(R.string.browser_settings_disable_cache_summary),
            checked = settings.disableCache,
            onCheckedChange = { onSettingsChange(settings.copy(disableCache = it)) },
        )
        SettingCombo(
            R.string.browser_settings_user_agent,
            BrowserUserAgent.entries.map { stringResource(it.label) },
            settings.userAgent.ordinal, 2, 3, glassBackdrop,
            icon = MiuixIcons.Symbol.Document,
        ) {
            onSettingsChange(settings.copy(userAgent = BrowserUserAgent.entries[it]))
        }
    }
}
