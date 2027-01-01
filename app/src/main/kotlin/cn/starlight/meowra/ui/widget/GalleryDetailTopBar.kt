package cn.starlight.meowra.ui.widget

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.LocalMeowraStyle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun GalleryDetailTopBar(
    title: String,
    subtitle: String,
    navigationIcon: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    backdrop: Backdrop? = null,
    transparentContainer: Boolean = false,
    titlePage: Int? = null,
    titleEndPadding: () -> Dp = { 68.dp },
) {
    val style = LocalMeowraStyle.current
    val modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
    val containerColor = if (transparentContainer) Color.Transparent else style.background
    if (style.appearance == Appearance.Material) {
        TopAppBar(
            title = {
                GalleryChangingLabel(titlePage, title) {
                    Text(it, Modifier.semantics { heading() }, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            subtitle = {
                GalleryChangingLabel(titlePage, subtitle) {
                    if (it.isNotEmpty()) Text(it, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            modifier = modifier,
            navigationIcon = navigationIcon,
            actions = actions,
            titleHorizontalAlignment = Alignment.Start,
            windowInsets = WindowInsets(0, 0, 0, 0),
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = containerColor, subtitleContentColor = style.secondaryText,
            ),
        )
    } else {
        val spacedActions: @Composable RowScope.() -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
        }
        val textStyles = MiuixTheme.textStyles
        MiuixTheme(textStyles = textStyles.copy(
            title3 = textStyles.title3.copy(fontSize = 18.sp),
            body2 = textStyles.body2.copy(fontSize = 12.sp),
        )) {
            Box(modifier) {
                val nativeTitle = if (titlePage == null) title else ""
                val nativeSubtitle = if (titlePage == null) subtitle else ""
                if (style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    GlassTopAppBar(
                        title = nativeTitle, subtitle = nativeSubtitle, expandable = false,
                        navigationIcon = navigationIcon, actions = spacedActions, backdrop = backdrop,
                        bandBrush = GlassTopAppBarDefaults.bandBrush(containerColor),
                        buttonShadow = Os4ControlShadow,
                        defaultWindowInsetsPadding = false, centerObstructionStart = Dp.Infinity,
                    )
                } else {
                    SmallTopAppBar(
                        title = nativeTitle, subtitle = nativeSubtitle, navigationIcon = navigationIcon, actions = spacedActions,
                        color = containerColor, subtitleColor = style.secondaryText,
                        defaultWindowInsetsPadding = false, centerObstructionStart = Dp.Infinity,
                    )
                }
                if (titlePage != null) {
                    Box(Modifier.matchParentSize().padding(start = 68.dp, end = titleEndPadding()), contentAlignment = Alignment.CenterStart) {
                        GalleryChangingLabel(titlePage, title to subtitle) { (name, detail) ->
                            Column {
                                MiuixText(
                                    name, Modifier.semantics { heading() }, color = MiuixTheme.colorScheme.onSurface,
                                    fontSize = MiuixTheme.textStyles.title3.fontSize, fontWeight = FontWeight.Medium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                if (detail.isNotEmpty()) {
                                    MiuixText(detail, color = style.secondaryText, style = MiuixTheme.textStyles.body2,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> GalleryChangingLabel(page: Int?, value: T, content: @Composable (T) -> Unit) {
    if (page == null) {
        content(value)
        return
    }
    val distance = with(LocalDensity.current) { 24.dp.roundToPx() }
    val layoutSign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    AnimatedContent(
        targetState = page to value,
        modifier = Modifier.clipToBounds(),
        contentKey = { it.second },
        transitionSpec = {
            val direction = targetState.first.compareTo(initialState.first) * layoutSign
            ((slideInHorizontally(tween(180)) { distance * direction } + fadeIn(tween(180))) togetherWith
                (slideOutHorizontally(tween(180)) { -distance * direction } + fadeOut(tween(180)))).using(null)
        },
        label = "Gallery label",
    ) { content(it.second) }
}
