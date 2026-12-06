package cn.starlight.meowra.ui.widget

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalMeowraStyle
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun EditorNameField(state: TextFieldState, label: String, duplicate: Boolean, active: Boolean, enabled: Boolean = true) {
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    val error = active && duplicate
    Column(Modifier.fillMaxWidth()) {
        when {
            material -> OutlinedTextField(
                state = state, modifier = Modifier.fillMaxWidth(), label = { Text(label) },
                lineLimits = TextFieldLineLimits.SingleLine, isError = error, enabled = enabled,
            )
            style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                GlassTextField(
                    state, Modifier.fillMaxWidth(), colors = os4TextFieldColors(), label = label,
                    lineLimits = TextFieldLineLimits.SingleLine, enabled = enabled,
                )
            else ->
                MiuixTextField(state, Modifier.fillMaxWidth(), label = label, lineLimits = TextFieldLineLimits.SingleLine, enabled = enabled)
        }
        if (active) {
            AnimatedVisibility(error, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                val message = stringResource(R.string.config_name_duplicate)
                if (material) {
                    Text(message, Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp),
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                } else {
                    MiuixText(message, Modifier.padding(top = 4.dp), color = MiuixTheme.colorScheme.error, style = style.caption)
                }
            }
        }
    }
}
