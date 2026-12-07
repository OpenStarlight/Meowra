package cn.starlight.meowra.ui.widget

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalMeowraStyle
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

internal val LocalActionDialogBackdrop = compositionLocalOf<Backdrop?> { null }

@Composable
internal fun MeowraActionDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    canConfirm: Boolean = true,
    onConfirm: () -> Unit,
    dismissLabel: String? = null,
    destructive: Boolean = false,
    extraActionLabel: String? = null,
    onExtraAction: () -> Unit = {},
    centered: Boolean = false,
    content: @Composable () -> Unit,
) {
    val cancel = dismissLabel ?: stringResource(android.R.string.cancel)
    val appearance = LocalMeowraStyle.current.appearance
    val glass = appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    if (appearance == Appearance.Material) {
        AlertDialog(
            onDismissRequest = onDismiss, title = { Text(title) }, text = content,
            dismissButton = {
                TextButton(onDismiss, ButtonDefaults.shapes()) { Text(cancel) }
                if (extraActionLabel != null) TextButton(onExtraAction, ButtonDefaults.shapes()) { Text(extraActionLabel) }
            },
            confirmButton = {
                val scheme = MaterialTheme.colorScheme
                Button(
                    onConfirm, ButtonDefaults.shapes(), enabled = canConfirm,
                    colors = if (destructive) ButtonDefaults.buttonColors(containerColor = scheme.error, contentColor = scheme.onError)
                    else ButtonDefaults.buttonColors(),
                ) { Text(confirmLabel) }
            },
        )
    } else {
        val body: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                content()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (extraActionLabel == null) 12.dp else 8.dp)) {
                    if (glass) {
                        val padding = if (extraActionLabel == null) GlassDialogButtonDefaults.InsideMargin else PaddingValues(horizontal = 6.dp)
                        if (extraActionLabel != null) {
                            GlassDialogButton(onExtraAction, Modifier.weight(1f), insideMargin = padding) {
                                MiuixText(extraActionLabel, style = MiuixTheme.textStyles.button)
                            }
                        }
                        GlassDialogButton(onDismiss, Modifier.weight(1f), insideMargin = padding) {
                            MiuixText(cancel, style = MiuixTheme.textStyles.button)
                        }
                        GlassDialogButton(
                            onConfirm, Modifier.weight(1f), enabled = canConfirm, insideMargin = padding,
                            role = if (destructive) GlassDialogButtonRole.Destructive else GlassDialogButtonRole.Primary,
                        ) {
                            MiuixText(confirmLabel, style = MiuixTheme.textStyles.button)
                        }
                    } else {
                        val padding = if (extraActionLabel == null) MiuixButtonDefaults.InsideMargin else PaddingValues(horizontal = 6.dp, vertical = 13.dp)
                        if (extraActionLabel != null) {
                            MiuixTextButton(extraActionLabel, onExtraAction, Modifier.weight(1f), insideMargin = padding)
                        }
                        MiuixTextButton(cancel, onDismiss, Modifier.weight(1f), insideMargin = padding)
                        val scheme = MiuixTheme.colorScheme
                        MiuixTextButton(
                            confirmLabel, onConfirm, Modifier.weight(1f), enabled = canConfirm,
                            colors = if (destructive) MiuixButtonDefaults.textButtonColors(color = scheme.error, textColor = scheme.onError)
                            else MiuixButtonDefaults.textButtonColorsPrimary(),
                            insideMargin = padding,
                        )
                    }
                }
            }
        }
        val largeScreen = if (centered) true else null
        if (glass) {
            GlassDialog(onDismissRequest = onDismiss, show = true, backdrop = LocalActionDialogBackdrop.current,
                title = title, largeScreen = largeScreen, content = body)
        } else {
            WindowDialog(show = true, title = title, onDismissRequest = onDismiss, largeScreen = largeScreen, content = body)
        }
    }
}
