package cn.starlight.meowra.ui.screen

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.browser.BrowserHistoryMode
import cn.starlight.meowra.browser.BrowserLoadingIndicator
import cn.starlight.meowra.browser.BrowserSettings
import cn.starlight.meowra.browser.BrowserUserAgent
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.widget.SettingCombo
import cn.starlight.meowra.ui.widget.SettingGroup
import cn.starlight.meowra.ui.widget.SettingRow
import cn.starlight.meowra.ui.widget.SettingValueDialog
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppData
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.RecentTasks
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Save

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
            summary = stringResource(R.string.browser_settings_user_agent_summary),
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

    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    val heading = stringResource(R.string.browser_history)
    if (material) Text(heading, Modifier.padding(start = 16.dp), style = style.body, color = style.primary)
    else MiuixText(heading, Modifier.padding(start = 20.dp), style = style.caption, color = style.secondaryText)
    var editingCount by rememberSaveable { mutableStateOf(false) }
    SettingGroup {
        SettingCombo(
            R.string.browser_history_mode,
            BrowserHistoryMode.entries.map { stringResource(it.label) },
            settings.historyMode.ordinal, 0, 3, glassBackdrop,
            icon = MiuixIcons.Symbol.Save,
            summary = stringResource(when (settings.historyMode) {
                BrowserHistoryMode.Off -> R.string.browser_history_off_summary
                BrowserHistoryMode.Auto -> R.string.browser_history_auto_summary
                BrowserHistoryMode.Links -> R.string.browser_history_links_summary
                BrowserHistoryMode.Images -> R.string.browser_history_images_summary
            }),
        ) {
            onSettingsChange(settings.copy(historyMode = BrowserHistoryMode.entries[it]))
        }
        SettingRow(
            R.string.browser_history_count, 1, 3,
            icon = MiuixIcons.Symbol.RecentTasks,
            summary = stringResource(R.string.browser_history_count_summary),
            onClick = { editingCount = true },
            trailing = {
                val value = settings.historyCount.toString()
                if (material) Text(value, color = style.secondaryText)
                else MiuixText(value, color = style.secondaryText, style = style.body)
            },
        )
        SettingCombo(
            R.string.browser_history_limit,
            BrowserSettings.historyLimits.map { mb ->
                when {
                    mb == 0 -> stringResource(R.string.browser_history_unlimited)
                    mb < 1024 -> stringResource(R.string.browser_history_mb, mb)
                    else -> stringResource(R.string.browser_history_gb, mb / 1024)
                }
            },
            BrowserSettings.historyLimits.indexOf(settings.historyLimitMb), 2, 3, glassBackdrop,
            icon = MiuixIcons.Symbol.Folder,
            summary = stringResource(R.string.browser_history_limit_summary),
        ) {
            onSettingsChange(settings.copy(historyLimitMb = BrowserSettings.historyLimits[it]))
        }
    }
    if (editingCount) SettingValueDialog(
        stringResource(R.string.browser_history_count), settings.historyCount, 1..Int.MAX_VALUE,
        stringResource(R.string.config_image_count_hint), onDismiss = { editingCount = false },
    ) {
        onSettingsChange(settings.copy(historyCount = it))
        editingCount = false
    }
}
