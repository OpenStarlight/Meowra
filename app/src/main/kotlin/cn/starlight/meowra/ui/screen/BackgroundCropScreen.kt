package cn.starlight.meowra.ui.screen

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import cn.starlight.meowra.gallery.GalleryCoverAspect
import cn.starlight.meowra.ui.Appearance
import cn.starlight.meowra.ui.BackgroundCrop
import cn.starlight.meowra.ui.BackgroundCropRatio
import cn.starlight.meowra.ui.LocalMeowraStyle
import cn.starlight.meowra.ui.widget.MeowraIconButton
import cn.starlight.meowra.ui.widget.Os4ControlShadow
import cn.starlight.meowra.ui.widget.PhotoCropPreview
import cn.starlight.meowra.ui.widget.TopBarActionButton
import cn.starlight.meowra.ui.widget.postcardBorder
import cn.starlight.meowra.util.backgroundPicture
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixProgressIndicator
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TopAppBar as MiuixTopAppBar
import top.yukonga.miuix.kmp.glass.GlassScrollableTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close
import top.yukonga.miuix.kmp.icon.symbol.Reset
import top.yukonga.miuix.kmp.icon.symbol.RotateLeft
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun BackgroundCropScreen(
    image: Bitmap?,
    failed: Boolean,
    initialCrop: BackgroundCrop,
    viewport: IntSize,
    onBack: () -> Unit,
    albumCover: Boolean = false,
    photoEditor: Boolean = false,
    saving: Boolean = false,
    onApply: (BackgroundCrop) -> Unit,
) {
    val style = LocalMeowraStyle.current
    val material = style.appearance == Appearance.Material
    val postcard = style.postcard
    val glass = style.appearance == Appearance.MiuixGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var crop by rememberSaveable(stateSaver = listSaver(
        save = {
            listOf(it.x, it.y, it.zoom, it.turns.toFloat(), it.ratio.ordinal.toFloat()) +
                it.selection?.let { rect -> listOf(rect.left, rect.top, rect.right, rect.bottom) }.orEmpty()
        },
        restore = {
            BackgroundCrop(
                it[0], it[1], it[2], it.getOrNull(3)?.toInt() ?: 0,
                BackgroundCropRatio.entries.getOrNull(it.getOrNull(4)?.toInt() ?: 0) ?: BackgroundCropRatio.Screen,
                if (it.size == 9) Rect(it[5], it[6], it[7], it[8]) else null,
            )
        },
    )) { mutableStateOf(if (photoEditor) initialCrop.copy(ratio = BackgroundCropRatio.Free) else initialCrop) }
    val title = stringResource(when {
        albumCover -> R.string.gallery_cover_crop
        photoEditor -> R.string.gallery_photo_edit_title
        else -> R.string.background_crop
    })
    val description = stringResource(if (photoEditor) R.string.gallery_photo_edit_crop_hint else R.string.background_crop_hint)
    val photoFrame = if (photoEditor && image != null) {
        crop.selection ?: BackgroundCrop(turns = crop.turns).area(image, crop.ratio.aspect.takeIf { it > 0f } ?: crop.imageAspect(image))
    } else null
    val back: @Composable () -> Unit = {
        CropIconButton(MiuixIcons.Symbol.Close, android.R.string.cancel, !saving, onBack)
    }
    val actions: @Composable RowScope.() -> Unit = {
        TopBarActionButton(stringResource(R.string.background_crop_apply), enabled = image != null && !saving) {
            onApply(if (photoFrame != null && image != null) crop.copy(selection = crop.photoSelection(image, photoFrame)) else crop)
        }
    }
    Column(Modifier.fillMaxSize().background(style.background)) {
        if (material) {
            TopAppBar(title = { Text(title, Modifier.padding(start = 6.dp)) }, subtitle = {}, navigationIcon = back, actions = actions)
        } else if (glass) {
            GlassTopAppBar(
                title = title, isContentScrolled = false, expandable = false, navigationIcon = back, actions = actions,
                buttonShadow = Os4ControlShadow, centerObstructionStart = Dp.Infinity,
            )
        } else {
            MiuixTopAppBar(title = title, navigationIcon = back, expandable = false, actions = actions, centerObstructionStart = Dp.Infinity)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            if (image != null && photoFrame != null) {
                val ratio = crop.imageAspect(image)
                PhotoCropPreview(
                    image, crop, photoFrame, saving, description,
                    Modifier.widthIn(max = maxHeight * ratio).fillMaxWidth().aspectRatio(ratio).clipToBounds(),
                    onChange = { crop = it },
                )
            } else if (image != null) {
                val ratio = when {
                    albumCover -> GalleryCoverAspect
                    crop.ratio.aspect > 0f -> crop.ratio.aspect
                    viewport.height > 0 && viewport.width > 0 -> viewport.width.toFloat() / viewport.height
                    else -> 9f / 16f
                }
                Box(
                    Modifier.widthIn(max = maxHeight * ratio).fillMaxWidth().aspectRatio(ratio)
                        .clip(RoundedCornerShape(if (material) 28.dp else 20.dp))
                        .background(Color.Black).semantics { contentDescription = description }
                        .pointerInput(image, ratio, crop.turns, saving) {
                            if (saving) return@pointerInput
                            detectTransformGestures { centroid, pan, zoomChange, _ ->
                                val aspect = size.width.toFloat() / size.height
                                val previous = crop.area(image, aspect)
                                val zoom = (crop.zoom * zoomChange).coerceIn(1f, 6f)
                                val fractionX = centroid.x / size.width - 0.5f
                                val fractionY = centroid.y / size.height - 0.5f
                                val nextWidth = previous.width * crop.zoom / zoom
                                val nextHeight = previous.height * crop.zoom / zoom
                                val next = crop.copy(
                                    x = previous.center.x + fractionX * (previous.width - nextWidth) - pan.x / size.width * nextWidth,
                                    y = previous.center.y + fractionY * (previous.height - nextHeight) - pan.y / size.height * nextHeight,
                                    zoom = zoom,
                                )
                                val center = next.area(image, aspect).center
                                crop = next.copy(x = center.x, y = center.y)
                            }
                        }
                        .drawWithContent {
                            drawContent()
                            val gridColor = Color.White.copy(alpha = 0.35f)
                            for (index in 1..2) {
                                val x = size.width * index / 3f
                                val y = size.height * index / 3f
                                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                            }
                            val tip = minOf(size.width, size.height) * 0.13f
                            val inset = 9.dp.toPx()
                            for (corner in 0..3) {
                                val dx = if (corner % 2 == 0) 1f else -1f
                                val dy = if (corner < 2) 1f else -1f
                                val x = if (dx > 0f) inset else size.width - inset
                                val y = if (dy > 0f) inset else size.height - inset
                                val start = Offset(x, y)
                                drawLine(Color.White, start, Offset(x + dx * tip, y), 2.dp.toPx(), StrokeCap.Round)
                                drawLine(Color.White, start, Offset(x, y + dy * tip), 2.dp.toPx(), StrokeCap.Round)
                            }
                        }
                        .backgroundPicture(image) { crop },
                )
            } else if (failed) {
                val error = stringResource(R.string.background_read_failed)
                if (material) Text(error) else MiuixText(error, color = style.text)
            } else if (material) CircularWavyProgressIndicator() else MiuixProgressIndicator()
        }
        val controls: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (material) Text(description, style = style.caption, color = style.secondaryText)
                else MiuixText(description, style = style.caption, color = style.secondaryText)
                if (!albumCover) {
                    val fixedRatios = BackgroundCropRatio.entries.filter { it != BackgroundCropRatio.Free }
                    val ratios = if (photoEditor) listOf(BackgroundCropRatio.Free) + fixedRatios else fixedRatios
                    val selectRatio: (BackgroundCropRatio) -> Unit = { ratio ->
                        if (!saving && ratio != crop.ratio) {
                            crop = crop.copy(ratio = ratio, selection = photoFrame.takeIf { ratio == BackgroundCropRatio.Free })
                        }
                    }
                    val labels = ratios.map { ratio ->
                        when (ratio) {
                            BackgroundCropRatio.Free -> stringResource(R.string.gallery_photo_edit_free)
                            BackgroundCropRatio.Screen -> stringResource(if (photoEditor) R.string.gallery_photo_edit_original else R.string.background_crop_screen)
                            else -> ratio.label
                        }
                    }
                    if (glass && image != null) {
                        GlassScrollableTabRow(
                            tabs = labels, selectedIndex = ratios.indexOf(crop.ratio),
                            onSelect = { selectRatio(ratios[it]) }, backdrop = null,
                            modifier = Modifier.fillMaxWidth(), minTabWidth = 48.dp,
                            colors = if (postcard == null) GlassTabRowDefaults.primaryColors() else
                                GlassTabRowDefaults.primaryColors(postcard.action).copy(selectedContentColor = postcard.onAction),
                        )
                    } else {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ratios.forEachIndexed { index, ratio ->
                                val label = labels[index]
                                val selected = crop.ratio == ratio
                                val select = { selectRatio(ratio) }
                                if (material) {
                                    FilterChip(
                                        selected = selected, onClick = select, label = { Text(label) }, enabled = image != null && !saving,
                                        shapes = FilterChipDefaults.shapes(shape = CircleShape, selectedShape = CircleShape, pressedShape = CircleShape),
                                        border = postcard?.border ?: FilterChipDefaults.filterChipBorder(image != null && !saving, selected),
                                        colors = if (postcard == null) FilterChipDefaults.filterChipColors() else FilterChipDefaults.filterChipColors(
                                            containerColor = postcard.deviceCard, labelColor = postcard.ink,
                                            selectedContainerColor = postcard.action, selectedLabelColor = postcard.onAction,
                                        ),
                                    )
                                } else {
                                    val colors = MiuixTheme.colorScheme
                                    Box(
                                        Modifier.postcardBorder().clip(CircleShape).background(if (selected) postcard?.action ?: colors.primary else colors.secondaryVariant)
                                            .selectable(selected, enabled = image != null && !saving, role = Role.RadioButton, onClick = select)
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                    ) {
                                        MiuixText(label, style = style.caption, color = if (selected) postcard?.onAction ?: colors.onPrimary else colors.onSecondaryVariant)
                                    }
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CropIconButton(MiuixIcons.Symbol.RotateLeft, R.string.background_crop_rotate, image != null && !saving) {
                        val turns = (crop.turns + 1) % 4
                        crop = if (photoFrame == null) BackgroundCrop(turns = turns, ratio = crop.ratio)
                        else crop.copy(
                            x = crop.y, y = 1f - crop.x, turns = turns,
                            selection = Rect(photoFrame.top, 1f - photoFrame.right, photoFrame.bottom, 1f - photoFrame.left),
                            ratio = when (crop.ratio) {
                                BackgroundCropRatio.Portrait -> BackgroundCropRatio.Landscape
                                BackgroundCropRatio.Landscape -> BackgroundCropRatio.Portrait
                                BackgroundCropRatio.Tall -> BackgroundCropRatio.Wide
                                BackgroundCropRatio.Wide -> BackgroundCropRatio.Tall
                                else -> crop.ratio
                            },
                        )
                    }
                    CropIconButton(MiuixIcons.Symbol.Reset, R.string.background_crop_reset, image != null && !saving) {
                        crop = BackgroundCrop(ratio = crop.ratio)
                    }
                }
            }
        }
        val panel = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
        if (material) Surface(
            panel, shape = MaterialTheme.shapes.extraLarge, border = postcard?.border,
            color = MaterialTheme.colorScheme.surfaceContainer, content = controls,
        )
        else MiuixCard(modifier = panel.postcardBorder(20.dp), cornerRadius = 20.dp, insideMargin = PaddingValues(0.dp)) { controls() }
    }
}

@Composable
private fun CropIconButton(symbol: VariableSymbol, label: Int, enabled: Boolean, onClick: () -> Unit) {
    val style = LocalMeowraStyle.current
    val description = stringResource(label)
    MeowraIconButton(onClick, enabled = enabled, floatingSize = 44.dp) {
        Symbol(symbol, description, Modifier.size(22.dp), tint = if (enabled) style.text else style.secondaryText.copy(alpha = 0.5f))
    }
}
