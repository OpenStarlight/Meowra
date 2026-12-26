package cn.starlight.meowra.ui.widget

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalMeowraStyle
import kotlinx.coroutines.flow.StateFlow
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun BrowserDownloadProgressDialog(progress: Float?) {
    MeowraProgressDialog(
        label = stringResource(R.string.browser_downloading),
        value = progress?.let { stringResource(R.string.browser_download_percent, (it * 100).toInt()) } ?: "—",
        progress = progress,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun GalleryExportProgressDialog(progress: StateFlow<Pair<Int, Int>>, savingSelection: Boolean, onCancel: () -> Unit) {
    val (completed, total) = progress.collectAsState().value
    var cancelling by remember { mutableStateOf(false) }
    val title = when {
        savingSelection -> if (cancelling) R.string.gallery_images_save_cancelling else R.string.gallery_images_saving
        else -> if (cancelling) R.string.gallery_album_export_cancelling else R.string.gallery_album_exporting
    }
    MeowraProgressDialog(
        label = stringResource(title),
        value = stringResource(R.string.gallery_album_export_progress, completed, total),
        progress = completed.toFloat() / total.coerceAtLeast(1),
    ) {
        val style = LocalMeowraStyle.current
        val label = stringResource(if (savingSelection) R.string.gallery_images_save_cancel else R.string.gallery_album_export_cancel)
        val cancel = {
            cancelling = true
            onCancel()
        }
        if (style.appearance == Appearance.Material) {
            TextButton(cancel, ButtonDefaults.shapes(), Modifier.align(Alignment.End), enabled = !cancelling, border = style.postcard?.border) {
                Text(label)
            }
        } else {
            val button = Modifier.fillMaxWidth().postcardBorder(MiuixButtonDefaults.CornerRadius)
            if (style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                GlassDialogButton(cancel, button, enabled = !cancelling) {
                    MiuixText(label, style = MiuixTheme.textStyles.button)
                }
            } else MiuixTextButton(label, cancel, button, enabled = !cancelling)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MeowraProgressDialog(
    label: String,
    value: String,
    progress: Float?,
    actions: @Composable ColumnScope.() -> Unit = {},
) {
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    val postcard = style.postcard
    val content: @Composable () -> Unit = {
        Column(
            Modifier.fillMaxWidth().then(if (material) Modifier.postcardBorder(BottomSheetDefaults.ExpandedShape).padding(24.dp) else Modifier),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (material) {
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    MiuixText(label, Modifier.weight(1f), color = style.text, style = style.body)
                    MiuixText(value, color = style.secondaryText, style = style.body)
                }
            }
            if (material) {
                val track = postcard?.inactiveTrack ?: WavyProgressIndicatorDefaults.trackColor
                if (progress == null) LinearWavyProgressIndicator(Modifier.fillMaxWidth(), trackColor = track)
                else LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), trackColor = track)
            } else {
                LinearProgressIndicator(
                    progress = progress,
                    colors = if (postcard == null) ProgressIndicatorDefaults.progressIndicatorColors()
                    else ProgressIndicatorDefaults.progressIndicatorColors(backgroundColor = postcard.inactiveTrack),
                )
            }
            actions()
        }
    }
    if (material) {
        ModalBottomSheet(
            onDismissRequest = {}, containerColor = postcard?.paper ?: BottomSheetDefaults.ContainerColor,
            sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
            sheetGesturesEnabled = false,
            dragHandle = null,
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false, shouldDismissOnClickOutside = false),
        ) { content() }
    } else MiuixDialogPanel(title = null, onDismiss = null, bottomAligned = true, content = content)
}
