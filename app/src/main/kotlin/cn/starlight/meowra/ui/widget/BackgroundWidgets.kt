package cn.starlight.meowra.ui.widget

import android.os.Build

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.BackgroundSettings
import cn.starlight.meowra.ui.LocalBackgroundCardAlpha
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.util.backgroundPicture
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Slider as MiuixSlider
import top.yukonga.miuix.kmp.basic.SliderDefaults as MiuixSliderDefaults
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun BackgroundArtwork(image: android.graphics.Bitmap?, settings: BackgroundSettings, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize()) {
        if (image != null) {
            Box(Modifier.fillMaxSize().blur((settings.blur * 0.4f).dp).background(LocalMeowraStyle.current.background)
                .backgroundPicture(image) { settings.crop })
        }
        if (settings.scrim != 0) {
            val color = if (settings.scrim < 0) Color.Black else Color.White
            Box(Modifier.fillMaxSize().background(color.copy(alpha = kotlin.math.abs(settings.scrim) / 100f)))
        }
    }
}

@Composable
internal fun SettingSlider(
    title: Int,
    summary: Int?,
    value: Int,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onChange: (Int) -> Unit,
    endpoints: Pair<Int, Int>? = null,
    index: Int,
    count: Int = 3,
    miuixKeyPoints: List<Float>? = null,
    @DrawableRes iconRes: Int? = null,
    percent: Boolean = true,
    snapToInteger: Boolean = false,
) {
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    var draft by remember(value) { mutableFloatStateOf(value.toFloat()) }
    var showValueDialog by remember { mutableStateOf(false) }
    val label = stringResource(title)
    val description = summary?.let { stringResource(it) }
    val valueLabel = if (percent) stringResource(R.string.setting_slider_value, draft.roundToInt()) else draft.roundToInt().toString()
    val summaryColor = if (material) style.secondaryText else MiuixTheme.colorScheme.onSurfaceVariantSummary
    val slider = Modifier.fillMaxWidth().semantics { contentDescription = label }
    val content: @Composable () -> Unit = {
        Column {
            Row(
                modifier = Modifier.clickable(enabled = enabled, role = Role.Button) { showValueDialog = true },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (material) 12.dp else 0.dp),
            ) {
                if (iconRes != null) SettingIcon(enabled = enabled, iconRes = iconRes)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            if (material) {
                                Text(label, style = MaterialTheme.typography.titleMedium)
                                if (description != null) Text(description, style = style.caption, color = summaryColor)
                            } else {
                                MiuixText(label, style = style.body, color = style.text)
                                if (description != null) MiuixText(description, style = style.caption, color = summaryColor)
                            }
                        }
                        val valueModifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp)
                        if (material) Text(valueLabel, modifier = valueModifier, style = MaterialTheme.typography.titleSmall, color = summaryColor)
                        else MiuixText(valueLabel, modifier = valueModifier, style = style.body, color = summaryColor)
                    }
                }
            }
            if (material) {
                val interaction = remember { MutableInteractionSource() }
                val state = remember(range) { SliderState(draft, trackRange = range) }
                state.value = draft
                Slider(
                    state = state,
                    onValueChange = { draft = if (snapToInteger) it.roundToInt().toFloat() else it },
                    modifier = slider, enabled = enabled,
                    onValueChangeFinished = { onChange(draft.roundToInt()) }, interactionSource = interaction,
                    thumb = { SliderDefaults.Thumb(interaction, isVertical = false, enabled = enabled, thumbSize = DpSize(8.dp, 28.dp)) },
                    track = {
                        SliderDefaults.Track(
                            sliderState = it, trackCornerSize = 10.dp, modifier = Modifier.height(20.dp), enabled = enabled,
                            drawStopIndicator = null, thumbTrackGapSize = 4.dp,
                        )
                    },
                )
            } else {
                MiuixSlider(
                    draft, { draft = if (snapToInteger) it.roundToInt().toFloat() else it },
                    slider.padding(top = 8.dp), enabled = enabled, valueRange = range,
                    onValueChangeFinished = { onChange(draft.roundToInt()) }, keyPoints = miuixKeyPoints,
                    showKeyPoints = miuixKeyPoints != null,
                    hapticEffect = if (miuixKeyPoints == null) MiuixSliderDefaults.DefaultHapticEffect else MiuixSliderDefaults.SliderHapticEffect.Step,
                )
            }
            if (endpoints != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf(endpoints.first, endpoints.second).forEach {
                        val text = stringResource(it)
                        if (material) Text(text, style = style.caption, color = style.secondaryText)
                        else MiuixText(text, style = style.caption, color = style.secondaryText)
                    }
                }
            }
        }
    }
    if (showValueDialog) {
        val bounds = range.start.roundToInt()..range.endInclusive.roundToInt()
        SettingValueDialog(
            label, draft.roundToInt(), bounds, stringResource(R.string.setting_value_dialog_range, bounds.first, bounds.last),
            onDismiss = { showValueDialog = false },
        ) {
            draft = it.toFloat()
            onChange(it)
            showValueDialog = false
        }
    }
    if (material) {
        val shapes = ListItemDefaults.segmentedShapes(index, count, ListItemDefaults.shapes(shape = RoundedCornerShape(6.dp)))
        SegmentedListItem(
            shapes = shapes, modifier = Modifier.fillMaxWidth(),
            colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = LocalBackgroundCardAlpha.current)),
            content = content,
        )
    } else Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) { content() }
}

@Composable
internal fun SettingValueDialog(
    label: String, value: Int, range: IntRange, rangeHint: String, onDismiss: () -> Unit, onApply: (Int) -> Unit,
) {
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    val summaryColor = if (material) style.secondaryText else MiuixTheme.colorScheme.onSurfaceVariantSummary
    val input = rememberTextFieldState(initialText = value.toString())
    val inputValue = input.text.toString().toIntOrNull()
    val inputValid = inputValue != null && inputValue in range
    val keyboard = KeyboardOptions(keyboardType = if (range.first < 0) KeyboardType.Text else KeyboardType.Number)
    val dialogTitle = stringResource(R.string.setting_value_dialog_title, label)
    val applyLabel = stringResource(R.string.palette_apply)
    MeowraActionDialog(
        title = dialogTitle, onDismiss = onDismiss, confirmLabel = applyLabel,
        canConfirm = inputValid, onConfirm = { if (inputValid) onApply(inputValue) },
    ) {
        if (material) {
            OutlinedTextField(
                state = input, modifier = Modifier.fillMaxWidth(), label = { Text(label) },
                keyboardOptions = keyboard, lineLimits = TextFieldLineLimits.SingleLine, isError = !inputValid,
                supportingText = { Text(rangeHint) },
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    GlassTextField(
                        input, Modifier.fillMaxWidth(), colors = os4TextFieldColors(), label = label,
                        keyboardOptions = keyboard, lineLimits = TextFieldLineLimits.SingleLine,
                    )
                } else {
                    MiuixTextField(input, Modifier.fillMaxWidth(), label = label, keyboardOptions = keyboard, lineLimits = TextFieldLineLimits.SingleLine)
                }
                MiuixText(rangeHint, style = style.caption, color = if (inputValid) summaryColor else MiuixTheme.colorScheme.error)
            }
        }
    }
}
