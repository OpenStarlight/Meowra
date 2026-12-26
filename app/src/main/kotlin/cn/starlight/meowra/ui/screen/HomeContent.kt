package cn.starlight.meowra.ui.screen

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.starlight.meowra.R
import cn.starlight.meowra.browser.BrowserWarmup
import cn.starlight.meowra.ui.ImageConfiguration
import cn.starlight.meowra.ui.LocalMeowraStyle

@Composable
internal fun HomeContent(
    postcard: HomePostcard,
    enabledConfigurations: List<ImageConfiguration>,
    versionName: String,
    configurationCount: Int,
    launchCount: Long,
    rootAvailable: Boolean?,
    motionActive: Boolean,
    onOpenConfigurations: () -> Unit,
    onLaunchCountClick: () -> Unit,
    onLookupPixiv: (String) -> Unit,
    onOpenHistory: () -> Unit,
    onStart: () -> Unit,
) {
    val style = LocalMeowraStyle.current
    val colors = postcard.colors
    val action = stringResource(when {
        enabledConfigurations.isNotEmpty() -> R.string.home_start
        configurationCount > 0 -> R.string.home_choose_configuration
        else -> R.string.home_add_source
    })
    val summary = when (enabledConfigurations.size) {
        0 -> stringResource(if (configurationCount == 0) R.string.home_create_configuration_hint else R.string.home_enable_configuration_hint)
        1 -> stringResource(R.string.home_active_configuration, enabledConfigurations.single().name)
        else -> stringResource(R.string.home_active_configuration_count, enabledConfigurations.size)
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    LaunchedEffect(pressed) {
        if (pressed) enabledConfigurations.singleOrNull()?.let { BrowserWarmup.warmDns(it.url) }
    }
    var visible by remember { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf(false) }
    val arrival = remember { Animatable(if (opened) 1f else 0f) }
    LaunchedEffect(motionActive, visible) {
        if (motionActive && visible && arrival.value != 1f) {
            if (opened) arrival.snapTo(1f) else {
                opened = true
                arrival.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 160f))
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().onVisibilityChanged(minFractionVisible = 0.05f) { visible = it }
            .graphicsLayer {
                val remaining = 1f - arrival.value
                translationY = 12.dp.toPx() * remaining
                rotationZ = -1.6f * remaining
            }.clip(style.panelShape).background(colors.paper)
            .border(colors.border, style.panelShape)
            .clickable(interactionSource = interaction, role = Role.Button, onClickLabel = action, onClick = onStart),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().clipToBounds()) {
            val inset = if (maxWidth < 340.dp) 18.dp else 24.dp
            val artHeight = (maxWidth / 1.5f).coerceIn(164.dp, 340.dp)
            HomePostcardScene(Modifier.matchParentSize(), postcard, motionActive && visible, pressed)
            Column(
                Modifier.fillMaxWidth(0.45f).heightIn(min = artHeight).align(AbsoluteAlignment.CenterLeft)
                    .absolutePadding(left = inset, right = 4.dp, top = 14.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = AbsoluteAlignment.Left,
            ) {
                if (versionName.isNotBlank()) {
                    BasicText(
                        stringResource(R.string.home_version_badge, versionName),
                        Modifier.background(colors.paper.copy(alpha = 0.75f), RoundedCornerShape(5.dp))
                            .border(1.dp, colors.accent.copy(alpha = 0.42f), RoundedCornerShape(5.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        style = style.caption.copy(color = colors.accent, fontSize = 11.sp, lineHeight = 14.sp,
                            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(9.dp))
                }
                BasicText(
                    stringResource(R.string.home_postcard_title),
                    style = style.title.copy(color = colors.ink, fontSize = 39.sp, lineHeight = 43.sp,
                        letterSpacing = (-1).sp, fontWeight = FontWeight.Black),
                    autoSize = TextAutoSize.StepBased(18.sp, 39.sp, 1.sp), maxLines = 2,
                )
            }
        }

        val density = LocalDensity.current
        val perforation = remember(density) {
            with(density) { PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx())) }
        }
        Row(
            Modifier.fillMaxWidth().drawBehind {
                drawLine(colors.accent.copy(alpha = 0.36f), Offset.Zero, Offset(size.width, 0f),
                    strokeWidth = 1.dp.toPx(), pathEffect = perforation)
            }.padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(action, style = style.body.copy(color = colors.ink, fontWeight = FontWeight.Bold,
                    fontSize = 19.sp, lineHeight = 25.sp))
                BasicText(summary, style = style.caption.copy(color = colors.ink.copy(alpha = 0.82f),
                    fontSize = 13.sp, lineHeight = 19.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Canvas(Modifier.size(44.dp).background(colors.accent, RoundedCornerShape(16.dp))) {
                val arrow = colors.onAccent
                val direction = if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
                val tip = center + Offset(7.dp.toPx() * direction, 0f)
                val back = 5.dp.toPx() * direction
                val width = 2.2.dp.toPx()
                drawLine(arrow, center - Offset(7.dp.toPx() * direction, 0f), tip, width, StrokeCap.Round)
                drawLine(arrow, tip - Offset(back, 5.dp.toPx()), tip, width, StrokeCap.Round)
                drawLine(arrow, tip - Offset(back, -5.dp.toPx()), tip, width, StrokeCap.Round)
            }
        }
    }

    HomeInstruments(colors, configurationCount, launchCount, rootAvailable, onOpenConfigurations, onLaunchCountClick, onLookupPixiv, onOpenHistory)
}
