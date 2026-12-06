package cn.starlight.meowra.ui.widget

import android.os.Build
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalMeowraStyle
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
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
    if (style.appearance == Appearance.Material) {
        FilledTonalIconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(shape = CircleShape, pressedShape = CircleShape),
            enabled = enabled,
        ) { Icon(painterResource(materialIcon), label) }
    } else {
        val icon: @Composable () -> Unit = {
            Symbol(
                miuixIcon, label, Modifier.size(22.dp),
                tint = if (enabled) style.text else style.secondaryText.copy(alpha = 0.5f),
            )
        }
        if (enabled && style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            GlassIconButton(onClick = onClick, content = icon)
        } else {
            MiuixIconButton(onClick = onClick, enabled = enabled, content = icon)
        }
    }
}
