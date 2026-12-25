package cn.starlight.meowra.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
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
import cn.starlight.meowra.ui.widget.EditorNameField
import cn.starlight.meowra.ui.widget.LocalActionDialogBackdrop
import cn.starlight.meowra.ui.widget.MeowraActionDialog
import cn.starlight.meowra.ui.widget.MeowraSwitch
import cn.starlight.meowra.ui.widget.MeowraTextField
import cn.starlight.meowra.ui.widget.SettingCombo
import cn.starlight.meowra.ui.widget.SettingGroup
import cn.starlight.meowra.ui.widget.SettingRow
import cn.starlight.meowra.ui.widget.SettingSlider
import cn.starlight.meowra.ui.widget.SettingValueDialog
import cn.starlight.meowra.ui.widget.postcardBorder
import cn.starlight.meowra.util.isDuplicateConfigurationName
import cn.starlight.meowra.util.normalizeConfigurationUrl
import java.util.Locale
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppData
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ConfigurationList(
    configurations: ConfigurationState,
    state: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier,
    searchQuery: String,
    onToggle: (String, Boolean) -> Unit,
    onEdit: (String?) -> Unit,
    onDelete: (String) -> Unit,
) {
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    var pendingDeletion by rememberSaveable { mutableStateOf<String?>(null) }
    val journal = style.postcard
    val totalWeight = if (journal != null || configurations.enabled.size >= 2) configurations.totalWeight else 0L
    val density = LocalDensity.current
    val stripHeight = 42.dp * density.fontScale.coerceAtLeast(1f)
    val ticket = if (journal != null) remember(density) {
        with(density) {
            val seam = stripHeight.toPx()
            val radius = 18.dp.toPx()
            val hole = 7.dp.toPx()
            GenericShape { size, _ ->
                val w = size.width
                val h = size.height
                moveTo(radius, 0f)
                lineTo(w - radius, 0f)
                quadraticTo(w, 0f, w, radius)
                arcTo(Rect(Offset(w, seam), hole), -90f, -180f, false)
                lineTo(w, h - radius)
                quadraticTo(w, h, w - radius, h)
                lineTo(radius, h)
                quadraticTo(0f, h, 0f, h - radius)
                arcTo(Rect(Offset(0f, seam), hole), 90f, -180f, false)
                lineTo(0f, radius)
                quadraticTo(0f, 0f, radius, 0f)
                close()
            }
        }
    } else null
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val items = remember(configurations.items, searchQuery) {
        if (searchQuery.isEmpty()) configurations.items
        else configurations.items.filter {
            it.name.contains(searchQuery, ignoreCase = true) || it.url.contains(searchQuery, ignoreCase = true)
        }
    }
    val badgeShape = RoundedCornerShape(6.dp)
    val badge = Modifier.postcardBorder(badgeShape)
        .background(journal?.launchCard ?: style.primary.copy(alpha = 0.14f), badgeShape)
        .padding(horizontal = 6.dp, vertical = 2.dp)
    val badgeStyle = style.caption.copy(color = style.primary, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold)
    LazyColumn(modifier, state, contentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (items.isEmpty()) item {
            Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                if (journal != null && searchQuery.isEmpty()) PostcardEmpty(journal, albums = false) { onEdit(null) }
                else BasicText(stringResource(if (searchQuery.isEmpty()) R.string.config_empty else R.string.search_no_results),
                    style = style.body.copy(color = style.secondaryText))
            }
        }
        items(items, key = { it.id }) { configuration ->
            val selected = configuration.id in configurations.enabledIds
            val selectLabel = stringResource(if (selected) R.string.config_selected else R.string.config_select)
            val type = stringResource(if (configuration.returnType == ConfigurationReturnType.Json)
                R.string.config_return_type_json else R.string.config_return_type_image)
            val probability = if (selected && totalWeight > 0) {
                val product = configuration.weight * 100L
                if (product * 10 < totalWeight) {
                    stringResource(R.string.config_probability_below_minimum)
                } else {
                    val percent = remember(product, totalWeight, locale) {
                        String.format(locale, if (product % totalWeight == 0L) "%.0f" else "%.1f", product.toDouble() / totalWeight)
                    }
                    stringResource(R.string.config_probability, percent)
                }
            } else null
            var previousProbability by remember { mutableStateOf<String?>(null) }
            if (probability != null) SideEffect(probability) { previousProbability = probability }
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
                                if (journal == null) BasicText(type, badge, style = badgeStyle, maxLines = 1)
                                AnimatedVisibility(probability != null, enter = fadeIn(), exit = fadeOut()) {
                                    BasicText(probability ?: previousProbability.orEmpty(), badge, style = badgeStyle, maxLines = 1)
                                }
                            }
                            if (material) Text(configuration.url, color = style.secondaryText, style = style.caption,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            else MiuixText(configuration.url, color = style.secondaryText, style = style.caption,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        MeowraSwitch(
                            selected, { onToggle(configuration.id, it) },
                            modifier = Modifier.semantics { contentDescription = selectLabel },
                        )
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
                                shapes = ButtonDefaults.shapes(), border = style.postcard?.border,
                                contentPadding = PaddingValues(horizontal = 12.dp),
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(painterResource(R.drawable.ic_config_edit), null, Modifier.size(18.dp))
                                    Text(editLabel)
                                }
                            }
                            FilledTonalButton(
                                onClick = { pendingDeletion = configuration.id },
                                shapes = ButtonDefaults.shapes(), border = style.postcard?.border,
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
                                modifier = Modifier.postcardBorder(), minWidth = 76.dp,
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
                                modifier = Modifier.postcardBorder(), minWidth = 76.dp,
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
            if (journal != null && ticket != null) {
                Column(Modifier.fillMaxWidth().clip(ticket)
                    .background(journal.paper.copy(alpha = LocalBackgroundCardAlpha.current))
                    .border(journal.border, ticket)) {
                    Row(
                        Modifier.fillMaxWidth().height(stripHeight)
                            .background(if (selected) journal.photoCard else journal.deviceCard)
                            .drawWithCache {
                                val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                                onDrawBehind {
                                    drawLine(journal.accent.copy(alpha = 0.48f), Offset(0f, size.height),
                                        Offset(size.width, size.height), 1.dp.toPx(), pathEffect = dash)
                                }
                            }.padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            type,
                            Modifier.background(if (selected) journal.action else journal.paper,
                                RoundedCornerShape(5.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                            color = if (selected) journal.onAction else journal.secondaryInk,
                            style = style.caption, fontWeight = FontWeight.Bold, maxLines = 1,
                        )
                        Spacer(Modifier.weight(1f).height(12.dp).drawBehind {
                            val step = size.width / 20
                            val fill = if (journal.dark) journal.action else lerp(journal.action, journal.accent, 0.30f)
                            repeat(20) { i ->
                                val start = Offset(i * step, 0f)
                                drawRect(journal.paper, start, Size(step * 0.64f, size.height))
                                val fraction = (configuration.weight / 5f - i).coerceIn(0f, 1f)
                                if (fraction > 0f) drawRect(fill, start, Size(step * 0.64f * fraction, size.height))
                            }
                        })
                        Text(stringResource(R.string.postcard_weight, configuration.weight),
                            color = journal.ink, style = style.caption, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    content()
                }
            } else if (material) {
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
    pendingDeletion?.let { id -> configurations.items.firstOrNull { it.id == id } }?.let { configuration ->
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
            MeowraTextField(
                state, label, keyboardOptions = keyboard, lineLimits = lines, isError = invalidUrl,
                supportingText = if (invalidUrl) stringResource(R.string.config_url_invalid) else null,
            )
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
                enabled = true, active = active,
                onChange = { if (active) fields.weight.intValue = it },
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
