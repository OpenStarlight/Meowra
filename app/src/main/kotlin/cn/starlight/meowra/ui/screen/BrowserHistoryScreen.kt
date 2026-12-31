package cn.starlight.meowra.ui.screen

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.starlight.meowra.R
import cn.starlight.meowra.browser.BrowserWarmup
import cn.starlight.meowra.browser.history.BrowserHistory
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalBackgroundCardAlpha
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.widget.MeowraActionDialog
import cn.starlight.meowra.ui.widget.Os4ControlShadow
import cn.starlight.meowra.ui.widget.TopBarActionButton
import cn.starlight.meowra.ui.widget.postcardBorder
import cn.starlight.meowra.ui.widget.settingContainerColor
import cn.starlight.meowra.ui.widget.withPostcardTint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun BrowserHistoryClearButton(history: BrowserHistory, active: Boolean, backdrop: Backdrop?) {
    val sessions by history.sessions.collectAsState()
    val enabled = active && !sessions.isNullOrEmpty()
    val style = LocalMeowraStyle.current
    val label = stringResource(R.string.browser_history_clear_title)
    var confirming by rememberSaveable { mutableStateOf(false) }
    if (style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        // 顶栏的普通玻璃按钮会在列表回到顶部时隐藏背景
        val size = GlassTopAppBarDefaults.ButtonSize
        val fill = style.postcard?.action ?: GlassTopAppBarDefaults.buttonFill()
        val icon: @Composable () -> Unit = {
            Symbol(
                MiuixIcons.Symbol.Delete, label, Modifier.size(22.dp),
                tint = if (enabled) style.postcard?.onAction ?: style.text else style.secondaryText.copy(alpha = 0.5f),
            )
        }
        if (enabled) GlassFloatingActionButton(
            { confirming = true }, Modifier.postcardBorder(), backdrop = backdrop, size = size, fill = fill,
            material = GlassTopAppBarDefaults.buttonMaterial().withPostcardTint(style.postcard?.action, 0.92f),
            stroke = GlassTopAppBarDefaults.buttonStroke(), shadow = Os4ControlShadow, content = icon,
        ) else MiuixIconButton(
            {}, Modifier.size(size).postcardBorder(), enabled = false,
            backgroundColor = style.postcard?.ink?.copy(alpha = 0.1f) ?: fill, content = icon,
        )
    } else TopBarActionButton(
        label, enabled, materialIcon = R.drawable.ic_config_delete, miuixIcon = MiuixIcons.Symbol.Delete,
    ) { confirming = true }
    if (confirming && enabled) {
        MeowraActionDialog(
            title = label, onDismiss = { confirming = false }, confirmLabel = stringResource(R.string.gallery_search_clear),
            destructive = true, onConfirm = {
                confirming = false
                history.clear()
            },
        ) {
            BasicText(stringResource(R.string.browser_history_clear_message), style = style.body.copy(color = style.text))
        }
    }
}

@Composable
internal fun BrowserHistoryList(
    history: BrowserHistory, state: LazyListState, contentPadding: PaddingValues, modifier: Modifier, onOpen: (String) -> Unit,
) {
    val sessions by history.sessions.collectAsState()
    val style = LocalMeowraStyle.current
    val context = LocalContext.current
    if (!sessions.isNullOrEmpty()) LaunchedEffect(context) { BrowserWarmup.start(context) }
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val dateTime = remember(locale) { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", locale) }
    val zone = ZoneId.systemDefault()
    val measurer = rememberTextMeasurer()
    val caption = style.caption.copy(
        color = style.secondaryText, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.sp, fontFeatureSettings = "tnum",
    )
    val deleteLabel = stringResource(R.string.browser_history_delete_title)
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(modifier, state, contentPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (sessions?.isEmpty() == true) item {
            Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                BasicText(stringResource(R.string.browser_history_empty), style = style.body.copy(color = style.secondaryText))
            }
        }
        items(sessions.orEmpty(), key = { it.id }) { session ->
            val open = { onOpen(session.id) }
            val delete = { deleting = session.id }
            val content: @Composable () -> Unit = {
                Row(
                    Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val preview by produceState<Bitmap?>(null, session.id) {
                        value = withContext(Dispatchers.IO) {
                            if (session.cover.isFile) BitmapFactory.decodeFile(session.cover.path) else null
                        }
                    }
                    Box(
                        Modifier.size(60.dp).clip(RoundedCornerShape(10.dp)).background(style.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        val bitmap = preview
                        if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Symbol(MiuixIcons.Symbol.Image, null, Modifier.size(22.dp), tint = style.secondaryText)
                        BasicText(
                            pluralStringResource(R.plurals.browser_history_pages, session.pageCount, session.pageCount),
                            Modifier.align(Alignment.BottomEnd).padding(3.dp)
                                .background(Color.Black.copy(alpha = 0.64f), RoundedCornerShape(5.dp))
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            style = style.caption.copy(color = Color.White, fontSize = 10.sp, lineHeight = 12.sp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BoxWithConstraints(Modifier.weight(1f)) {
                        val start = remember(session, zone, dateTime) { dateTime.format(Instant.ofEpochMilli(session.startedAt).atZone(zone)) }
                        val end = remember(session, zone, dateTime) { dateTime.format(Instant.ofEpochMilli(session.endedAt).atZone(zone)) }
                        val time = stringResource(R.string.browser_history_time_range, start, end)
                        val width = remember(time, caption, measurer) { measurer.measure(time, caption, softWrap = false).size.width }
                        val details = if (width <= constraints.maxWidth) caption else {
                            caption.copy(fontSize = (13f * (constraints.maxWidth - 2) / width).coerceAtLeast(8f).sp)
                        }
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            BasicText(
                                session.title, style = style.body.copy(color = style.text, fontWeight = FontWeight.SemiBold),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            BasicText(time, style = details, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            BasicText(
                                Formatter.formatShortFileSize(context, session.size).replace("kB", "KB"),
                                style = details, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            val radius = 20.dp
            when {
                style.appearance == Appearance.Material -> {
                    val shape = RoundedCornerShape(radius)
                    Surface(
                        Modifier.fillMaxWidth().postcardBorder(shape), shape = shape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = LocalBackgroundCardAlpha.current),
                    ) {
                        Box(Modifier.combinedClickable(role = Role.Button, onLongClickLabel = deleteLabel, onLongClick = delete, onClick = open)) {
                            content()
                        }
                    }
                }
                style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> GlassCard(
                    Modifier.fillMaxWidth().postcardBorder(radius), cornerRadius = radius, insideMargin = PaddingValues(0.dp),
                    colors = GlassCardDefaults.colors(color = style.settingContainerColor()),
                    pressFeedbackType = PressFeedbackType.Sink, onClick = open, onLongPress = delete,
                ) { content() }
                else -> MiuixCard(
                    Modifier.fillMaxWidth().postcardBorder(radius), cornerRadius = radius, insideMargin = PaddingValues(0.dp),
                    colors = CardDefaults.defaultColors(color = style.settingContainerColor()),
                    pressFeedbackType = PressFeedbackType.Sink, onClick = open, onLongPress = delete,
                ) { content() }
            }
        }
    }
    sessions?.find { it.id == deleting }?.let { session ->
        MeowraActionDialog(
            title = deleteLabel, onDismiss = { deleting = null }, confirmLabel = stringResource(R.string.config_action_delete),
            destructive = true, onConfirm = {
                deleting = null
                history.delete(session)
            },
        ) {
            BasicText(stringResource(R.string.browser_history_delete), style = style.body.copy(color = style.text))
        }
    }
}
