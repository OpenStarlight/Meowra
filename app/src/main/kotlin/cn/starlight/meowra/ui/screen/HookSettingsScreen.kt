package cn.starlight.meowra.ui.screen

import android.content.pm.PackageInfo
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cn.starlight.meowra.R
import cn.starlight.meowra.hook.HookSettings
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalBackgroundCardAlpha
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.widget.MeowraSwitch
import cn.starlight.meowra.ui.widget.SettingGroup
import cn.starlight.meowra.ui.widget.postcardBorder
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.OpenWithOtherApp
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun HookSettingsContent() {
    for (target in HookSettings.Target.entries) HookCard(target)
}

@Composable
private fun HookCard(target: HookSettings.Target) {
    val manager = LocalContext.current.packageManager
    var app by remember { mutableStateOf<PackageInfo?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        @Suppress("DEPRECATION")
        app = runCatching { manager.getPackageInfo(target.packageName, 0) }.getOrNull()
    }
    val icon = remember(app) {
        app?.applicationInfo?.let { runCatching { manager.getApplicationIcon(it).toBitmap().asImageBitmap() }.getOrNull() }
    }
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    val inScope = target.inScope
    val checked = target.enabled
    val enabled = inScope && (app != null || checked)
    val title = stringResource(target.title)
    val version = app?.let {
        stringResource(R.string.hook_version, it.versionName.orEmpty(), PackageInfoCompat.getLongVersionCode(it))
    } ?: stringResource(R.string.hook_not_installed)
    val summary = stringResource(target.summary)
    val details = if (inScope) Modifier else Modifier.graphicsLayer(
        alpha = 0.6f,
        colorFilter = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) },
    )
    val content: @Composable () -> Unit = {
        Column(
            Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch) { HookSettings.toggle(target, it) }
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                details.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) Image(icon, null, Modifier.size(48.dp))
                else Symbol(MiuixIcons.Symbol.OpenWithOtherApp, null, Modifier.size(48.dp), tint = style.secondaryText)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (material) {
                        Text(title, color = style.text, style = MaterialTheme.typography.titleMedium)
                        Text(version, color = style.secondaryText, style = style.caption)
                    } else {
                        MiuixText(title, color = style.text, style = style.body, fontWeight = FontWeight.Medium)
                        MiuixText(version, color = style.secondaryText, style = style.caption, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }
                MeowraSwitch(checked, null, enabled = enabled, showIcon = false)
            }
            if (material) Text(summary, details, color = style.secondaryText, style = style.caption)
            else MiuixText(summary, details, color = style.secondaryText, style = style.caption, fontSize = 14.sp)
            if (!inScope) {
                val hint = stringResource(R.string.hook_scope_disabled)
                if (material) Text(hint, color = MaterialTheme.colorScheme.error, style = style.caption)
                else MiuixText(hint, color = MiuixTheme.colorScheme.error, style = style.caption)
            }
        }
    }
    when {
        material -> Card(
            shape = MaterialTheme.shapes.extraLarge, border = style.postcard?.border,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = LocalBackgroundCardAlpha.current)),
        ) { content() }
        style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
            GlassCard(
                modifier = Modifier.postcardBorder(GlassCardDefaults.CornerRadius),
                insideMargin = PaddingValues(0.dp),
                colors = GlassCardDefaults.colors(color = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = LocalBackgroundCardAlpha.current)),
            ) { content() }
        else -> SettingGroup { content() }
    }
}
