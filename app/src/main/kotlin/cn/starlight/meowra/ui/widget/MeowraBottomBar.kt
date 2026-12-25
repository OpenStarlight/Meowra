package cn.starlight.meowra.ui.widget

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.BottomBarSettings
import cn.starlight.meowra.ui.LocalBackgroundCardAlpha
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.MeowraMainPages
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarDefaults
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec

internal fun Modifier.topBarBlur(backdrop: Backdrop?, surface: Color, extended: Boolean = false): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backdrop != null) {
        barBlur(backdrop, surface, ProgressiveBlur.Top.copy(startFraction = if (extended) 0.5f else 0.3f, curve = 0.6f))
    } else this

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Modifier.barBlur(
    backdrop: Backdrop,
    surface: Color,
    gradient: ProgressiveBlur,
    shape: Shape = RectangleShape,
): Modifier = progressiveTextureBlur(
    backdrop = backdrop,
    shape = shape,
    blurRadius = 28f,
    gradient = gradient,
    colors = if (surface == Color.Transparent) BlurColors()
    else BlurColors(blendColors = listOf(BlendColorEntry(color = surface.copy(alpha = 0.45f)))),
)

@Composable
internal fun Modifier.bottomBarSurface(backdrop: Backdrop?, surface: Color, shape: Shape = RectangleShape): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backdrop != null) {
        barBlur(backdrop, surface, ProgressiveBlur.Bottom, shape)
    } else background(surface.copy(alpha = minOf(0.86f, LocalBackgroundCardAlpha.current)), shape)

@Composable
internal fun MeowraBottomBar(
    modifier: Modifier,
    settings: BottomBarSettings,
    backdrop: Backdrop?,
    selectedIndex: Int,
    requestedIndex: Int?,
    floatingBottom: Dp,
    pageProgress: () -> Float,
    onSelect: (Int) -> Unit,
) {
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    val postcard = style.postcard
    val labels = MeowraMainPages.map { it.title() }
    val icons = listOf(
        ImageVector.vectorResource(R.drawable.ic_nav_home),
        ImageVector.vectorResource(R.drawable.ic_nav_configurations),
        ImageVector.vectorResource(R.drawable.ic_nav_gallery),
        ImageVector.vectorResource(R.drawable.ic_nav_settings),
    )
    val inset = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
    val supportsEffects = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backdrop != null && isRuntimeShaderSupported()
    val glass = supportsEffects && settings.glass
    val floating = settings.floating
    val blur = supportsEffects && settings.blur
    val nativeOs4 = supportsEffects && style.appearance == Appearance.MiuixGlass && !glass
    val nativeFloating = floating && nativeOs4
    val activeIndex = requestedIndex ?: selectedIndex
    val surface = if (material) {
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        MiuixTheme.colorScheme.surfaceContainer
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        if (floating && (!material || glass) && !nativeFloating) {
            VerticalFloatingBar(
                modifier = Modifier.padding(horizontal = 28.dp).padding(bottom = floatingBottom),
                backdrop = backdrop,
                glass = glass,
                blur = blur,
                surface = if (material) MaterialTheme.colorScheme.surfaceContainerHigh else surface,
                labelStyle = (if (material) MaterialTheme.typography.labelSmall else MiuixTheme.textStyles.footnote2)
                    .copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Normal),
                labels = labels,
                icons = icons,
                selectedIndex = selectedIndex,
                pageProgress = pageProgress,
                onSelect = onSelect,
            )
        } else if (nativeOs4 || glass) {
            val glassShape = remember { GlassShape(0.dp) }
            val dark = style.background.luminance() < 0.5f
            val items = remember(icons, labels) {
                icons.mapIndexed { index, icon -> GlassNavigationItem(icon, labels[index]) }
            }
            val blurSource = if (blur) rememberLayerBackdrop() else null
            // 渐进模糊已混入底色，玻璃只保留折射和明暗
            val panel = when {
                blur -> GlassMaterials.puredThinGlass(dark).copy(blurRadius = 0.dp, third = null)
                glass -> GlassMaterials.puredThinGlass(dark).copy(blurRadius = 4.dp).withPostcardTint(postcard?.photoCard, 0.24f)
                else -> GlassNavigationBarDefaults.material().withPostcardTint(postcard?.photoCard, 0.24f)
            }
            Box(
                if (nativeFloating) Modifier.widthIn(max = 440.dp).fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = floatingBottom)
                else Modifier.fillMaxWidth(),
            ) {
                if (blurSource != null && backdrop != null) {
                    Box(
                        Modifier.matchParentSize().then(if (nativeFloating) Modifier.alpha(0f) else Modifier)
                            .layerBackdrop(blurSource).barBlur(
                                backdrop, surface, ProgressiveBlur.Bottom,
                                if (nativeFloating) CircleShape else RectangleShape,
                            ),
                    )
                }
                if (nativeFloating) {
                    GlassNavigationBar(
                        items = items,
                        selectedIndex = activeIndex,
                        onSelect = onSelect,
                        backdrop = blurSource ?: backdrop,
                        modifier = Modifier.fillMaxWidth().postcardBorder(),
                        defaultWindowInsetsPadding = false,
                        style = GlassDefaults.style(dark),
                        shadow = Os4TabShadow,
                        material = panel,
                        indicatorColor = postcard?.accent?.copy(alpha = 0.16f) ?: GlassNavigationBarDefaults.indicatorColor(),
                        indicatorPressedColor = postcard?.accent?.copy(alpha = 0.26f) ?: GlassNavigationBarDefaults.indicatorPressedColor(),
                        selectedColor = if (postcard != null || MiuixTheme.isDynamicColor) style.primary else style.text,
                    )
                } else {
                    val textStyles = MiuixTheme.textStyles
                    val labelStyle = if (material) textStyles.footnote2.copy(
                        fontFamily = MaterialTheme.typography.labelSmall.fontFamily, fontWeight = FontWeight.Normal,
                    ) else textStyles.footnote2
                    MiuixTheme(colors = MiuixTheme.colorScheme, textStyles = textStyles.copy(footnote2 = labelStyle)) {
                        GlassNavigationBar(
                            items = items,
                            selectedIndex = if (material || nativeOs4) activeIndex else selectedIndex,
                            onSelect = onSelect,
                            backdrop = blurSource ?: backdrop,
                            modifier = Modifier.fillMaxWidth().windowInsetsPadding(inset),
                            defaultWindowInsetsPadding = false,
                            style = GlassDefaults.style(dark),
                            shape = glassShape,
                            stroke = null,
                            shadow = null,
                            height = 64.dp,
                            material = panel,
                            indicatorColor = style.primary.copy(alpha = 0.15f),
                            indicatorPressedColor = style.primary.copy(alpha = if (glass) 0.2f else 0.25f),
                            selectedColor = style.primary,
                            unselectedColor = style.text,
                        )
                    }
                }
            }
        } else if (material && floating) {
            val palette = MaterialTheme.colorScheme
            val labelStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Normal)
            val measurer = rememberTextMeasurer()
            val labelWidth = with(LocalDensity.current) {
                remember(measurer, labels, labelStyle) {
                    labels.maxOf { measurer.measure(it, style = labelStyle, maxLines = 1, softWrap = false).size.width }.toDp()
                }
            }
            BoxWithConstraints(
                Modifier.padding(horizontal = 24.dp).windowInsetsPadding(inset).padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                val baseWidth = minOf(maxWidth, 52.dp * labels.size + 16.dp + 4.dp * labels.lastIndex)
                val labelSpace = minOf(labelWidth + 8.dp, (maxWidth - baseWidth).coerceAtLeast(0.dp))
                // 点击时直接在起点和终点间分配标签宽度，横滑时跟随页面
                val labelEdges = List(labels.lastIndex) { index ->
                    animateFloatAsState(
                        targetValue = if (index < activeIndex) 0f else 1f,
                        animationSpec = if (requestedIndex == null) snap() else PagerNavigationSpringSpec,
                        visibilityThreshold = 0.001f,
                    )
                }
                fun labelOffset(index: Int): Float = when {
                    index == 0 -> 0f
                    index == labels.size -> 1f
                    requestedIndex == null -> (index - pageProgress()).coerceIn(0f, 1f)
                    else -> labelEdges[index - 1].value.coerceIn(0f, 1f)
                }
                Row(
                    Modifier.width(baseWidth + labelSpace)
                        .shadow(6.dp, CircleShape, clip = false)
                        .bottomBarSurface(backdrop.takeIf { blur }, surface, CircleShape).postcardBorder()
                        .clip(CircleShape).height(64.dp).padding(horizontal = 8.dp).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    icons.forEachIndexed { index, icon ->
                        val expansion: () -> Float = {
                            (labelOffset(index + 1) - labelOffset(index)).coerceIn(0f, 1f)
                        }
                        Row(
                            Modifier.height(48.dp)
                                .layout { measurable, constraints ->
                                    val available = ((baseWidth + labelSpace).roundToPx() - 2 * 8.dp.roundToPx() -
                                        labels.lastIndex * 4.dp.roundToPx()).coerceAtLeast(0)
                                    val extra = minOf(labelSpace.roundToPx(), available)
                                    val base = available - extra
                                    val before = (labelOffset(index) * extra).roundToInt()
                                    val after = (labelOffset(index + 1) * extra).roundToInt()
                                    val width = (base / labels.size + (if (index < base % labels.size) 1 else 0) + after - before)
                                        .coerceIn(constraints.minWidth, constraints.maxWidth)
                                    val item = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                                    layout(item.width, item.height) { item.placeRelative(0, 0) }
                                }
                                .clip(CircleShape).drawBehind { drawRect(style.primary.copy(alpha = 0.18f * expansion())) }
                                .selectable(index == activeIndex, role = Role.Tab, onClick = { onSelect(index) })
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                icon, labels[index], Modifier.size(24.dp),
                                tint = lerp(palette.onSurfaceVariant, style.primary, expansion()),
                            )
                            if (labelSpace > 8.dp) {
                                Box(Modifier.weight(1f).clipToBounds().clearAndSetSemantics { }) {
                                    Text(
                                        labels[index],
                                        Modifier.wrapContentWidth(Alignment.Start, unbounded = true)
                                            .width(labelSpace).padding(start = 8.dp)
                                            .graphicsLayer { alpha = ((expansion() - 0.35f) / 0.65f).coerceIn(0f, 1f) },
                                        style = labelStyle, color = style.primary,
                                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxWidth().bottomBarSurface(backdrop.takeIf { blur }, surface).windowInsetsPadding(inset)) {
                if (material) {
                    val colors = ShortNavigationBarItemDefaults.colors(
                        selectedIndicatorColor = style.primary.copy(alpha = 0.16f), selectedIconColor = style.primary,
                        selectedTextColorTopIconPosition = style.primary,
                    )
                    ShortNavigationBar(containerColor = Color.Transparent, windowInsets = WindowInsets(0, 0, 0, 0)) {
                        icons.forEachIndexed { index, icon ->
                            ShortNavigationBarItem(
                                selected = activeIndex == index,
                                onClick = { onSelect(index) },
                                icon = { Icon(icon, contentDescription = null) },
                                label = { Text(labels[index], fontWeight = FontWeight.Normal) },
                                iconPosition = NavigationItemIconPosition.Top,
                                colors = colors,
                            )
                        }
                    }
                } else {
                    NavigationBar(color = Color.Transparent, showDivider = true, defaultWindowInsetsPadding = false) {
                        icons.forEachIndexed { index, icon ->
                            NavigationBarItem(
                                selectedIndex == index, { onSelect(index) }, icon, labels[index],
                                colors = NavigationBarDefaults.navigationBarItemColors(selectedContentColor = style.primary),
                            )
                        }
                    }
                }
            }
        }
    }
}
