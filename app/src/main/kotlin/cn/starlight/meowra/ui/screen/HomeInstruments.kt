package cn.starlight.meowra.ui.screen

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.starlight.meowra.R
import cn.starlight.meowra.browser.BrowserWarmup
import cn.starlight.meowra.browser.network.extractPixivPid
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.HomePostcardColors
import cn.starlight.meowra.ui.LocalBackgroundCardAlpha
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.widget.MeowraActionDialog
import cn.starlight.meowra.ui.widget.MeowraTextField
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.utils.PressFeedbackType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeInstruments(
    colors: HomePostcardColors,
    configurationCount: Int,
    launchCount: Long,
    rootAvailable: Boolean?,
    onOpenConfigurations: () -> Unit,
    onLaunchCountClick: () -> Unit,
    onLookupPixiv: (String) -> Unit,
    onOpenHistory: () -> Unit,
) {
    val style = LocalMeowraStyle.current
    val alpha = LocalBackgroundCardAlpha.current
    val material = style.appearance == Appearance.Material
    val textShadow = if (alpha < 1f) Shadow(
        color = (if (colors.dark) Color.Black else Color.White).copy(alpha = 1f - alpha),
        blurRadius = with(LocalDensity.current) { 1.4.dp.toPx() },
    ) else null
    val labelStyle = style.caption.copy(color = colors.secondaryInk, shadow = textShadow)
    val cardRadius = 16.dp
    val cardShape = RoundedCornerShape(cardRadius)
    val glass = style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val cardButton = Modifier.semantics { role = Role.Button }
    var lookupOpen by rememberSaveable { mutableStateOf(false) }
    repeat(2) { index ->
        val history = index == 1
        val open: () -> Unit = if (history) onOpenHistory else ({ lookupOpen = true })
        val cardContent: @Composable () -> Unit = {
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
                    .background(Brush.horizontalGradient(listOf(colors.deviceCard, if (history) colors.launchCard else colors.photoCard)), alpha = 0.7f * alpha)
                    .then(if (material) Modifier else Modifier.squircleBorder(1.dp, colors.outline, cardRadius))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BasicText(
                        stringResource(if (history) R.string.browser_history else R.string.pixiv_lookup),
                        style = style.body.copy(color = colors.ink, fontWeight = FontWeight.Bold,
                            fontSize = 19.sp, lineHeight = 25.sp, shadow = textShadow),
                    )
                    BasicText(
                        stringResource(if (history) R.string.browser_history_summary else R.string.pixiv_lookup_summary),
                        style = labelStyle.copy(fontSize = 13.sp, lineHeight = 19.sp),
                    )
                }
                Canvas(Modifier.size(44.dp)) {
                    val ink = colors.accent
                    scale(size.width / 44f, pivot = Offset.Zero) {
                        if (history) {
                            drawCircle(colors.paper, 14f, Offset(23f, 22f))
                            drawArc(ink, 205f, 300f, false, Offset(6f, 5f), Size(34f, 34f), style = Stroke(2.4f, cap = StrokeCap.Round))
                            drawLine(ink, Offset(7.6f, 15f), Offset(5f, 7f), 2.4f, StrokeCap.Round)
                            drawLine(ink, Offset(7.6f, 15f), Offset(15f, 13f), 2.4f, StrokeCap.Round)
                            drawLine(ink, Offset(23f, 13f), Offset(23f, 22f), 2.2f, StrokeCap.Round)
                            drawLine(ink, Offset(23f, 22f), Offset(30f, 26f), 2.2f, StrokeCap.Round)
                            drawCircle(ink, 2f, Offset(23f, 22f))
                            return@scale
                        }
                        rotate(-12f, Offset(17f, 21f)) {
                            drawRoundRect(colors.paper, Offset(5f, 6f), Size(24f, 30f), CornerRadius(3f))
                            drawRoundRect(ink, Offset(5f, 6f), Size(24f, 30f), CornerRadius(3f), style = Stroke(1.5f))
                            drawRoundRect(colors.photoCard, Offset(8f, 9f), Size(18f, 20f), CornerRadius(1.5f))
                            drawCircle(ink, 2.3f, Offset(13f, 14f))
                            drawLine(ink, Offset(10f, 25f), Offset(17f, 19f), 1.5f, StrokeCap.Round)
                            drawLine(ink, Offset(17f, 19f), Offset(23f, 25f), 1.5f, StrokeCap.Round)
                        }
                        drawLine(ink, Offset(33f, 32f), Offset(40f, 39f), 4f, StrokeCap.Round)
                        drawCircle(colors.launchCard, 9f, Offset(27f, 26f))
                        drawCircle(ink, 9f, Offset(27f, 26f), style = Stroke(2.2f))
                        drawCircle(ink.copy(alpha = 0.55f), 1.6f, Offset(24f, 23f))
                    }
                }
            }
        }
        val paper = colors.paper.copy(alpha = alpha)
        when {
            material -> Surface(
                onClick = open, modifier = cardButton, border = colors.border,
                shape = cardShape, color = paper, content = cardContent,
            )
            glass -> GlassCard(
                modifier = cardButton, cornerRadius = cardRadius, insideMargin = PaddingValues(0.dp),
                colors = GlassCardDefaults.colors(color = paper), pressFeedbackType = PressFeedbackType.Sink, onClick = open,
            ) { cardContent() }
            else -> MiuixCard(
                modifier = cardButton, cornerRadius = cardRadius, insideMargin = PaddingValues(0.dp),
                colors = CardDefaults.defaultColors(color = paper), pressFeedbackType = PressFeedbackType.Sink, onClick = open,
            ) { cardContent() }
        }
    }

    if (lookupOpen) {
        val context = LocalContext.current
        LaunchedEffect(context) {
            BrowserWarmup.start(context)
            BrowserWarmup.warmDns("https://www.pixiv.net")
        }
        val field = rememberTextFieldState()
        val input = field.text.toString()
        val pid = extractPixivPid(input)
        val invalid = input.isNotBlank() && pid == null
        val lookup: () -> Unit = {
            if (lookupOpen && pid != null) {
                lookupOpen = false
                onLookupPixiv(pid)
            }
        }
        MeowraActionDialog(
            title = stringResource(R.string.pixiv_lookup),
            onDismiss = { lookupOpen = false },
            confirmLabel = stringResource(R.string.pixiv_lookup_search),
            canConfirm = pid != null,
            onConfirm = lookup,
            bottomAligned = true,
        ) {
            MeowraTextField(
                field, stringResource(R.string.pixiv_lookup_input_label), isError = invalid,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), onKeyboardAction = { lookup() },
                supportingText = if (invalid) stringResource(R.string.pixiv_lookup_invalid_input) else null,
            )
        }
    }

    val countStyle = if (material) MaterialTheme.typography.headlineLargeEmphasized else style.title
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 292.dp * LocalDensity.current.fontScale.coerceAtLeast(1f) ||
            launchCount > 9999 || configurationCount > 9999
        ) 1 else 2
        FlowRow(
            Modifier.fillMaxWidth(),
            maxItemsInEachRow = columns,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(2) { index ->
                val configurations = index == 0
                val tint = colors.accent
                val fill = if (configurations) colors.photoCard else colors.launchCard
                val onClick = if (configurations) onOpenConfigurations else onLaunchCountClick
                val shape = when {
                    columns == 1 && configurations -> RoundedCornerShape(16.dp, 16.dp, 6.dp, 6.dp)
                    columns == 1 -> RoundedCornerShape(6.dp, 6.dp, 16.dp, 16.dp)
                    configurations -> RoundedCornerShape(16.dp, 6.dp, 6.dp, 16.dp)
                    else -> RoundedCornerShape(6.dp, 16.dp, 16.dp, 6.dp)
                }
                val card = Modifier.weight(1f).semantics { role = Role.Button }.border(colors.border, shape)
                val content: @Composable () -> Unit = {
                    Column(
                        Modifier.fillMaxWidth().background(
                            Brush.verticalGradient(listOf(Color.White.copy(alpha = (if (colors.dark) 0.035f else 0.24f) * alpha), Color.Transparent)),
                        ).padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        BasicText(
                            stringResource(if (configurations) R.string.home_configuration_count else R.string.home_launch_count),
                            style = labelStyle.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
                        )
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 42.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            BasicText(
                                if (configurations) configurationCount.toString() else launchCount.toString(),
                                Modifier.weight(1f),
                                style = countStyle.copy(
                                    color = colors.ink, fontSize = 33.sp, lineHeight = 38.sp,
                                    letterSpacing = (-1).sp, fontWeight = FontWeight.Bold, shadow = textShadow,
                                ),
                                autoSize = if (columns == 2) TextAutoSize.StepBased(18.sp, 33.sp, 1.sp) else null,
                                maxLines = if (columns == 2) 1 else Int.MAX_VALUE,
                            )
                            Canvas(Modifier.size(40.dp)) {
                                scale(size.width / 40f, pivot = Offset.Zero) {
                                    if (configurations) {
                                        rotate(-14f, Offset(17f, 19f)) {
                                            drawRoundRect(tint.copy(alpha = 0.32f), Offset(4f, 5f), Size(22f, 26f), CornerRadius(2.3f))
                                            drawRoundRect(tint.copy(alpha = 0.68f), Offset(4f, 5f), Size(22f, 26f), CornerRadius(2.3f), style = Stroke(1.2f))
                                        }
                                        rotate(9f, Offset(23f, 22f)) {
                                            drawRoundRect(fill, Offset(12f, 9f), Size(22f, 26f), CornerRadius(2.3f))
                                            drawRoundRect(tint, Offset(12f, 9f), Size(22f, 26f), CornerRadius(2.3f), style = Stroke(1.4f))
                                            drawRoundRect(tint.copy(alpha = 0.2f), Offset(15f, 12f), Size(16f, 16f), CornerRadius(1.5f))
                                            drawCircle(tint, 2f, Offset(19f, 17f))
                                            drawLine(tint, Offset(17f, 26f), Offset(24f, 20f), 1.4f)
                                            drawLine(tint, Offset(24f, 20f), Offset(29f, 24f), 1.4f)
                                        }
                                    } else {
                                        rotate(-10f, Offset(20f, 20f)) {
                                            drawRoundRect(tint.copy(alpha = 0.14f), Offset(4f, 11f), Size(30f, 21f), CornerRadius(3f))
                                            drawRoundRect(tint, Offset(4f, 11f), Size(30f, 21f), CornerRadius(3f), style = Stroke(1.5f))
                                            drawLine(tint, Offset(5f, 12f), Offset(19f, 23f), 1.35f)
                                            drawLine(tint, Offset(19f, 23f), Offset(33f, 12f), 1.35f)
                                            drawLine(tint.copy(alpha = 0.6f), Offset(5f, 31f), Offset(14f, 22f), 1.15f)
                                            drawLine(tint.copy(alpha = 0.6f), Offset(33f, 31f), Offset(24f, 22f), 1.15f)
                                            drawCircle(tint, 2.7f, Offset(19f, 22f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                when {
                    material -> Surface(
                        onClick = onClick, modifier = card, shape = shape,
                        color = fill.copy(alpha = alpha), content = content,
                    )
                    glass -> GlassCard(
                        modifier = card.clip(shape), cornerRadius = 0.dp, insideMargin = PaddingValues(0.dp),
                        colors = GlassCardDefaults.colors(color = fill.copy(alpha = alpha)),
                        pressFeedbackType = PressFeedbackType.Sink, onClick = onClick,
                    ) { content() }
                    else -> MiuixCard(
                        modifier = card.clip(shape), cornerRadius = 0.dp, insideMargin = PaddingValues(0.dp),
                        colors = CardDefaults.defaultColors(color = fill.copy(alpha = alpha)),
                        pressFeedbackType = PressFeedbackType.Sink, onClick = onClick,
                    ) { content() }
                }
            }
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxWidth().background(colors.deviceCard.copy(alpha = alpha), cardShape)
            .border(colors.border, cardShape).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        FlowRow(
            Modifier.fillMaxWidth(),
            maxItemsInEachRow = if (maxWidth < 274.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) 1 else 2,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            repeat(2) { index ->
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    BasicText(
                        stringResource(if (index == 0) R.string.home_running_mode else R.string.home_system_api),
                        style = labelStyle.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    )
                    Spacer(Modifier.height(3.dp))
                    BasicText(
                        if (index == 0) stringResource(when (rootAvailable) {
                            true -> R.string.home_running_mode_root
                            false -> R.string.home_running_mode_normal
                            null -> R.string.home_running_mode_checking
                        }) else stringResource(R.string.home_system_api_value, Build.VERSION.RELEASE, Build.VERSION.SDK_INT),
                        style = style.body.copy(color = colors.ink, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, shadow = textShadow),
                    )
                }
            }
        }
    }
}
