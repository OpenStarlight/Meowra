package cn.starlight.meowra.ui.screen

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.*
import cn.starlight.meowra.ui.widget.SettingGroup
import cn.starlight.meowra.ui.widget.SettingRow
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

@Composable
internal fun HomeContent(
    enabledConfigurations: List<ImageConfiguration>,
    versionName: String,
    configurationCount: Int,
    launchCount: Long,
    rootAvailable: Boolean?,
    onOpenConfigurations: () -> Unit,
    onLaunchCountClick: () -> Unit,
    onStart: () -> Unit,
) {
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    val active = enabledConfigurations.isNotEmpty()
    val alpha = LocalBackgroundCardAlpha.current
    val title = stringResource(when {
        active -> R.string.home_start
        configurationCount > 0 -> R.string.home_no_enabled_configuration
        else -> R.string.home_no_configuration
    })
    val summary = when (enabledConfigurations.size) {
        0 -> stringResource(if (configurationCount > 0) R.string.home_enable_configuration_hint else R.string.home_create_configuration_hint)
        1 -> stringResource(R.string.home_active_configuration, enabledConfigurations.single().name)
        else -> stringResource(R.string.home_active_configuration_count, enabledConfigurations.size)
    }
    val versionLabel = stringResource(R.string.home_version_badge, versionName)
    val runningMode = stringResource(
        when (rootAvailable) {
            true -> R.string.home_running_mode_root
            false -> R.string.home_running_mode_normal
            null -> R.string.home_running_mode_checking
        },
    )
    val statusColor = if (material) {
        if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    } else {
        if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error
    }
    val panelColor = if (active) style.accent else if (material) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MiuixTheme.colorScheme.errorContainer
    }
    val contentColor = if (active) style.onAccent else if (material) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MiuixTheme.colorScheme.onErrorContainer
    }
    val hero: @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth().clip(style.panelShape)) {
            val decoration = Modifier.align(Alignment.BottomEnd).offset(27.dp, 31.dp).size(128.dp)
            if (material) {
                Icon(
                    painterResource(if (active) R.drawable.ic_home_check_circle else R.drawable.ic_home_warning),
                    contentDescription = null,
                    modifier = decoration,
                    tint = statusColor.copy(alpha = 0.32f),
                )
            } else {
                Icon(
                    painterResource(if (active) R.drawable.ic_home_check_circle_outline else R.drawable.ic_home_error_outline),
                    contentDescription = null,
                    modifier = decoration,
                    tint = statusColor.copy(alpha = 0.8f),
                )
            }
            Column(
                Modifier.fillMaxWidth().heightIn(min = 122.dp)
                    .padding(start = 22.dp, top = 12.dp, end = 112.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (material) {
                        Text(title, modifier = Modifier.offset(x = (-2).dp), color = contentColor, fontSize = 30.sp, fontWeight = FontWeight.Black)
                        Text(summary, color = contentColor, style = MaterialTheme.typography.bodyMedium)
                    } else {
                        MiuixText(title, modifier = Modifier.offset(x = (-2).dp), color = contentColor, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        MiuixText(summary, color = contentColor.copy(alpha = 0.8f), fontSize = 14.sp)
                    }
                }
                Box(
                    Modifier.clip(RoundedCornerShape(6.dp)).background(contentColor.copy(alpha = 0.14f))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    if (material) {
                        Text(versionLabel, color = contentColor, fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    } else {
                        MiuixText(versionLabel, color = contentColor, fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
    if (material) {
        Surface(
            onClick = onStart,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = panelColor.copy(alpha = alpha),
            content = hero,
        )
    } else {
        MiuixCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            insideMargin = PaddingValues(0.dp),
            colors = CardDefaults.defaultColors(color = panelColor.copy(alpha = alpha), contentColor = contentColor),
            pressFeedbackType = PressFeedbackType.Sink,
            onClick = onStart,
        ) { hero() }
    }

    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(if (material) 8.dp else 12.dp),
    ) {
        listOf(
            Triple(configurationCount.toLong(), R.string.home_configuration_count, onOpenConfigurations),
            Triple(launchCount, R.string.home_launch_count, onLaunchCountClick),
        ).forEach { (count, label, onClick) ->
            val content: @Composable () -> Unit = {
                Column(
                    Modifier.fillMaxWidth().heightIn(min = 88.dp).padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (material) {
                        Text(
                            count.toString(), color = style.text, style = MaterialTheme.typography.headlineMediumEmphasized,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(stringResource(label), color = style.secondaryText, style = MaterialTheme.typography.labelMedium)
                    } else {
                        MiuixText(count.toString(), color = style.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        MiuixText(stringResource(label), color = style.secondaryText, style = style.caption)
                    }
                }
            }
            if (material) {
                Surface(
                    onClick = onClick,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alpha),
                    content = content,
                )
            } else {
                MiuixCard(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    cornerRadius = 18.dp,
                    insideMargin = PaddingValues(0.dp),
                    colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = alpha)),
                    pressFeedbackType = PressFeedbackType.Sink,
                    onClick = onClick,
                ) { content() }
            }
        }
    }

    SettingGroup {
        SettingRow(R.string.home_running_mode, index = 0, count = 2, summary = runningMode)
        SettingRow(
            R.string.home_system_api,
            index = 1,
            count = 2,
            summary = stringResource(R.string.home_system_api_value, Build.VERSION.RELEASE, Build.VERSION.SDK_INT),
        )
    }
}
