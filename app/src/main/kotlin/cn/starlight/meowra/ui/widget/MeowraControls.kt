package cn.starlight.meowra.ui.widget

import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults as MaterialTextFieldDefaults
import androidx.compose.material3.TextFieldLabelScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalBackgroundCardAlpha
import cn.starlight.meowra.ui.LocalMeowraStyle
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.SwitchDefaults as MiuixSwitchDefaults
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults
import top.yukonga.miuix.kmp.squircle.addSquircleRect
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
@ReadOnlyComposable
internal fun Modifier.postcardBorder(shape: Shape = CircleShape): Modifier {
    val postcard = LocalMeowraStyle.current.postcard ?: return this
    return border(postcard.border, shape)
}

// 两种主题共用同一处缓存，避免切换时错读后续卡片的状态
@Composable
internal fun Modifier.postcardBorder(cornerRadius: Dp): Modifier {
    val postcard = LocalMeowraStyle.current.postcard
    val squircle = postcard != null && isSquircleEnabled()
    return then(remember(postcard, cornerRadius, squircle) {
        if (postcard == null) return@remember Modifier
        if (!squircle) return@remember Modifier.border(postcard.border, RoundedCornerShape(cornerRadius))
        Modifier.drawWithCache {
            val stroke = Stroke(postcard.border.width.toPx())
            val path = Path().apply {
                addSquircleRect(size.width - stroke.width, size.height - stroke.width, cornerRadius.toPx() - stroke.width / 2)
            }
            onDrawWithContent {
                drawContent()
                translate(stroke.width / 2, stroke.width / 2) { drawPath(path, postcard.outline, style = stroke) }
            }
        }
    })
}

@Composable
internal fun MeowraListPopupColumn(content: @Composable () -> Unit) {
    if (LocalMeowraStyle.current.postcard == null) ListPopupColumn(content)
    else Box(Modifier.postcardBorder(16.dp)) { ListPopupColumn(content) }
}

@Composable
internal fun MeowraButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
    inDialog: Boolean = false,
    compact: Boolean = false,
) {
    val style = LocalMeowraStyle.current
    val postcard = style.postcard
    if (style.appearance == Appearance.Material) {
        val scheme = MaterialTheme.colorScheme
        Button(
            onClick, if (inDialog) ButtonDefaults.shapes() else ButtonDefaults.shapes(shape = CircleShape, pressedShape = CircleShape),
            modifier, enabled = enabled, border = postcard?.border,
            colors = when {
                destructive -> ButtonDefaults.buttonColors(containerColor = scheme.error, contentColor = scheme.onError)
                postcard != null -> ButtonDefaults.buttonColors(containerColor = postcard.action, contentColor = postcard.onAction)
                else -> ButtonDefaults.buttonColors()
            },
        ) { Text(label) }
    } else {
        val scheme = MiuixTheme.colorScheme
        val radius = if (inDialog) MiuixButtonDefaults.CornerRadius else 24.dp
        MiuixTextButton(
            label, onClick, modifier.postcardBorder(radius), enabled = enabled,
            cornerRadius = radius, insideMargin = if (compact) PaddingValues(horizontal = 6.dp, vertical = 13.dp) else MiuixButtonDefaults.InsideMargin,
            colors = when {
                destructive -> MiuixButtonDefaults.textButtonColors(color = scheme.error, textColor = scheme.onError)
                postcard != null -> MiuixButtonDefaults.textButtonColorsPrimary(color = postcard.action, textColor = postcard.onAction)
                else -> MiuixButtonDefaults.textButtonColorsPrimary()
            },
        )
    }
}

@Composable
internal fun MeowraSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    showIcon: Boolean = true,
) {
    val style = LocalMeowraStyle.current
    val colors = style.postcard
    if (style.appearance == Appearance.Material) {
        Switch(
            checked, onCheckedChange, modifier, enabled = enabled, interactionSource = interactionSource,
            thumbContent = if (showIcon && (enabled || checked)) {
                {
                    Icon(
                        painterResource(if (checked) R.drawable.ic_material_check else R.drawable.ic_material_close),
                        null, Modifier.size(SwitchDefaults.IconSize),
                    )
                }
            } else null,
            colors = if (colors == null) SwitchDefaults.colors(
                checkedIconColor = style.primary, uncheckedIconColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) else SwitchDefaults.colors(
                checkedTrackColor = colors.action, uncheckedTrackColor = colors.inactiveTrack,
                checkedThumbColor = Color.White, uncheckedThumbColor = Color.White,
                checkedBorderColor = colors.outline, uncheckedBorderColor = colors.outline,
                checkedIconColor = if (colors.dark) colors.onAction else colors.accent,
                uncheckedIconColor = lerp(Color.White, colors.onAction, 0.65f),
                disabledCheckedIconColor = colors.onAction.copy(alpha = 0.5f),
                disabledCheckedTrackColor = colors.action.copy(alpha = 0.45f),
                disabledUncheckedTrackColor = colors.inactiveTrack.copy(alpha = 0.35f),
                disabledCheckedThumbColor = Color.White.copy(alpha = 0.65f),
                disabledUncheckedThumbColor = Color.White.copy(alpha = 0.65f),
            ),
        )
    } else {
        MiuixSwitch(
            checked, onCheckedChange, modifier.postcardBorder(), enabled = enabled,
            colors = if (colors == null) MiuixSwitchDefaults.switchColors() else MiuixSwitchDefaults.switchColors(
                checkedTrackColor = colors.action, uncheckedTrackColor = colors.inactiveTrack,
                checkedThumbColor = Color.White, uncheckedThumbColor = Color.White,
                disabledCheckedTrackColor = colors.action.copy(alpha = 0.45f),
                disabledUncheckedTrackColor = colors.inactiveTrack.copy(alpha = 0.35f),
                disabledCheckedThumbColor = Color.White.copy(alpha = 0.65f),
                disabledUncheckedThumbColor = Color.White.copy(alpha = 0.65f),
            ),
        )
    }
}

@Composable
internal fun MeowraTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    useLabelAsPlaceholder: Boolean = false,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.SingleLine,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
) {
    val style = LocalMeowraStyle.current
    val postcard = style.postcard
    val postcardFill = postcard?.let {
        (if (useLabelAsPlaceholder) it.photoCard else it.deviceCard).copy(alpha = LocalBackgroundCardAlpha.current)
    }
    if (style.appearance == Appearance.Material) {
        val fill = postcardFill ?: MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = LocalBackgroundCardAlpha.current)
        val title: @Composable (TextFieldLabelScope.() -> Unit)? = if (useLabelAsPlaceholder) null else ({ Text(label) })
        val placeholder: @Composable (() -> Unit)? = if (useLabelAsPlaceholder) {
            { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else null
        val supporting: @Composable (() -> Unit)? = supportingText?.let { value -> { Text(value) } }
        if (postcard == null) {
            TextField(
                state, modifier, enabled = enabled, isError = isError, label = title, placeholder = placeholder,
                leadingIcon = leadingIcon, trailingIcon = trailingIcon, supportingText = supporting,
                keyboardOptions = keyboardOptions, onKeyboardAction = onKeyboardAction, lineLimits = lineLimits,
                shape = RoundedCornerShape(16.dp),
                colors = MaterialTextFieldDefaults.colors(
                    focusedContainerColor = fill, unfocusedContainerColor = fill, errorContainerColor = fill,
                    unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
                ),
            )
        } else {
            OutlinedTextField(
                state, modifier, enabled = enabled, isError = isError, label = title, placeholder = placeholder,
                leadingIcon = leadingIcon, trailingIcon = trailingIcon, supportingText = supporting,
                keyboardOptions = keyboardOptions, onKeyboardAction = onKeyboardAction, lineLimits = lineLimits,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = fill, unfocusedContainerColor = fill, errorContainerColor = fill,
                    unfocusedBorderColor = postcard.outline, focusedBorderColor = postcard.accent,
                ),
            )
        }
    } else {
        val interaction = remember { MutableInteractionSource() }
        val scheme = MiuixTheme.colorScheme
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth()) {
                if (style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    GlassTextField(
                        state, Modifier.fillMaxWidth(), label = label, enabled = enabled, useLabelAsPlaceholder = useLabelAsPlaceholder,
                        interactionSource = interaction, leadingIcon = leadingIcon, trailingIcon = trailingIcon,
                        keyboardOptions = keyboardOptions, onKeyboardAction = onKeyboardAction, lineLimits = lineLimits,
                        colors = if (postcardFill == null) {
                            GlassTextFieldDefaults.textFieldColors(backgroundColor = scheme.secondaryContainer)
                        } else {
                            GlassTextFieldDefaults.textFieldColors(backgroundColor = postcardFill, borderColor = if (isError) scheme.error else scheme.primary)
                        },
                    )
                } else {
                    MiuixTextField(
                        state, Modifier.fillMaxWidth(), label = label, enabled = enabled, useLabelAsPlaceholder = useLabelAsPlaceholder,
                        interactionSource = interaction, leadingIcon = leadingIcon, trailingIcon = trailingIcon,
                        keyboardOptions = keyboardOptions, onKeyboardAction = onKeyboardAction, lineLimits = lineLimits,
                        colors = if (postcardFill == null) TextFieldDefaults.textFieldColors() else TextFieldDefaults.textFieldColors(
                            backgroundColor = postcardFill, labelColor = style.secondaryText,
                            borderColor = if (isError) scheme.error else scheme.primary,
                        ),
                    )
                }
                if (postcard != null && !interaction.collectIsFocusedAsState().value) {
                    Spacer(Modifier.matchParentSize().squircleBorder(1.dp, if (isError) scheme.error else postcard.outline, TextFieldDefaults.CornerRadius))
                }
            }
            if (supportingText != null) MiuixText(supportingText, style = style.caption,
                color = if (isError) scheme.error else scheme.onSurfaceVariantSummary)
        }
    }
}
