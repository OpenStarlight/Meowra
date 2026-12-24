package cn.starlight.meowra.ui.screen

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Switch as MaterialSwitch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.*
import cn.starlight.meowra.ui.widget.LocalActionDialogBackdrop
import cn.starlight.meowra.ui.widget.MeowraActionDialog
import cn.starlight.meowra.ui.widget.EditorNameField
import cn.starlight.meowra.ui.widget.Os4ControlShadow
import cn.starlight.meowra.ui.widget.SettingCombo
import cn.starlight.meowra.ui.widget.SettingGroup
import cn.starlight.meowra.ui.widget.SettingRow
import cn.starlight.meowra.ui.widget.SettingSlider
import cn.starlight.meowra.ui.widget.SettingValueDialog
import cn.starlight.meowra.ui.widget.os4TextFieldColors
import cn.starlight.meowra.util.isDuplicateConfigurationName
import cn.starlight.meowra.util.normalizeConfigurationUrl
import java.util.Locale
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.FloatingActionButton as MiuixFloatingActionButton
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButton
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.AppData
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ConfigurationList(
    configurations: ConfigurationState,
    searchQuery: String,
    onToggle: (String, Boolean) -> Unit,
    onEdit: (String?) -> Unit,
    onDelete: (String) -> Unit,
) {
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    var pendingDeletion by rememberSaveable { mutableStateOf<String?>(null) }
    val totalWeight = configurations.enabled.takeIf { it.size >= 2 }?.sumOf { it.weight.toLong() } ?: 0L
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val items = remember(configurations.items, searchQuery) {
        if (searchQuery.isEmpty()) configurations.items
        else configurations.items.filter {
            it.name.contains(searchQuery, ignoreCase = true) || it.url.contains(searchQuery, ignoreCase = true)
        }
    }
    if (items.isEmpty()) {
        val label = stringResource(if (searchQuery.isEmpty()) R.string.config_empty else R.string.search_no_results)
        Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
            if (material) Text(label, color = style.secondaryText, style = style.body)
            else MiuixText(label, color = style.secondaryText, style = style.body)
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach { configuration ->
            key(configuration.id) {
                val selected = configuration.id in configurations.enabledIds
                val selectLabel = stringResource(if (selected) R.string.config_selected else R.string.config_select)
                val probability = if (selected && totalWeight > 0) {
                    val product = configuration.weight * 100L
                    if (product * 10 < totalWeight) {
                        stringResource(R.string.config_probability_below_minimum)
                    } else {
                        val format = if (product % totalWeight == 0L) "%.0f" else "%.1f"
                        stringResource(R.string.config_probability, String.format(locale, format, product.toDouble() / totalWeight))
                    }
                } else null
                var previousProbability by remember { mutableStateOf<String?>(null) }
                if (probability != null) SideEffect { previousProbability = probability }
                val content: @Composable () -> Unit = {
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(start = 18.dp, top = 16.dp, end = 12.dp, bottom = 12.dp),
                    ) {
                        val editLabel = stringResource(R.string.config_action_edit)
                        val deleteLabel = stringResource(R.string.config_action_delete)
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                Modifier.weight(1f).padding(end = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (material) {
                                        Text(configuration.name, Modifier.weight(1f, fill = false),
                                            color = style.text, style = MaterialTheme.typography.titleMedium,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    } else {
                                        MiuixText(configuration.name, Modifier.weight(1f, fill = false),
                                            color = style.text, style = style.body, fontWeight = FontWeight.Medium,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    AnimatedVisibility(probability != null, enter = fadeIn(), exit = fadeOut()) {
                                        val label = probability ?: previousProbability.orEmpty()
                                        val badge = Modifier
                                            .background(style.primary.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                        if (material) {
                                            Text(label, badge, color = style.primary, fontSize = 10.sp, lineHeight = 12.sp,
                                                fontWeight = FontWeight.Bold, maxLines = 1)
                                        } else {
                                            MiuixText(label, badge, color = style.primary, fontSize = 10.sp, lineHeight = 12.sp,
                                                fontWeight = FontWeight.Bold, maxLines = 1)
                                        }
                                    }
                                }
                                if (material) Text(configuration.url, color = style.secondaryText, style = style.caption,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                else MiuixText(configuration.url, color = style.secondaryText, style = style.caption,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (material) {
                                MaterialSwitch(
                                    checked = selected,
                                    onCheckedChange = { onToggle(configuration.id, it) },
                                    thumbContent = {
                                        Icon(
                                            painterResource(if (selected) R.drawable.ic_material_check else R.drawable.ic_material_close),
                                            null,
                                            Modifier.size(SwitchDefaults.IconSize),
                                        )
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedIconColor = MaterialTheme.colorScheme.primary,
                                        uncheckedIconColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    ),
                                    modifier = Modifier.semantics { contentDescription = selectLabel },
                                )
                            } else {
                                MiuixSwitch(
                                    checked = selected,
                                    onCheckedChange = { onToggle(configuration.id, it) },
                                    modifier = Modifier.semantics { contentDescription = selectLabel },
                                )
                            }
                        }
                        if (configuration.description.isNotBlank()) {
                            if (material) {
                                Text(configuration.description, Modifier.fillMaxWidth().padding(top = 8.dp),
                                    color = style.secondaryText, style = style.body, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            } else {
                                MiuixText(configuration.description, Modifier.fillMaxWidth().padding(top = 8.dp),
                                    color = style.secondaryText, style = style.body, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Box(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp).height(0.5.dp)
                                .background(style.outline.copy(alpha = 0.5f)),
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (material) {
                                FilledTonalButton(
                                    onClick = { onEdit(configuration.id) },
                                    shapes = ButtonDefaults.shapes(),
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(painterResource(R.drawable.ic_config_edit), null, Modifier.size(18.dp))
                                        Text(editLabel)
                                    }
                                }
                                FilledTonalButton(
                                    onClick = { pendingDeletion = configuration.id },
                                    shapes = ButtonDefaults.shapes(),
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(painterResource(R.drawable.ic_config_delete), null, Modifier.size(18.dp))
                                        Text(deleteLabel)
                                    }
                                }
                            } else {
                                MiuixIconButton(
                                    onClick = { onEdit(configuration.id) },
                                    backgroundColor = MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
                                    minWidth = 76.dp,
                                    minHeight = 40.dp,
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Symbol(MiuixIcons.Symbol.Edit, null, Modifier.size(18.dp), tint = style.text)
                                        MiuixText(editLabel, color = style.text, style = style.caption)
                                    }
                                }
                                MiuixIconButton(
                                    onClick = { pendingDeletion = configuration.id },
                                    backgroundColor = MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
                                    minWidth = 76.dp,
                                    minHeight = 40.dp,
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Symbol(MiuixIcons.Symbol.Delete, null, Modifier.size(18.dp), tint = style.text)
                                        MiuixText(deleteLabel, color = style.text, style = style.caption)
                                    }
                                }
                            }
                        }
                    }
                }
                if (material) {
                    Surface(
                        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = LocalBackgroundCardAlpha.current),
                        content = content,
                    )
                } else {
                    MiuixCard(
                        Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp),
                        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = LocalBackgroundCardAlpha.current)),
                        content = { content() },
                    )
                }
            }
        }
    }
    configurations.items.firstOrNull { it.id == pendingDeletion }?.let { configuration ->
        val title = stringResource(R.string.config_delete)
        val message = stringResource(R.string.config_delete_message, configuration.name)
        val cancel = { pendingDeletion = null }
        val delete = { pendingDeletion = null; onDelete(configuration.id) }
        MeowraActionDialog(
            title, cancel, stringResource(R.string.config_delete), onConfirm = delete,
            dismissLabel = stringResource(R.string.config_cancel),
            destructive = true,
        ) {
            if (material) Text(message) else MiuixText(message, color = style.text)
        }
    }
}

@Composable
internal fun ConfigurationAddButton(onClick: () -> Unit, modifier: Modifier = Modifier, backdrop: Backdrop? = null) {
    val style = LocalMeowraStyle.current
    val label = stringResource(R.string.config_create)
    if (style.appearance == Appearance.Material) {
        FloatingActionButton(onClick, modifier.size(56.dp), shape = CircleShape) {
            Icon(painterResource(R.drawable.ic_config_add), label)
        }
    } else if (style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        GlassFloatingActionButton(onClick, modifier, backdrop = backdrop, size = 56.dp, shadow = Os4ControlShadow) {
            Symbol(MiuixIcons.Symbol.Add, label, Modifier.size(28.dp), tint = MiuixTheme.colorScheme.onPrimary)
        }
    } else {
        MiuixFloatingActionButton(onClick, modifier.size(56.dp), minWidth = 56.dp, minHeight = 56.dp) {
            Symbol(MiuixIcons.Symbol.Add, label, Modifier.size(28.dp), tint = MiuixTheme.colorScheme.onPrimary)
        }
    }
}

internal data class ConfigurationEditorFields(
    val name: TextFieldState,
    val description: TextFieldState,
    val url: TextFieldState,
    val weight: MutableIntState,
    val imageCount: MutableIntState,
    val configurations: List<ImageConfiguration>,
    val editingId: String?,
    val returnType: MutableState<ConfigurationReturnType>,
    val imageLinkKey: TextFieldState,
    val disableCache: MutableState<Boolean>,
) {
    val duplicateName: Boolean get() = isDuplicateConfigurationName(name.text.toString(), configurations, editingId)
    val urlValid: Boolean get() = normalizeConfigurationUrl(url.text.toString()) != null
    val canSave: Boolean get() = name.text.isNotBlank() && !duplicateName && urlValid
}

@Composable
internal fun ConfigurationEditor(fields: ConfigurationEditorFields, active: Boolean) {
    val (name, description, url) = fields
    val style = LocalMeowraStyle.current
    val appearance = style.appearance
    val json = fields.returnType.value == ConfigurationReturnType.Json
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        listOfNotNull(
            name to R.string.config_name,
            description to R.string.config_description,
            url to R.string.config_url,
            (fields.imageLinkKey to R.string.config_image_link_key).takeIf { json },
        ).forEach { (state, labelRes) ->
            val label = stringResource(labelRes)
            if (state === name) {
                EditorNameField(state, label, fields.duplicateName, active)
                return@forEach
            }
            val lines = if (state === description) TextFieldLineLimits.MultiLine(3, 6) else TextFieldLineLimits.SingleLine
            val keyboard = if (state === url) KeyboardOptions(keyboardType = KeyboardType.Uri) else KeyboardOptions.Default
            val invalidUrl = state === url && state.text.isNotBlank() && !fields.urlValid
            Column(Modifier.fillMaxWidth()) {
                if (appearance == Appearance.Material) {
                    OutlinedTextField(
                        state = state, modifier = Modifier.fillMaxWidth(), label = { Text(label) },
                        keyboardOptions = keyboard, lineLimits = lines, isError = invalidUrl,
                        supportingText = if (invalidUrl) { { Text(stringResource(R.string.config_url_invalid)) } } else null,
                    )
                } else {
                    if (appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        GlassTextField(
                            state, Modifier.fillMaxWidth(), colors = os4TextFieldColors(), label = label,
                            keyboardOptions = keyboard, lineLimits = lines,
                        )
                    } else {
                        MiuixTextField(state, Modifier.fillMaxWidth(), label = label, keyboardOptions = keyboard, lineLimits = lines)
                    }
                    if (invalidUrl) {
                        MiuixText(stringResource(R.string.config_url_invalid), color = MiuixTheme.colorScheme.error, style = style.caption)
                    }
                }
            }
        }
        SettingGroup {
            val count = if (json) 4 else 3
            SettingCombo(
                title = R.string.config_return_type,
                options = ConfigurationReturnType.entries.map {
                    stringResource(when (it) {
                        ConfigurationReturnType.Image -> R.string.config_return_type_image
                        ConfigurationReturnType.Json -> R.string.config_return_type_json
                    })
                },
                selected = fields.returnType.value.ordinal,
                index = 0,
                count = count,
                glassBackdrop = LocalActionDialogBackdrop.current,
                icon = MiuixIcons.Symbol.Document,
                enabled = active,
                onSelect = { fields.returnType.value = ConfigurationReturnType.entries[it] },
            )
            SettingRow(
                R.string.browser_settings_disable_cache, 1, count,
                icon = MiuixIcons.Symbol.AppData,
                summary = stringResource(R.string.config_disable_cache_summary),
                checked = fields.disableCache.value,
                enabled = active,
                onCheckedChange = { fields.disableCache.value = it },
            )
            SettingSlider(
                title = R.string.config_weight,
                summary = R.string.config_weight_summary,
                value = fields.weight.intValue,
                range = 1f..100f,
                enabled = active,
                onChange = { fields.weight.intValue = it },
                index = 2,
                count = count,
                iconRes = R.drawable.ic_config_weight,
                percent = false,
                snapToInteger = true,
            )
            if (json) {
                var editingCount by rememberSaveable { mutableStateOf(false) }
                SettingRow(
                    R.string.config_image_count, 3, count,
                    iconRes = R.drawable.ic_nav_gallery,
                    summary = stringResource(R.string.config_image_count_summary),
                    enabled = active,
                    onClick = { editingCount = true },
                    trailing = {
                        val value = fields.imageCount.intValue.toString()
                        if (appearance == Appearance.Material) Text(value, color = style.secondaryText)
                        else MiuixText(value, color = style.secondaryText, style = style.body)
                    },
                )
                if (editingCount) SettingValueDialog(
                    stringResource(R.string.config_image_count), fields.imageCount.intValue, 1..Int.MAX_VALUE,
                    stringResource(R.string.config_image_count_hint), onDismiss = { editingCount = false },
                ) {
                    fields.imageCount.intValue = it
                    editingCount = false
                }
            }
        }
    }
}
