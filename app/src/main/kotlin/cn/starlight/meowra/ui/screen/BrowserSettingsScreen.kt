package cn.starlight.meowra.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import cn.starlight.meowra.R
import cn.starlight.meowra.browser.BrowserLoadingIndicator
import cn.starlight.meowra.browser.BrowserSettings
import cn.starlight.meowra.browser.BrowserUserAgent
import cn.starlight.meowra.ui.widget.SettingCombo
import cn.starlight.meowra.ui.widget.SettingGroup
import cn.starlight.meowra.ui.widget.SettingRow
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppData
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Refresh

@Composable
internal fun BrowserSettingsContent(
    settings: BrowserSettings,
    glassBackdrop: Backdrop?,
    onSettingsChange: (BrowserSettings) -> Unit,
) {
    SettingGroup {
        SettingRow(
            R.string.browser_settings_gesture_shortcuts, 0, 5,
            iconRes = R.drawable.ic_gesture_swipe,
            summary = stringResource(R.string.browser_settings_gesture_shortcuts_summary),
            checked = settings.operationGestures,
            onCheckedChange = { onSettingsChange(settings.copy(operationGestures = it)) },
        )
        SettingRow(
            R.string.browser_settings_swap_buttons, 1, 5,
            iconRes = R.drawable.ic_settings_browser_swap,
            summary = stringResource(R.string.browser_settings_swap_buttons_summary),
            checked = settings.swapButtons,
            onCheckedChange = { onSettingsChange(settings.copy(swapButtons = it)) },
        )
        SettingRow(
            R.string.browser_settings_disable_cache, 2, 5,
            icon = MiuixIcons.Symbol.AppData,
            summary = stringResource(R.string.browser_settings_disable_cache_summary),
            checked = settings.disableCache,
            onCheckedChange = { onSettingsChange(settings.copy(disableCache = it)) },
        )
        SettingCombo(
            R.string.browser_settings_user_agent,
            BrowserUserAgent.entries.map { stringResource(it.label) },
            settings.userAgent.ordinal, 3, 5, glassBackdrop,
            icon = MiuixIcons.Symbol.Document,
        ) {
            onSettingsChange(settings.copy(userAgent = BrowserUserAgent.entries[it]))
        }
        SettingCombo(
            R.string.browser_settings_loading_indicator,
            BrowserLoadingIndicator.entries.map { stringResource(it.label) },
            settings.loadingIndicator.ordinal, 4, 5, glassBackdrop,
            icon = MiuixIcons.Symbol.Refresh,
            summary = if (settings.loadingIndicator == BrowserLoadingIndicator.Timeout) {
                stringResource(R.string.browser_loading_indicator_timeout_summary)
            } else null,
        ) {
            onSettingsChange(settings.copy(loadingIndicator = BrowserLoadingIndicator.entries[it]))
        }
    }
}
