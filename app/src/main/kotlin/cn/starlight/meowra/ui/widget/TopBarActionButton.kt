package cn.starlight.meowra.ui.widget

import android.os.Build
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalMeowraStyle
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol

@Composable
internal fun TopBarActionButton(
    label: String,
    enabled: Boolean,
    materialIcon: Int = R.drawable.ic_material_check,
    miuixIcon: VariableSymbol = MiuixIcons.Symbol.Ok,
    onClick: () -> Unit,
) {
    val style = LocalMeowraStyle.current
    MeowraIconButton(onClick, enabled = enabled, highlighted = true) {
        if (style.appearance == Appearance.Material) Icon(painterResource(materialIcon), label)
        else Symbol(
            miuixIcon, label, Modifier.size(22.dp),
            tint = if (enabled) style.postcard?.onAction ?: style.text else style.secondaryText.copy(alpha = 0.5f),
        )
    }
}

@Composable
internal fun MeowraIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    backdrop: Backdrop? = null,
    floatingSize: Dp? = null,
    backgroundColor: Color = Color.Unspecified,
    glassShadow: Boolean = true,
    content: @Composable () -> Unit,
) {
    val style = LocalMeowraStyle.current
    val postcard = style.postcard
    val fill = when {
        postcard == null -> backgroundColor
        !enabled -> postcard.ink.copy(alpha = 0.1f)
        highlighted -> postcard.action
        else -> postcard.photoCard
    }
    when {
        style.appearance == Appearance.Material -> OutlinedIconButton(
            onClick, IconButtonDefaults.shapes(shape = CircleShape, pressedShape = CircleShape),
            modifier, enabled = enabled, border = postcard?.border,
            colors = if (postcard == null) IconButtonDefaults.filledTonalIconButtonColors()
            else IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = fill, contentColor = if (highlighted) postcard.onAction else postcard.ink,
                disabledContainerColor = fill, disabledContentColor = postcard.ink.copy(alpha = 0.38f),
            ),
            content = content,
        )
        enabled && style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            if (postcard == null && floatingSize == null && glassShadow) {
                GlassIconButton(onClick, modifier, content = content)
            } else {
                GlassIconButton(
                    onClick, modifier.postcardBorder(), backdrop = backdrop,
                    size = floatingSize ?: GlassTopAppBarDefaults.ButtonSize, shadow = if (glassShadow) Os4ControlShadow else null,
                    fill = if (postcard != null) fill else GlassTopAppBarDefaults.buttonFill(),
                    material = if (postcard == null) null else GlassTopAppBarDefaults.buttonMaterial()
                        .withPostcardTint(fill, if (highlighted) 0.92f else 0.72f),
                    content = content,
                )
            }
        }
        else -> MiuixIconButton(onClick, modifier.postcardBorder(), enabled = enabled, backgroundColor = fill, content = content)
    }
}
