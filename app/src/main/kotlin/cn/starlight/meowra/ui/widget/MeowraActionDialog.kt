package cn.starlight.meowra.ui.widget

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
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
import top.yukonga.miuix.kmp.glass.GlassDialogDefaults
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

internal val LocalActionDialogBackdrop = compositionLocalOf<Backdrop?> { null }

@OptIn(ExperimentalMaterial3Api::class)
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
    bottomAligned: Boolean = false,
    content: @Composable () -> Unit,
) {
    val cancel = dismissLabel ?: stringResource(android.R.string.cancel)
    val style = LocalMeowraStyle.current
    val appearance = style.appearance
    val postcard = style.postcard
    val glass = appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    if (appearance == Appearance.Material) {
        val dismissActions: @Composable () -> Unit = {
            TextButton(onDismiss, ButtonDefaults.shapes(), border = postcard?.border) { Text(cancel) }
            if (extraActionLabel != null) TextButton(onExtraAction, ButtonDefaults.shapes(), border = postcard?.border) { Text(extraActionLabel) }
        }
        val confirmAction: @Composable () -> Unit = {
            MeowraButton(confirmLabel, onConfirm, enabled = canConfirm, destructive = destructive, inDialog = true)
        }
        if (bottomAligned) {
            ModalBottomSheet(
                onDismissRequest = onDismiss, containerColor = postcard?.paper ?: BottomSheetDefaults.ContainerColor,
                sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
                sheetGesturesEnabled = false,
                dragHandle = null,
            ) {
                Column(
                    Modifier.fillMaxWidth().postcardBorder(BottomSheetDefaults.ExpandedShape).verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(title, style = MaterialTheme.typography.headlineSmall)
                    content()
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        dismissActions()
                        confirmAction()
                    }
                }
            }
        } else {
            AlertDialog(
                onDismissRequest = onDismiss, title = { Text(title) }, text = content,
                modifier = Modifier.postcardBorder(AlertDialogDefaults.shape),
                containerColor = postcard?.paper ?: AlertDialogDefaults.containerColor,
                dismissButton = dismissActions, confirmButton = confirmAction,
            )
        }
    } else {
        val body: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                content()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (extraActionLabel == null) 12.dp else 8.dp)) {
                    val button = Modifier.weight(1f).postcardBorder(MiuixButtonDefaults.CornerRadius)
                    if (glass) {
                        val padding = if (extraActionLabel == null) GlassDialogButtonDefaults.InsideMargin else PaddingValues(horizontal = 6.dp)
                        if (extraActionLabel != null) {
                            GlassDialogButton(onExtraAction, button, insideMargin = padding) {
                                MiuixText(extraActionLabel, style = MiuixTheme.textStyles.button)
                            }
                        }
                        GlassDialogButton(onDismiss, button, insideMargin = padding) {
                            MiuixText(cancel, style = MiuixTheme.textStyles.button)
                        }
                        val role = if (destructive) GlassDialogButtonRole.Destructive else GlassDialogButtonRole.Primary
                        GlassDialogButton(
                            onConfirm, button, enabled = canConfirm, insideMargin = padding, role = role,
                            colors = if (postcard != null && !destructive) {
                                MiuixButtonDefaults.buttonColorsPrimary(color = postcard.action, contentColor = postcard.onAction)
                            } else GlassDialogButtonDefaults.buttonColors(role),
                        ) {
                            MiuixText(confirmLabel, style = MiuixTheme.textStyles.button)
                        }
                    } else {
                        val padding = if (extraActionLabel == null) MiuixButtonDefaults.InsideMargin else PaddingValues(horizontal = 6.dp, vertical = 13.dp)
                        if (extraActionLabel != null) {
                            MiuixTextButton(extraActionLabel, onExtraAction, button, insideMargin = padding)
                        }
                        MiuixTextButton(cancel, onDismiss, button, insideMargin = padding)
                        MeowraButton(confirmLabel, onConfirm, Modifier.weight(1f), canConfirm,
                            destructive = destructive, inDialog = true, compact = extraActionLabel != null)
                    }
                }
            }
        }
        MiuixDialogPanel(title, onDismiss, bottomAligned, body)
    }
}

@Composable
internal fun MiuixDialogPanel(
    title: String?,
    onDismiss: (() -> Unit)?,
    bottomAligned: Boolean,
    content: @Composable () -> Unit,
) {
    val style = LocalMeowraStyle.current
    val postcard = style.postcard
    val radius = if (postcard != null || title == null) DialogDefaults.CornerRadius else null
    val panel = Modifier.postcardBorder(DialogDefaults.CornerRadius)
    val largeScreen = if (bottomAligned) false else null
    if (style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val material = GlassDialogDefaults.material()
        GlassDialog(
            onDismissRequest = onDismiss ?: {}, show = true, modifier = panel, backdrop = LocalActionDialogBackdrop.current,
            title = title, largeScreen = largeScreen, cornerRadius = radius,
            containerColor = postcard?.paper ?: GlassDialogDefaults.containerColor(),
            material = material.withPostcardTint(postcard?.paper, 0.82f),
            content = content,
        )
    } else {
        WindowDialog(
            show = true, title = title, modifier = panel, onDismissRequest = onDismiss, largeScreen = largeScreen,
            cornerRadius = radius, backgroundColor = postcard?.paper ?: DialogDefaults.backgroundColor(), content = content,
        )
    }
}
