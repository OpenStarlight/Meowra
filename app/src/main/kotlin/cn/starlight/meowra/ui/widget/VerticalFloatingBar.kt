package cn.starlight.meowra.ui.widget

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.ui.*
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.sensor.rememberDeviceTilt
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec

@Composable
internal fun VerticalFloatingBar(
    modifier: Modifier,
    backdrop: Backdrop?,
    glass: Boolean,
    blur: Boolean,
    surface: Color,
    labelStyle: TextStyle,
    labels: List<String>,
    icons: List<ImageVector>,
    selectedIndex: Int,
    pageProgress: () -> Float,
    onSelect: (Int) -> Unit,
) {
    val style = LocalMeowraStyle.current
    val dark = style.background.luminance() < 0.5f
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val preferredWidth = with(density) {
        val widest = labels.maxOf { measurer.measure(it, style = labelStyle, maxLines = 1, softWrap = false).size.width }
        maxOf(76.dp, widest.toDp() + 16.dp) * labels.size + 8.dp
    }
    val currentSelect by rememberUpdatedState(onSelect)
    val currentPageProgress by rememberUpdatedState(pageProgress)
    val scope = rememberCoroutineScope()
    val dragCorrection = remember { Animatable(0f) }
    var dragPosition by remember { mutableFloatStateOf(Float.NaN) }
    var held by remember { mutableStateOf(false) }
    var travel by remember { mutableFloatStateOf(0f) }
    val press by animateFloatAsState(if (held) 1f else 0f, spring(1f, 1000f, 0.001f), label = "tab press")
    val pull by animateFloatAsState(travel, spring(1f, 300f, 0.001f), label = "bar drag")
    val lensScale by animateFloatAsState(if (held) 78f / 56f else 1f, spring(0.85f, 250f, 0.001f), label = "lens scale")
    val lightAngle: () -> Float = if (glass) {
        val tilt = rememberDeviceTilt()
        val angle by remember(tilt) {
            derivedStateOf {
                val x = tilt.value.gravityX
                val y = tilt.value.gravityY
                val step = 0.05235988f
                if (x * x + y * y > 0.01f) (atan2(y, x) / step).roundToInt() * step else -1.5707964f
            }
        }
        val readAngle: () -> Float = { angle }
        readAngle
    } else {
        { -1.5707964f }
    }

    BoxWithConstraints(
        modifier.width(preferredWidth),
        contentAlignment = Alignment.CenterStart,
    ) {
        val barWidth = maxWidth
        val contentWidth = (barWidth - 8.dp).coerceAtLeast(0.dp)
        val cellWidth = contentWidth / labels.size
        val cellPx = with(density) { cellWidth.toPx() }
        val lastTab = labels.lastIndex.toFloat()
        val progress = {
            (if (dragPosition.isNaN()) currentPageProgress() + dragCorrection.value else dragPosition).coerceIn(0f, lastTab)
        }
        val panelOffset = {
            val fraction = pull.coerceIn(-1f, 1f)
            with(density) { 4.dp.toPx() } * sign(fraction) * EaseOut.transform(abs(fraction))
        }
        val tint = if (glass || blur) surface.copy(alpha = 0.4f) else surface
        val glowCenter: (Float) -> Float = { width ->
            val center = with(density) { 4.dp.toPx() } + (progress() + 0.5f) * cellPx
            if (direction > 0f) center else width - center
        }
        val gestures = Modifier.pointerInput(labels.size, direction) {
            var settle: Job? = null
            awaitEachGesture {
                val down = awaitFirstDown(pass = PointerEventPass.Initial)
                down.consume()
                val inset = 4.dp.toPx()
                val itemWidth = ((size.width - 2f * inset) / labels.size).coerceAtLeast(1f)
                val start = if (direction > 0f) down.position.x else size.width - down.position.x
                val initialTab = ((start - inset) / itemWidth).toInt().coerceIn(0, labels.lastIndex)
                held = true
                var dragged = false
                var origin = 0f
                var slop = 0f
                var target: Int? = null
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        if (!change.pressed) {
                            if (dragged || (change.position.x in 0f..size.width.toFloat() && change.position.y in 0f..size.height.toFloat())) {
                                change.consume()
                                target = if (dragged) dragPosition.roundToInt().coerceIn(0, labels.lastIndex) else initialTab
                            }
                            break
                        }
                        val delta = change.position - down.position
                        if (!dragged) {
                            val threshold = viewConfiguration.touchSlop
                            if (abs(delta.y) > threshold && abs(delta.y) > abs(delta.x)) break
                            if (abs(delta.x) <= threshold) continue
                            origin = progress()
                            slop = threshold * sign(delta.x)
                            settle?.cancel()
                            dragged = true
                        }
                        change.consume()
                        val distance = delta.x - slop
                        dragPosition = (origin + distance * direction / itemWidth).coerceIn(0f, lastTab)
                        travel = (distance / size.width.coerceAtLeast(1)).coerceIn(-1f, 1f)
                    }
                    if (dragged) {
                        // 用同一条分页弹簧消掉拖动预览与实际页之间的距离
                        settle = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                            dragCorrection.snapTo(dragPosition - currentPageProgress())
                            dragPosition = Float.NaN
                            target?.let { currentSelect(it) }
                            dragCorrection.animateTo(
                                0f, spring(PagerNavigationSpringSpec.dampingRatio, PagerNavigationSpringSpec.stiffness, 0.001f),
                            )
                        }
                    } else {
                        target?.let { currentSelect(it) }
                    }
                } finally {
                    held = false
                    travel = 0f
                }
            }
        }

        val surfaceEffect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && glass && backdrop != null ->
                Modifier.floatingGlassSurface(backdrop, tint, blur, { press }, glowCenter, lightAngle)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && blur && backdrop != null ->
                Modifier.barBlur(backdrop, surface, ProgressiveBlur.Bottom, CircleShape).background(tint, CircleShape)
            else -> Modifier.background(surface, CircleShape)
        }
        val tabs: @Composable (Modifier, Boolean, Color, () -> Float) -> Unit = { rowModifier, interactive, color, scale ->
            Row(rowModifier.height(56.dp)) {
                icons.forEachIndexed { index, icon ->
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .then(
                                if (interactive) Modifier.selectable(
                                    selected = index == selectedIndex, interactionSource = null, indication = null,
                                    role = Role.Tab, onClick = { currentSelect(index) },
                                ) else Modifier.graphicsLayer {
                                    this.scaleX = scale()
                                    this.scaleY = this.scaleX
                                },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                    ) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = color)
                        Text(
                            labels[index], color = color, style = labelStyle, maxLines = 1,
                            softWrap = false, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        val pillPosition = Modifier.graphicsLayer { translationX = progress() * cellPx * direction + panelOffset() }
        val movePlate = Modifier.graphicsLayer { translationX = panelOffset() }
        Box(
            Modifier.fillMaxWidth().height(64.dp).selectableGroup().then(gestures),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier.matchParentSize().then(movePlate)
                    .dropShadow(
                        CircleShape,
                        Shadow(
                            radius = 10.dp,
                            color = Color.Black,
                            alpha = if (dark) 0.2f else 0.1f,
                        ),
                    )
                    .then(surfaceEffect)
                    .padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                tabs(Modifier.fillMaxWidth(), true, style.text) { 1f }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && glass && backdrop != null) {
                val accentTabs = rememberLayerBackdrop()
                val lensSource = remember(backdrop, accentTabs) { LayeredBackdrop(backdrop, accentTabs) }
                // 录制强调色标签给透镜采样，真实标签保持独立
                Box(
                    Modifier.fillMaxWidth().height(56.dp).clearAndSetSemantics {}.alpha(0f).layerBackdrop(accentTabs)
                        .then(movePlate).floatingGlassSurface(backdrop, tint, false, { press }, glowCenter, null)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    tabs(Modifier.fillMaxWidth(), false, style.primary) { lerp(1f, 1.2f, press) }
                }
                Box(
                    Modifier.padding(start = 4.dp).then(pillPosition).width(cellWidth).height(56.dp)
                        .floatingGlassLens(
                            lensSource, dark, { press }, { lensScale },
                            { (abs(travel - pull) * 5f).coerceAtMost(1f) }, lightAngle,
                        ),
                )
            } else {
                Box(
                    Modifier.padding(start = 4.dp).then(pillPosition).width(cellWidth).height(56.dp)
                        .clip(CircleShape).background(style.primary.copy(alpha = 0.15f)).clearAndSetSemantics {},
                    contentAlignment = Alignment.CenterStart,
                ) {
                    tabs(
                        Modifier.wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(contentWidth)
                            .graphicsLayer { translationX = -progress() * cellPx * direction },
                        false, style.primary,
                    ) { 1f }
                }
            }
        }
    }
}
