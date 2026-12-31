package cn.starlight.meowra.ui.widget

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.core.graphics.ColorUtils
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.*
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.DropdownArrowEndAction
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.TabRow as MiuixTabRow
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.window.WindowListPopup

@Composable
internal fun ThemeTabBar(
    labels: List<String>,
    selected: Int,
    disabledIndex: Int?,
    backdrop: Backdrop?,
    scrolled: Boolean,
    transparentContainer: Boolean,
    pageGutter: Dp,
    onSelect: (Int) -> Unit,
) {
    val style = LocalMeowraStyle.current
    when {
        style.appearance == Appearance.Material -> PrimaryScrollableTabRow(
            selectedTabIndex = selected,
            modifier = Modifier.fillMaxWidth(),
            containerColor = if (transparentContainer) Color.Transparent else style.background,
            edgePadding = pageGutter,
        ) {
            labels.forEachIndexed { index, label ->
                Tab(
                    selected = index == selected, enabled = index != disabledIndex, onClick = { onSelect(index) },
                    text = {
                        Text(label, maxLines = 1, color = if (index == disabledIndex) style.text.copy(alpha = 0.38f) else Color.Unspecified)
                    },
                )
            }
        }
        else -> {
            val glass = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            val scroll = rememberScrollState()
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            val textStyle = MiuixTheme.textStyles.subtitle
            val tabWidth = with(density) {
                val widest = remember(measurer, labels, textStyle) {
                    labels.maxOf { measurer.measure(it, style = textStyle, maxLines = 1).size.width }
                }
                if (glass) maxOf(GlassTabRowDefaults.MinTabWidth, widest.toDp() + GlassTabRowDefaults.TabPaddingHorizontal * 2)
                else maxOf(TabRowDefaults.TabRowMinWidth, widest.toDp() + 24.dp)
            }
            val gap = if (glass) GlassTabRowDefaults.TabGap else 9.dp
            val inset = if (glass) pageGutter else 0.dp
            val viewport = scroll.viewportSize
            LaunchedEffect(selected, tabWidth, viewport, inset) {
                if (viewport > 0) {
                    val center = with(density) { (inset + (tabWidth + gap) * selected + tabWidth / 2).roundToPx() }
                    scroll.animateScrollTo((center - viewport / 2).coerceIn(0, scroll.maxValue), PagerNavigationSpringSpec)
                }
            }
            Box(
                Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = inset, vertical = if (glass) 4.dp else 0.dp)
                    .width(tabWidth * labels.size + gap * (labels.size - 1)),
            ) {
                // Miuix 没有逐项禁用参数，保留原生外观，单独提供操作和无障碍状态
                val tabs = if (disabledIndex == null) labels else labels.mapIndexed { i, label -> if (i == disabledIndex) "" else label }
                val modifier = if (disabledIndex == null) Modifier else Modifier.clearAndSetSemantics {}.focusProperties { canFocus = false }
                if (glass) {
                    GlassTabRow(
                        tabs = tabs, selectedIndex = selected, onSelect = onSelect, backdrop = backdrop,
                        modifier = modifier, surfaceAlpha = if (scrolled) 1f else 0f, shadow = Os4TabShadow,
                        colors = style.postcard?.let {
                            GlassTabRowDefaults.primaryColors(it.action).copy(selectedContentColor = it.onAction)
                        } ?: GlassTabRowDefaults.primaryColors(),
                    )
                } else {
                    MiuixTabRow(
                        tabs, selected, onSelect, modifier, itemSpacing = gap,
                        colors = style.postcard?.let {
                            TabRowDefaults.tabRowColors(selectedBackgroundColor = it.action, selectedContentColor = it.onAction)
                        } ?: TabRowDefaults.tabRowColors(),
                    )
                }
                if (disabledIndex != null) {
                    Row(Modifier.matchParentSize().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        labels.forEachIndexed { index, label ->
                            Box(
                                Modifier.weight(1f).fillMaxHeight()
                                    .clip(if (glass) CircleShape else RoundedCornerShape(TabRowDefaults.TabRowCornerRadius))
                                    .selectable(selected = index == selected, enabled = index != disabledIndex, role = Role.Tab) {
                                        onSelect(index)
                                    }.semantics { if (index != disabledIndex) contentDescription = label },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (index == disabledIndex) {
                                    MiuixText(label, color = style.text.copy(alpha = 0.38f), style = MiuixTheme.textStyles.body2, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MeowraStyle.settingContainerColor(): Color {
    val surface = if (appearance == Appearance.Material) {
        val scheme = MaterialTheme.colorScheme
        lerp(scheme.surfaceContainerHigh, scheme.secondaryContainer, 0.26f)
    } else MiuixTheme.colorScheme.surfaceContainer
    return surface.copy(alpha = LocalBackgroundCardAlpha.current)
}

@Composable
internal fun <T> SettingGrid(
    items: List<T>,
    onClick: ((T) -> Unit)? = null,
    content: @Composable (item: T, diagonal: Boolean) -> Unit,
) {
    val style = LocalMeowraStyle.current
    val colors = style.postcard
    val panel = colors?.photoCard ?: style.settingContainerColor()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 280.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) 1 else 2
        val rows = remember(items, columns) { items.chunked(columns) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            rows.forEachIndexed { row, cells ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    cells.forEachIndexed { column, item ->
                        val diagonal = (row + column) % 2 == 0
                        val paper = if (diagonal) panel else colors?.launchCard ?: panel
                        val shape = RoundedCornerShape(
                            topStart = if (row == 0 && column == 0) 20.dp else 6.dp,
                            topEnd = if (row == 0 && column == cells.lastIndex) 20.dp else 6.dp,
                            bottomEnd = if (row == rows.lastIndex && column == cells.lastIndex) 20.dp else 6.dp,
                            bottomStart = if (row == rows.lastIndex && column == 0) 20.dp else 6.dp,
                        )
                        val action = if (onClick == null) Modifier.semantics(mergeDescendants = true) {}
                        else Modifier.clickable(role = Role.Button) { onClick(item) }
                        Column(
                            Modifier.weight(1f).fillMaxHeight().clip(shape).background(paper)
                                .postcardBorder(shape).then(action).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) { content(item, diagonal) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingGroup(content: @Composable ColumnScope.() -> Unit) {
    val style = LocalMeowraStyle.current
    if (style.appearance == Appearance.Material) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
    } else {
        MiuixCard(
            modifier = Modifier.fillMaxWidth().postcardBorder(18.dp),
            cornerRadius = 18.dp,
            insideMargin = PaddingValues(0.dp),
            colors = CardDefaults.defaultColors(color = style.settingContainerColor()),
            content = content,
        )
    }
}

@Composable
internal fun SettingRow(
    title: Int,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    icon: VariableSymbol? = null,
    summary: String? = null,
    checked: Boolean? = null,
    enabled: Boolean = true,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    @DrawableRes iconRes: Int? = null,
    leadingContent: @Composable (() -> Unit)? = null,
) = SettingRow(
    stringResource(title), index, count, modifier, icon, summary, checked, enabled, onCheckedChange, onClick, trailing, iconRes, leadingContent,
)

@Composable
internal fun SettingRow(
    title: String,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    icon: VariableSymbol? = null,
    summary: String? = null,
    checked: Boolean? = null,
    enabled: Boolean = true,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    @DrawableRes iconRes: Int? = null,
    leadingContent: @Composable (() -> Unit)? = null,
) {
    val style = LocalMeowraStyle.current
    val leading: @Composable (() -> Unit)? = leadingContent ?: if (icon != null || iconRes != null) {
        { SettingIcon(icon, enabled, iconRes) }
    } else null
    if (style.appearance == Appearance.Material) {
        val shapes = ListItemDefaults.segmentedShapes(index, count, ListItemDefaults.shapes(shape = RoundedCornerShape(6.dp)))
        val surface = style.settingContainerColor()
        val colors = ListItemDefaults.segmentedColors(containerColor = surface, disabledContainerColor = surface)
        val supporting: @Composable (() -> Unit)? = summary?.let { value -> { Text(value) } }
        val headline: @Composable () -> Unit = { Text(title) }
        val row = modifier.postcardBorder(shapes.shape)
            .fillMaxWidth().heightIn(min = if (leading == null) 56.dp else 72.dp)
        when {
            checked != null && onCheckedChange != null -> {
                val interactionSource = remember { MutableInteractionSource() }
                val haptics = LocalHapticFeedback.current
                SegmentedListItem(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onCheckedChange(!checked)
                    },
                    shapes = shapes,
                    modifier = row.semantics {
                        role = Role.Switch
                        toggleableState = ToggleableState(checked)
                    },
                    enabled = enabled,
                    verticalAlignment = Alignment.CenterVertically,
                    supportingContent = supporting,
                    leadingContent = leading,
                    colors = colors,
                    interactionSource = interactionSource,
                    trailingContent = {
                        MeowraSwitch(checked, null, enabled = enabled, interactionSource = interactionSource)
                    },
                    content = headline,
                )
            }
            onClick != null -> SegmentedListItem(
                onClick, shapes, row, enabled = enabled, leadingContent = leading, colors = colors,
                supportingContent = supporting, trailingContent = trailing,
                verticalAlignment = Alignment.CenterVertically, content = headline,
            )
            else -> SegmentedListItem(
                shapes, row, enabled = enabled, supportingContent = supporting, leadingContent = leading, colors = colors,
                trailingContent = trailing, verticalAlignment = Alignment.CenterVertically, content = headline,
            )
        }
    } else {
        BasicComponent(
            modifier = modifier,
            title = title,
            summary = summary,
            startAction = leading,
            enabled = enabled,
            onClick = if (checked != null && onCheckedChange != null) {
                { onCheckedChange(!checked) }
            } else onClick,
            role = if (checked != null) Role.Switch else if (onClick != null) Role.Button else null,
            endActions = {
                if (checked != null && onCheckedChange != null) {
                    MeowraSwitch(checked, onCheckedChange, enabled = enabled)
                } else trailing?.invoke()
            },
        )
    }
}

@Composable
internal fun SettingIcon(icon: VariableSymbol? = null, enabled: Boolean, @DrawableRes iconRes: Int? = null) {
    val style = LocalMeowraStyle.current
    val content: @Composable (Modifier, Color) -> Unit = { modifier, tint ->
        if (iconRes != null) Icon(painterResource(iconRes), null, modifier, tint = tint)
        else if (icon != null) Symbol(icon, null, modifier, tint = tint)
    }
    if (style.appearance == Appearance.Material) {
        val scheme = MaterialTheme.colorScheme
        Box(
            Modifier.size(36.dp).postcardBorder(RoundedCornerShape(12.dp))
                .background(scheme.tertiaryContainer.copy(alpha = if (enabled) 1f else 0.5f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            content(Modifier.size(20.dp), scheme.onTertiaryContainer.copy(alpha = if (enabled) 1f else 0.65f))
        }
    } else {
        content(Modifier.padding(end = 8.dp).size(22.dp), (style.postcard?.accent ?: style.text).copy(alpha = if (enabled) 1f else 0.45f))
    }
}

@Composable
internal fun SettingCombo(
    title: Int,
    options: List<String>,
    selected: Int,
    index: Int,
    count: Int,
    glassBackdrop: Backdrop?,
    icon: VariableSymbol? = null,
    enabled: Boolean = true,
    summary: String? = null,
    @DrawableRes iconRes: Int? = null,
    onSelect: (Int) -> Unit,
) {
    val style = LocalMeowraStyle.current
    val startAction: @Composable (() -> Unit)? = if (icon != null || iconRes != null) {
        { SettingIcon(icon, enabled, iconRes) }
    } else null
    var expanded by remember { mutableStateOf(false) }
    val selectedValue = options.getOrNull(selected).orEmpty()
    val select: (Int) -> Unit = {
        expanded = false
        onSelect(it)
    }
    when {
        style.appearance == Appearance.Material -> {
            val colors = MaterialTheme.colorScheme
            val haptics = LocalHapticFeedback.current
            var tap by remember { mutableStateOf<IntOffset?>(null) }
            var anchor by remember { mutableStateOf(IntOffset.Zero) }
            var center by remember { mutableStateOf(IntOffset.Zero) }
            Box(
                Modifier.onSizeChanged { center = IntOffset(it.width / 2, it.height / 2) }
                    .onPreviewKeyEvent {
                        tap = null
                        false
                    }
                    .pointerInput(enabled) {
                        if (enabled) awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            tap = down.position.round()
                        }
                    },
            ) {
                SettingRow(
                    title, index, count,
                    modifier = Modifier.semantics { role = Role.DropdownList },
                    icon = icon,
                    iconRes = iconRes,
                    enabled = enabled,
                    summary = summary,
                    onClick = {
                        anchor = tap ?: center
                        tap = null
                        haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        expanded = true
                    },
                    trailing = {
                        Text(
                            selectedValue, Modifier.widthIn(max = 124.dp),
                            color = if (enabled) colors.primary else style.secondaryText,
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
                Box(
                    Modifier.layout { measurable, _ ->
                        val popupAnchor = measurable.measure(Constraints.fixed(0, 0))
                        layout(0, 0) { popupAnchor.place(anchor.x, anchor.y) }
                    },
                ) {
                    DropdownMenuPopup(expanded && enabled, { expanded = false }) {
                        DropdownMenuGroup(
                            shapes = MenuDefaults.groupShape(index = 0, count = 1), border = style.postcard?.border,
                            modifier = Modifier.heightIn(max = 336.dp).verticalScroll(rememberScrollState()),
                        ) {
                            options.forEachIndexed { optionIndex, label ->
                                SelectableDropdownMenuItem(
                                    selected = optionIndex == selected,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                        select(optionIndex)
                                    },
                                    text = { Text(label) },
                                    shapes = MenuDefaults.itemShape(index = optionIndex, count = options.size),
                                    selectedLeadingIcon = {
                                        Icon(
                                            painterResource(R.drawable.ic_material_check), null,
                                            Modifier.size(MenuDefaults.LeadingIconSize),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            val colors = MiuixTheme.colorScheme
            MiuixTheme(colors = colors.copy(onSurfaceVariantActions = style.postcard?.accent ?: colors.onSurfaceVariantSummary)) {
                GlassDropdownPreference(
                    onSelectedIndexChange = select, items = options, selectedIndex = selected,
                    title = stringResource(title), backdrop = glassBackdrop, enabled = enabled, summary = summary,
                    startAction = startAction, visuals = meowraPopupVisuals(),
                )
            }
        }
        else -> Box(Modifier.fillMaxWidth()) {
            BasicComponent(
                title = stringResource(title),
                summary = summary,
                startAction = startAction,
                enabled = enabled,
                role = Role.DropdownList,
                holdDownState = expanded,
                onClick = { expanded = !expanded },
                endActions = {
                    val colors = MiuixTheme.colorScheme
                    val tint = if (enabled) style.postcard?.accent ?: colors.onSurfaceVariantSummary else colors.disabledOnSecondaryVariant
                    MiuixText(
                        selectedValue, Modifier.padding(end = 8.dp).weight(1f, fill = false).widthIn(max = 124.dp),
                        color = tint, style = style.caption, textAlign = TextAlign.End, maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    DropdownArrowEndAction(tint)
                },
            )
            WindowListPopup(
                show = expanded && enabled, onDismissRequest = { expanded = false },
                alignment = PopupPositionProvider.Align.End, enableWindowDim = true, maxHeight = 336.dp,
            ) {
                MeowraListPopupColumn {
                    options.forEachIndexed { optionIndex, label ->
                        DropdownImpl(label, options.size, optionIndex == selected, optionIndex, onSelectedIndexChange = select)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CustomColorDialog(color: Int, onDismiss: () -> Unit, onApply: (Int) -> Unit) {
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    var format by rememberSaveable { mutableStateOf(ColorInputFormat.Hex) }
    var lastValidColor by rememberSaveable { mutableIntStateOf(color) }
    val input = rememberTextFieldState(
        initialText = color.toColorHex(),
        onTextChanged = { format.parse(it.toString())?.let { parsed -> lastValidColor = parsed } },
    )
    val text = input.text
    val argb = remember(format, text) { format.parse(text.toString()) }
    val applyColor: () -> Unit = { if (argb != null) onApply(argb) }
    val title = stringResource(R.string.palette_custom)
    val applyLabel = stringResource(R.string.palette_apply)
    val colorField: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingCombo(
                R.string.palette_input_format, ColorInputFormat.entries.map { stringResource(it.label) },
                format.ordinal, 0, 1, glassBackdrop = null,
            ) { index ->
                val option = ColorInputFormat.entries[index]
                if (option != format) {
                    val currentColor = format.parse(input.text.toString()) ?: lastValidColor
                    format = option
                    input.setTextAndPlaceCursorAtEnd(option.format(currentColor))
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val label = stringResource(format.label)
                MeowraTextField(input, label, Modifier.weight(1f), isError = argb == null)
                Box(
                    Modifier.size(38.dp).background(argb?.let { Color(it) } ?: style.surface, CircleShape)
                        .border(1.dp, style.outline, CircleShape),
                )
            }
            if (material) {
                Text(stringResource(format.hint), style = style.caption, color = style.secondaryText)
            } else {
                MiuixText(stringResource(format.hint), style = style.caption, color = style.secondaryText)
            }
        }
    }
    MeowraActionDialog(title, onDismiss, applyLabel, canConfirm = argb != null, onConfirm = applyColor, content = colorField)
}

internal fun Int.toColorHex() = "#${(this and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')}"

private enum class ColorInputFormat(val label: Int, val hint: Int) {
    Hex(R.string.palette_hex, R.string.palette_hex_hint),
    Rgb(R.string.palette_rgb, R.string.palette_rgb_hint),
    Hsl(R.string.palette_hsl, R.string.palette_hsl_hint);

    fun parse(input: String): Int? {
        val value = input.trim()
        if (this == Hex) {
            val hex = value.removePrefix("#")
            if (hex.length != 3 && hex.length != 6) return null
            if (!hex.all { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }) return null
            val expanded = if (hex.length == 3) hex.map { "$it$it" }.joinToString("") else hex
            return expanded.toInt(16) or 0xFF000000.toInt()
        }

        val prefix = if (this == Rgb) "rgb(" else "hsl("
        val components = if (value.startsWith(prefix, ignoreCase = true) && value.endsWith(")")) {
            value.substring(prefix.length, value.lastIndex)
        } else {
            value
        }.split(',', '，').map { it.trim() }
        if (components.size != 3) return null
        if (this == Rgb) {
            val (red, green, blue) = components.map {
                it.toIntOrNull()?.takeIf { channel -> channel in 0..255 } ?: return null
            }
            return android.graphics.Color.rgb(red, green, blue)
        }

        val hue = components[0].removeSuffix("°").toFloatOrNull()?.takeIf { it in 0f..360f } ?: return null
        val saturation = components[1].removeSuffix("%").toFloatOrNull()?.takeIf { it in 0f..100f } ?: return null
        val lightness = components[2].removeSuffix("%").toFloatOrNull()?.takeIf { it in 0f..100f } ?: return null
        return ColorUtils.HSLToColor(floatArrayOf(hue % 360f, saturation / 100f, lightness / 100f))
    }

    fun format(color: Int): String = when (this) {
        Hex -> color.toColorHex()
        Rgb -> "${android.graphics.Color.red(color)}, ${android.graphics.Color.green(color)}, ${android.graphics.Color.blue(color)}"
        Hsl -> {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(color, hsl)
            String.format(Locale.ROOT, "%.2f, %.2f%%, %.2f%%", hsl[0], hsl[1] * 100f, hsl[2] * 100f)
        }
    }
}
