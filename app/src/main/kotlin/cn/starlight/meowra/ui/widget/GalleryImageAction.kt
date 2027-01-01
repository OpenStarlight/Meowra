package cn.starlight.meowra.ui.widget

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalMeowraStyle
import kotlin.math.abs
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixIndication
import top.yukonga.miuix.kmp.window.WindowListPopup

@Composable
internal fun RowScope.GalleryImageAction(
    action: GalleryPictureAction,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    pinFraction: State<Float>? = null,
    popup: (@Composable () -> Unit)? = null,
) {
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    val text = stringResource(action.label)
    val color = when {
        !enabled -> style.secondaryText.copy(alpha = 0.5f)
        action.selected -> style.primary
        action.label == R.string.gallery_image_delete -> if (material) MaterialTheme.colorScheme.error else MiuixTheme.colorScheme.error
        else -> style.text
    }
    val caption: @Composable (String, Color, Modifier) -> Unit = { title, tint, labelModifier ->
        if (material) Text(title, labelModifier, color = tint, style = style.caption, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        else MiuixText(title, labelModifier, color = tint, style = style.caption, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    val label: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Symbol(
                action.icon, null, weight = { action.icon.defaultWeight }, modifier = Modifier.size(20.dp),
                tint = ColorProducer { if (enabled && pinFraction != null) lerp(style.text, style.primary, pinFraction.value) else color },
            )
            if (pinFraction == null) caption(text, color, Modifier)
            else Box(Modifier.clipToBounds().clearAndSetSemantics { contentDescription = text }, contentAlignment = Alignment.Center) {
                repeat(2) { index ->
                    val title = stringResource(if (index == 0) R.string.gallery_image_pin else R.string.gallery_image_unpin)
                    caption(title, if (!enabled) color else if (index == 0) style.text else style.primary, Modifier.graphicsLayer {
                        val offset = index - pinFraction.value
                        alpha = (1f - abs(offset) * 1.5f).coerceAtLeast(0f)
                        translationY = size.height * offset * 0.6f
                    })
                }
            }
        }
    }
    val content: @Composable () -> Unit = {
        if (popup == null) label() else Box(contentAlignment = Alignment.Center) {
            label()
            popup()
        }
    }
    val button = Modifier.weight(1f).then(modifier)
    if (material) {
        TextButton(
            action.onClick, ButtonDefaults.shapes(pressedShape = ButtonDefaults.textShape),
            button, enabled = enabled,
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp),
        ) { content() }
    } else if (style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val interactionSource = remember { MutableInteractionSource() }
        val overlay = GlassTopAppBarDefaults.buttonPressedOverlay()
        val indication = remember(overlay) {
            MiuixIndication(color = overlay.copy(alpha = 1f), pressAlpha = overlay.alpha, hoverAlpha = 0f)
        }
        Box(
            button.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .glassPress(interactionSource, enabled = enabled)
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource, indication = indication, enabled = enabled,
                    role = Role.Button, onClick = action.onClick,
                ),
            contentAlignment = Alignment.Center,
        ) { content() }
    } else {
        MiuixIconButton(
            action.onClick, button, enabled = enabled,
            cornerRadius = 22.dp, minHeight = 48.dp, minWidth = 48.dp, content = content,
        )
    }
}

internal data class GalleryPictureAction(
    val icon: VariableSymbol,
    val label: Int,
    val selected: Boolean = false,
    val enabled: Boolean = true,
    val options: List<Pair<Int, (() -> Unit)?>> = emptyList(),
    val onClick: () -> Unit,
)

@Composable
internal fun RowScope.GalleryPictureToolbarAction(
    action: GalleryPictureAction,
    toolbarEnabled: Boolean,
    glassMenu: GalleryPictureGlassMenu?,
    canAct: () -> Boolean = { true },
    pinFraction: State<Float>? = null,
) {
    val enabled = toolbarEnabled && action.enabled
    if (action.options.isEmpty()) {
        GalleryImageAction(action.copy(onClick = { if (canAct()) action.onClick() }), enabled, pinFraction = pinFraction)
        return
    }
    val appearance = LocalMeowraStyle.current.appearance
    if (glassMenu != null) {
        var anchor by remember { mutableStateOf(Rect.Zero) }
        GalleryImageAction(
            action.copy(onClick = { if (canAct()) glassMenu.open(action, anchor) }), enabled,
            modifier = Modifier.onGloballyPositioned { anchor = it.boundsInWindow() },
        )
        return
    }
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled) expanded = false }
    val select: (Int) -> Unit = { index ->
        val execute = action.options.getOrNull(index)?.second
        if (expanded && execute != null) {
            expanded = false
            if (enabled && canAct()) execute()
        }
    }
    GalleryImageAction(action.copy(onClick = { if (canAct()) expanded = true }), enabled, popup = {
        if (appearance == Appearance.Material) {
            DropdownMenuPopup(
                expanded && enabled, { expanded = false },
                popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Above),
            ) {
                DropdownMenuGroup(MenuDefaults.groupShape(index = 0, count = 1), border = LocalMeowraStyle.current.postcard?.border) {
                    action.options.forEachIndexed { index, (label, execute) ->
                        DropdownMenuItem(
                            onClick = { select(index) }, text = { Text(stringResource(label)) }, enabled = execute != null,
                            shape = MenuDefaults.itemShape(index = index, count = action.options.size).shape,
                        )
                    }
                }
            }
        } else {
            WindowListPopup(
                show = expanded && enabled, onDismissRequest = { expanded = false },
                alignment = PopupPositionProvider.Align.End,
            ) {
                MeowraListPopupColumn {
                    action.options.forEachIndexed { index, (label, execute) ->
                        DropdownImpl(
                            stringResource(label), action.options.size, false, index,
                            enabled = execute != null, onSelectedIndexChange = select,
                        )
                    }
                }
            }
        }
    })
}

internal class GalleryPictureGlassMenu {
    var action by mutableStateOf<GalleryPictureAction?>(null)
        private set
    var anchor by mutableStateOf(Rect.Zero)
        private set
    var expanded by mutableStateOf(false)
        private set

    fun open(action: GalleryPictureAction, anchor: Rect) {
        if (anchor == Rect.Zero) return
        this.action = action
        this.anchor = anchor
        expanded = true
    }

    fun close() {
        expanded = false
    }
}

@Composable
internal fun BoxScope.GalleryPictureGlassPopup(
    menu: GalleryPictureGlassMenu?,
    backdrop: Backdrop?,
    enabled: Boolean,
    canAct: () -> Boolean = { true },
) {
    val action = menu?.action ?: return
    LaunchedEffect(menu, enabled) { if (!enabled) menu.close() }
    GlassPopup(
        menu.expanded && enabled, menu::close, menu.anchor, backdrop,
        modifier = Modifier.postcardBorder(GlassPopupDefaults.CornerRadius), visuals = meowraPopupVisuals(),
    ) {
        action.options.forEach { (label, execute) ->
            GlassPopupItem(stringResource(label), enabled = menu.expanded && enabled && execute != null, onClick = {
                if (menu.expanded && enabled && execute != null && canAct()) {
                    menu.close()
                    execute()
                }
            })
        }
    }
}
