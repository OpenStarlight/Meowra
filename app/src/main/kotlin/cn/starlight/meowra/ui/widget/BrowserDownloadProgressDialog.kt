package cn.starlight.meowra.ui.widget

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalMeowraStyle
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BrowserDownloadProgressDialog(progress: Float?) {
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    val postcard = style.postcard
    val label = stringResource(R.string.browser_downloading)
    val value = progress?.let { stringResource(R.string.browser_download_percent, (it * 100).toInt()) } ?: "—"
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
