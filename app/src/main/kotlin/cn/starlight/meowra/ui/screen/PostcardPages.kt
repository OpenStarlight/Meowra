package cn.starlight.meowra.ui.screen

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.HomePostcardColors
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.MeowraPage
import cn.starlight.meowra.ui.widget.Os4ControlShadow
import cn.starlight.meowra.ui.widget.SettingGroup
import cn.starlight.meowra.ui.widget.SettingRow
import cn.starlight.meowra.ui.widget.postcardBorder
import cn.starlight.meowra.ui.widget.settingContainerColor
import cn.starlight.meowra.ui.widget.withPostcardTint
import top.yukonga.miuix.kmp.basic.FloatingActionButton as MiuixFloatingActionButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButton
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButtonDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Next
import top.yukonga.miuix.kmp.icon.symbol.OpenWithOtherApp
import top.yukonga.miuix.kmp.icon.symbol.Rocket
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PageAddButton(
    label: String,
    onClick: () -> Unit,
    journal: HomePostcardColors?,
    backdrop: Backdrop?,
    modifier: Modifier,
) {
    val appearance = LocalMeowraStyle.current.appearance
    val button = modifier.size(56.dp).postcardBorder()
    if (appearance == Appearance.Material) {
        FloatingActionButton(
            onClick, button, shape = CircleShape,
            containerColor = journal?.action ?: FloatingActionButtonDefaults.containerColor,
            contentColor = journal?.onAction ?: MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Icon(painterResource(R.drawable.ic_config_add), label)
        }
    } else {
        val fill = journal?.action ?: MiuixTheme.colorScheme.primary
        val content: @Composable () -> Unit = {
            Symbol(MiuixIcons.Symbol.Add, label, Modifier.size(28.dp), tint = journal?.onAction ?: MiuixTheme.colorScheme.onPrimary)
        }
        if (appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val material = GlassFloatingActionButtonDefaults.material()
            GlassFloatingActionButton(
                onClick, button, backdrop = backdrop, size = 56.dp, fill = fill,
                material = material.withPostcardTint(journal?.action, 0.92f),
                shadow = Os4ControlShadow, content = content,
            )
        } else {
            MiuixFloatingActionButton(
                onClick, button, containerColor = fill, minWidth = 56.dp, minHeight = 56.dp, content = content,
            )
        }
    }
}

@Composable
internal fun PostcardEmpty(colors: HomePostcardColors, albums: Boolean, onCreate: () -> Unit) {
    val style = LocalMeowraStyle.current
    val action = stringResource(if (albums) R.string.gallery_create else R.string.config_create)
    Column(
        Modifier.widthIn(max = 340.dp).fillMaxWidth().clip(style.panelShape).background(colors.paper)
            .border(colors.border, style.panelShape)
            .clickable(role = Role.Button, onClickLabel = action, onClick = onCreate).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BasicText(stringResource(if (albums) R.string.gallery_empty else R.string.config_empty),
            style = style.body.copy(color = colors.ink, fontWeight = FontWeight.Bold))
        BasicText(action, Modifier.border(colors.border, CircleShape).background(colors.action, CircleShape).padding(horizontal = 18.dp, vertical = 10.dp),
            style = style.caption.copy(color = colors.onAction, fontWeight = FontWeight.Bold))
    }
}

// 胶带画在封面裁切层外，预留的上沿也跟随卡片一起拖动
internal fun Modifier.albumTape(colors: HomePostcardColors, albumId: String) = drawWithCache {
    val tilted = (albumId.hashCode() and 1) == 0
    val tape = Size(minOf(56.dp.toPx(), size.width * 0.78f), 15.dp.toPx())
    val left = (size.width - tape.width) / 2
    val top = 6.dp.toPx()
    val anchor = Offset(size.width / 2, top + tape.height / 2)
    val pin = Path().apply {
        moveTo(-2.5f, -4f)
        cubicTo(-2.4f, -5.2f, 2.4f, -5.3f, 2.5f, -4.1f)
        quadraticTo(2.7f, -3.2f, 1.55f, -2.8f)
        lineTo(1.65f, -0.65f)
        quadraticTo(3.1f, 0.2f, 3.15f, 1.4f)
        cubicTo(3.1f, 2.5f, -3.1f, 2.5f, -3.1f, 1.5f)
        quadraticTo(-3.2f, 0.4f, -1.6f, -0.55f)
        lineTo(-1.55f, -2.75f)
        quadraticTo(-2.6f, -3f, -2.5f, -4f)
        close()
    }
    val litSide = Path().apply {
        moveTo(-1.6f, -2.8f)
        quadraticTo(-0.7f, -2.5f, 0.4f, -2.6f)
        lineTo(0.5f, -0.45f)
        quadraticTo(1.8f, 0.2f, 2.1f, 1.1f)
        quadraticTo(-0.4f, 1.7f, -3f, 1.1f)
        quadraticTo(-2.8f, 0.2f, -1.6f, -0.55f)
        close()
    }
    val ink = colors.ink.copy(alpha = 0.85f)
    val highlight = if (colors.dark) colors.action else colors.paper
    val fill = if (colors.dark) lerp(colors.paper, colors.action, 0.6f) else colors.action
    val shade = lerp(fill, if (colors.dark) colors.paper else colors.ink, 0.48f)
    val shadow = if (colors.dark) Color.Black.copy(alpha = 0.32f) else colors.ink.copy(alpha = 0.2f)
    val outline = Stroke(0.8f, join = StrokeJoin.Round)
    val pixel = 1.dp.toPx()
    onDrawWithContent {
        drawContent()
        rotate(if (tilted) -5f else 5f, anchor) {
            drawRect(Color.Black.copy(alpha = 0.10f), Offset(left, top + 1.dp.toPx()), tape)
            drawRect((if (tilted) colors.photoCard else colors.launchCard).copy(alpha = 0.94f), Offset(left, top), tape)
            clipRect(left, top, left + tape.width, top + tape.height) {
                val step = tape.width / 7
                repeat(7) { i ->
                    drawLine(colors.accent.copy(alpha = 0.16f), Offset(left + i * step, top + tape.height),
                        Offset(left + (i + 1) * step, top), 3.dp.toPx())
                }
            }
            drawRect(colors.outline, Offset(left, top), tape, style = Stroke(0.7.dp.toPx()))
        }
        withTransform({
            translate(anchor.x, anchor.y)
            rotate(if (tilted) -21f else 19f, Offset.Zero)
            scale(pixel, pixel, Offset.Zero)
        }) {
            translate(1.2f, 1.45f) { drawPath(pin, shadow) }
            drawOval(shadow, Offset(-0.92f, 4.45f), Size(2.25f, 0.94f))
            drawLine(ink, Offset(0f, 1.8f), Offset(-0.15f, 4.9f), 0.9f, StrokeCap.Round)
            drawPath(pin, shade)
            drawPath(litSide, fill)
            drawOval(highlight, Offset(-2.4f, -4.9f), Size(4.8f, 1.55f))
            drawLine(highlight.copy(alpha = 0.84f), Offset(-1.88f, 0.55f), Offset(-1.23f, -0.06f), 0.57f, StrokeCap.Round)
            drawPath(pin, ink, style = outline)
        }
    }
}.padding(top = 12.dp)

private class SettingsLink(val page: MeowraPage, val summary: Int, val icon: VariableSymbol? = null, val drawable: Int? = null)

@Composable
internal fun SettingsLinks(version: String, navigate: (MeowraPage) -> Unit) {
    val style = LocalMeowraStyle.current
    val colors = style.postcard
    val material = if (style.appearance == Appearance.Material) MaterialTheme.colorScheme else null
    val secondary = material?.onSurfaceVariant ?: MiuixTheme.colorScheme.onSurfaceVariantSummary
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val next = Modifier.size(16.dp).rotate(if (rtl) 180f else 0f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 280.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) 1 else 2
        val rows = remember(columns) {
            listOf(
                SettingsLink(MeowraPage.BrowserSettings, R.string.browser_settings_summary, drawable = R.drawable.ic_settings_browser),
                SettingsLink(MeowraPage.GallerySettings, R.string.gallery_settings_summary, drawable = R.drawable.ic_nav_gallery),
                SettingsLink(MeowraPage.ExtensionSettings, R.string.extension_settings_summary, MiuixIcons.Symbol.Rocket),
                SettingsLink(MeowraPage.HookSettings, R.string.hook_settings_summary, MiuixIcons.Symbol.OpenWithOtherApp),
            ).chunked(columns)
        }
        val panel = colors?.photoCard ?: style.settingContainerColor()
        val iconBackground = colors?.paper ?: material?.tertiaryContainer ?: style.text.copy(alpha = 0.06f)
        val icon = colors?.accent ?: material?.onTertiaryContainer ?: style.text
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            rows.forEachIndexed { row, pages ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    pages.forEachIndexed { column, link ->
                        val diagonal = (row + column) % 2 == 0
                        val paper = if (diagonal) panel else colors?.launchCard ?: panel
                        val shape = RoundedCornerShape(
                            topStart = if (row == 0 && column == 0) 20.dp else 6.dp,
                            topEnd = if (row == 0 && column == pages.lastIndex) 20.dp else 6.dp,
                            bottomEnd = if (row == rows.lastIndex && column == pages.lastIndex) 20.dp else 6.dp,
                            bottomStart = if (row == rows.lastIndex && column == 0) 20.dp else 6.dp,
                        )
                        Column(Modifier.weight(1f).fillMaxHeight().clip(shape).background(paper)
                            .postcardBorder(shape)
                            .clickable(role = Role.Button) { navigate(link.page) }.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                Box(Modifier.rotate(if (diagonal != rtl) -6f else 6f).size(38.dp)
                                    .background(iconBackground, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                    if (link.drawable != null) Icon(painterResource(link.drawable), null, Modifier.size(23.dp), tint = icon)
                                    else Symbol(checkNotNull(link.icon), null, Modifier.size(23.dp), tint = icon)
                                }
                                Symbol(MiuixIcons.Symbol.Next, null, next, tint = colors?.accent ?: secondary)
                            }
                            BasicText(link.page.title(), style = style.body.copy(color = style.text, fontWeight = FontWeight.Bold))
                            BasicText(stringResource(link.summary), style = style.caption.copy(
                                color = colors?.ink?.copy(alpha = 0.78f) ?: secondary, fontSize = 13.sp, lineHeight = 18.sp))
                        }
                    }
                }
            }
        }
    }
    SettingGroup {
        SettingRow(
            R.string.settings_about, 0, 1, icon = MiuixIcons.Symbol.Info,
            summary = stringResource(R.string.settings_about_summary),
            onClick = { navigate(MeowraPage.About) },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        version, Modifier.widthIn(max = 108.dp),
                        style = style.caption.copy(color = colors?.accent ?: secondary,
                            fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.End),
                    )
                    Symbol(MiuixIcons.Symbol.Next, null, next, tint = style.secondaryText)
                }
            },
        )
    }
}
