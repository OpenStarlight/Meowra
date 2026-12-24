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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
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
import cn.starlight.meowra.hook.pixiv.PixivPackage
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalBackgroundCardAlpha
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.widget.SettingGroup
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.OpenWithOtherApp
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun HookSettingsContent() {
    val manager = LocalContext.current.packageManager
    var pixiv by remember { mutableStateOf<PackageInfo?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        @Suppress("DEPRECATION")
        pixiv = runCatching { manager.getPackageInfo(PixivPackage, 0) }.getOrNull()
    }
    val icon = remember(pixiv) {
        pixiv?.applicationInfo?.let { runCatching { manager.getApplicationIcon(it).toBitmap().asImageBitmap() }.getOrNull() }
    }
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    val checked = HookSettings.pixivEnabled
    val enabled = pixiv != null || checked
    val title = stringResource(R.string.hook_pixiv)
    val version = pixiv?.let {
        stringResource(R.string.hook_version, it.versionName.orEmpty(), PackageInfoCompat.getLongVersionCode(it))
    } ?: stringResource(R.string.hook_not_installed)
    val summary = stringResource(R.string.hook_pixiv_summary)
    val content: @Composable () -> Unit = {
        Column(
            Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch, onValueChange = HookSettings::togglePixiv)
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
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
                if (material) Switch(checked, onCheckedChange = null, enabled = enabled)
                else MiuixSwitch(checked, onCheckedChange = null, enabled = enabled)
            }
            if (material) Text(summary, color = style.secondaryText, style = style.caption)
            else MiuixText(summary, color = style.secondaryText, style = style.caption, fontSize = 14.sp)
        }
    }
    when {
        material -> Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = LocalBackgroundCardAlpha.current)),
        ) { content() }
        style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
            GlassCard(
                insideMargin = PaddingValues(0.dp),
                colors = GlassCardDefaults.colors(color = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = LocalBackgroundCardAlpha.current)),
            ) { content() }
        else -> SettingGroup { content() }
    }
    if (checked && !HookSettings.pixivInScope) {
        val hint = stringResource(R.string.hook_pixiv_setup)
        val padding = Modifier.padding(horizontal = 12.dp)
        if (material) Text(hint, padding, color = style.secondaryText, style = style.caption)
        else MiuixText(hint, padding, color = style.secondaryText, style = style.caption)
    }
}
