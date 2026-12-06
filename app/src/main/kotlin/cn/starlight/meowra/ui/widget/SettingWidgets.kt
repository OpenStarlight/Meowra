package cn.starlight.meowra.ui.widget

import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Switch as MaterialSwitch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.*
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.DropdownArrowEndAction
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.TabRow as MiuixTabRow
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.TopAppBar as MiuixTopAppBar
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.AppSettings
import top.yukonga.miuix.kmp.icon.symbol.BottomSplitScreen1
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.DisplayBrightness
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Next
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.ThemeCategories
import top.yukonga.miuix.kmp.icon.symbol.Translate
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.runtime.NavChange
import top.yukonga.miuix.kmp.nav.transition.NavSettlePhase
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.nav.transition.navGraphicsTransition
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import top.yukonga.miuix.kmp.window.WindowListPopup
import top.yukonga.miuix.kmp.utils.PagerGestureNestedScrollConnection
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.pagerGestureOverride
import top.yukonga.miuix.kmp.utils.springAnimateToPage
import java.util.Locale
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun ThemeTabBar(
    labels: List<String>,
    selected: Int,
    backdrop: Backdrop?,
    scrolled: Boolean,
    hasArtwork: Boolean,
    pageGutter: Dp,
    onSelect: (Int) -> Unit,
) {
    val style = LocalMeowraStyle.current
    when {
        style.appearance == Appearance.Material -> PrimaryScrollableTabRow(
            selectedTabIndex = selected,
            modifier = Modifier.fillMaxWidth(),
            containerColor = if (hasArtwork) Color.Transparent else style.background,
            edgePadding = pageGutter,
        ) {
            labels.forEachIndexed { index, label ->
                Tab(selected = index == selected, onClick = { onSelect(index) }, text = { Text(label, maxLines = 1) })
            }
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            val scroll = rememberScrollState()
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            val textStyle = MiuixTheme.textStyles.subtitle
            val tabWidth = with(density) {
                val widest = labels.maxOf { measurer.measure(it, style = textStyle, maxLines = 1).size.width }
                maxOf(GlassTabRowDefaults.MinTabWidth, widest.toDp() + GlassTabRowDefaults.TabPaddingHorizontal * 2)
            }
            val gap = GlassTabRowDefaults.TabGap
            val viewport = scroll.viewportSize
            LaunchedEffect(selected, tabWidth, viewport) {
                if (viewport > 0) {
                    val center = with(density) { (pageGutter + (tabWidth + gap) * selected + tabWidth / 2).roundToPx() }
                    scroll.animateScrollTo((center - viewport / 2).coerceIn(0, scroll.maxValue), PagerNavigationSpringSpec)
                }
            }
            GlassTabRow(
                tabs = labels,
                selectedIndex = selected,
                onSelect = onSelect,
                backdrop = backdrop,
                modifier = Modifier.fillMaxWidth()
                    .horizontalScroll(scroll)
                    .width(tabWidth * labels.size + gap * (labels.size - 1) + pageGutter * 2)
                    .padding(horizontal = pageGutter, vertical = 4.dp),
                surfaceAlpha = if (scrolled) 1f else 0f,
                shadow = Os4TabShadow,
            )
        }
        else -> MiuixTabRow(tabs = labels, selectedTabIndex = selected, onTabSelected = onSelect)
    }
}

@Composable
internal fun SettingGroup(content: @Composable ColumnScope.() -> Unit) {
    if (LocalMeowraStyle.current.appearance == Appearance.Material) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
    } else {
        MiuixCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 18.dp,
            insideMargin = PaddingValues(0.dp),
            colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = LocalBackgroundCardAlpha.current)),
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
        val scheme = MaterialTheme.colorScheme
        val surface = lerp(scheme.surfaceContainerHigh, scheme.secondaryContainer, 0.26f).copy(alpha = LocalBackgroundCardAlpha.current)
        val colors = ListItemDefaults.segmentedColors(containerColor = surface, disabledContainerColor = surface)
        val supporting: @Composable (() -> Unit)? = summary?.let { value -> { Text(value) } }
        val headline: @Composable () -> Unit = { Text(title) }
        val row = modifier.fillMaxWidth().heightIn(min = if (leading == null) 56.dp else 72.dp)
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
                        MaterialSwitch(
                            checked = checked, onCheckedChange = null, enabled = enabled,
                            interactionSource = interactionSource,
                            thumbContent = if (enabled || checked) {
                                {
                                    Icon(
                                        painterResource(if (checked) R.drawable.ic_material_check else R.drawable.ic_material_close),
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize),
                                    )
                                }
                            } else null,
                            colors = SwitchDefaults.colors(
                                checkedIconColor = scheme.primary,
                                uncheckedIconColor = scheme.surfaceContainerHighest,
                            ),
                        )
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
                    MiuixSwitch(checked, onCheckedChange, enabled = enabled)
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
            Modifier.size(36.dp).background(scheme.tertiaryContainer.copy(alpha = if (enabled) 1f else 0.5f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            content(Modifier.size(20.dp), scheme.onTertiaryContainer.copy(alpha = if (enabled) 1f else 0.65f))
        }
    } else {
        content(Modifier.padding(end = 8.dp).size(22.dp), style.text.copy(alpha = if (enabled) 1f else 0.45f))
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
                            shapes = MenuDefaults.groupShape(index = 0, count = 1),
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
            MiuixTheme(colors = colors.copy(onSurfaceVariantActions = colors.onSurfaceVariantSummary)) {
                GlassDropdownPreference(
                    onSelectedIndexChange = select, items = options, selectedIndex = selected,
                    title = stringResource(title), backdrop = glassBackdrop, enabled = enabled, summary = summary,
                    startAction = startAction, visuals = GlassPopupDefaults.visuals(shadow = Os4ControlShadow),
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
                    val tint = if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSecondaryVariant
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
                ListPopupColumn {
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
                if (material) {
                    OutlinedTextField(
                        state = input,
                        modifier = Modifier.weight(1f),
                        label = { Text(label) },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        isError = argb == null,
                    )
                } else if (style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    GlassTextField(
                        input, Modifier.weight(1f), colors = os4TextFieldColors(), label = label,
                        lineLimits = TextFieldLineLimits.SingleLine,
                    )
                } else {
                    MiuixTextField(
                        state = input,
                        modifier = Modifier.weight(1f),
                        label = label,
                        lineLimits = TextFieldLineLimits.SingleLine,
                    )
                }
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
