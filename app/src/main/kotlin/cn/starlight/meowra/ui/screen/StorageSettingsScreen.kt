package cn.starlight.meowra.ui.screen

import android.os.Build
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import cn.starlight.meowra.R
import cn.starlight.meowra.gallery.GalleryStorageLocation
import cn.starlight.meowra.gallery.GalleryStore
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.widget.MeowraActionDialog
import cn.starlight.meowra.ui.widget.MeowraButton
import cn.starlight.meowra.ui.widget.SettingGrid
import cn.starlight.meowra.ui.widget.SettingGroup
import cn.starlight.meowra.ui.widget.postcardBorder
import cn.starlight.meowra.ui.widget.settingContainerColor
import cn.starlight.meowra.util.StorageUsage
import cn.starlight.meowra.util.clearStorageCache
import cn.starlight.meowra.util.readStorageUsage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import java.text.NumberFormat
import java.util.Locale

private class StorageCategory(val title: Int, val bytes: Long, val color: Color)

@Composable
internal fun StorageSettingsContent(gallery: GalleryStore, rootAvailable: Boolean?) {
    val context = LocalContext.current
    val style = LocalMeowraStyle.current
    val scope = rememberCoroutineScope()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val storageReady = !gallery.migrating &&
        (gallery.storageLocation != GalleryStorageLocation.Hidden || rootAvailable != null)
    val active = lifecycle == Lifecycle.State.RESUMED && storageReady
    var usage by remember { mutableStateOf<StorageUsage?>(null) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }

    LaunchedEffect(active, gallery.storageLocation, retry) {
        if (!active || clearing) return@LaunchedEffect
        failed = false
        try {
            usage = readStorageUsage(context, gallery)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            failed = true
        }
    }

    if (failed) {
        BasicText(stringResource(R.string.storage_read_failed), style = style.body.copy(color = style.secondaryText))
        MeowraButton(stringResource(R.string.storage_retry), { retry++ }, Modifier.fillMaxWidth())
        return
    }

    val used = usage
    val total = used?.total ?: 0L
    val dark = style.background.luminance() < 0.4f
    val categories = remember(used, dark) {
        listOf(
            StorageCategory(R.string.storage_app, used?.app ?: 0L, if (dark) Color(0xFF87B6FF) else Color(0xFF477BE1)),
            StorageCategory(R.string.storage_albums, used?.albums ?: 0L, if (dark) Color(0xFF53D5B8) else Color(0xFF149C87)),
            StorageCategory(R.string.storage_cache, used?.cache ?: 0L, if (dark) Color(0xFFFFBD69) else Color(0xFFEC922D)),
            StorageCategory(R.string.storage_other, used?.other ?: 0L, if (dark) Color(0xFFC2A3FF) else Color(0xFF9568D7)),
        )
    }
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val percent = remember(locale) { NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 2 } }
    val smallPercent = stringResource(R.string.storage_small_percent)
    val pending = stringResource(R.string.storage_pending_value)
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes).replace("kB", "KB")
    fun share(bytes: Long, capacity: Long): String {
        val fraction = bytes.toDouble() / capacity.coerceAtLeast(1L)
        return if (bytes > 0L && fraction < 0.0001) smallPercent else percent.format(fraction)
    }

    val chart: @Composable () -> Unit = {
        Column(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.widthIn(max = 224.dp).fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                StorageRings(categories, total, used?.device ?: 0L, Modifier.matchParentSize())
                Column(
                    Modifier.fillMaxWidth(0.62f), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    BasicText(stringResource(R.string.app_name), style = style.body.copy(color = style.secondaryText),
                        maxLines = 1, autoSize = TextAutoSize.StepBased(10.sp, 16.sp))
                    BasicText(
                        if (used == null) pending else size(total),
                        style = style.title.copy(color = style.text, fontWeight = FontWeight.Bold, lineHeight = 1.2.em),
                        maxLines = 1, autoSize = TextAutoSize.StepBased(10.sp, 29.sp),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                if (used != null) Box(Modifier.size(8.dp).background(style.primary, CircleShape))
                BasicText(
                    if (used == null) stringResource(R.string.storage_calculating)
                    else stringResource(R.string.storage_device_share, share(total, used.device), size(used.device)),
                    style = style.caption.copy(color = style.secondaryText, textAlign = TextAlign.Center),
                )
            }
        }
    }
    when {
        style.appearance == Appearance.Material -> Card(
            shape = style.panelShape, border = style.postcard?.border,
            colors = CardDefaults.cardColors(containerColor = style.settingContainerColor()),
        ) { chart() }
        style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> GlassCard(
            modifier = Modifier.postcardBorder(GlassCardDefaults.CornerRadius), insideMargin = PaddingValues(0.dp),
            colors = GlassCardDefaults.colors(color = style.settingContainerColor()),
        ) { chart() }
        else -> SettingGroup { chart() }
    }
    SettingGrid(categories) { category, _ ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(11.dp).background(category.color, CircleShape))
            BasicText(
                stringResource(category.title), Modifier.weight(1f),
                style = style.body.copy(color = style.text, fontWeight = FontWeight.Medium),
                maxLines = 1, autoSize = TextAutoSize.StepBased(10.sp, 16.sp),
            )
            if (used != null) BasicText(share(category.bytes, total), style = style.caption.copy(color = style.secondaryText, fontSize = 12.sp))
        }
        BasicText(
            if (used == null) pending else size(category.bytes),
            style = style.title.copy(color = style.text, fontWeight = FontWeight.SemiBold, lineHeight = 1.2.em),
            maxLines = 1, autoSize = TextAutoSize.StepBased(11.sp, 23.sp),
        )
    }
    if (used?.incomplete == true) {
        BasicText(stringResource(R.string.storage_incomplete), style = style.caption.copy(color = style.secondaryText))
    }
    val clearLabel = stringResource(R.string.storage_clear_cache)
    MeowraButton(
        if (clearing) stringResource(R.string.storage_clearing) else clearLabel,
        onClick = { if (active) confirming = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = storageReady && !clearing && used != null && used.cache > 0L,
    )
    if (confirming && used != null) MeowraActionDialog(
        title = clearLabel, onDismiss = { confirming = false }, confirmLabel = clearLabel, canConfirm = active && !clearing,
        onConfirm = {
            confirming = false
            clearing = true
            scope.launch {
                try {
                    clearStorageCache(context)
                    val updated = readStorageUsage(context, gallery)
                    usage = updated
                    val freed = size((used.cache - updated.cache).coerceAtLeast(0L))
                    Toast.makeText(context, context.getString(R.string.storage_cleared, freed), Toast.LENGTH_SHORT).show()
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    retry++
                    Toast.makeText(context, R.string.storage_clear_failed, Toast.LENGTH_SHORT).show()
                } finally {
                    clearing = false
                }
            }
        },
    ) {
        BasicText(stringResource(R.string.storage_clear_message), style = style.body.copy(color = style.text))
    }
}

@Composable
private fun StorageRings(categories: List<StorageCategory>, total: Long, device: Long, modifier: Modifier) {
    val style = LocalMeowraStyle.current
    val arcs = categories.map { animateFloatAsState(360f * it.bytes / total.coerceAtLeast(1L), tween(500)) }
    val phone by animateFloatAsState(if (device > 0L) (360f * total / device).coerceAtMost(360f) else 0f, tween(500))
    Canvas(modifier) {
        val diameter = size.minDimension
        val stroke = Stroke(width = diameter * 0.09f)
        val inset = stroke.width / 2f
        val track = style.text.copy(alpha = 0.09f)
        // 外环显示四类数据，内环单独使用整机容量作分母
        drawCircle(track, diameter / 2 - inset, style = stroke)
        var start = -90f
        categories.forEachIndexed { index, category ->
            val sweep = arcs[index].value
            val gap = if (sweep >= 360f) 0f else minOf(1.6f, sweep * 0.1f)
            if (sweep > 0f) drawArc(
                category.color, start + gap / 2, sweep - gap, false, Offset(inset, inset),
                Size(diameter - stroke.width, diameter - stroke.width), style = stroke,
            )
            start += sweep
        }
        val inner = Stroke(width = diameter * 0.025f, cap = StrokeCap.Round)
        drawCircle(track, diameter * 0.36f, style = inner)
        if (phone > 0f) drawArc(
            style.primary, -90f, phone, false, Offset(diameter * 0.14f, diameter * 0.14f),
            Size(diameter * 0.72f, diameter * 0.72f), style = inner,
        )
    }
}
