package cn.starlight.meowra.ui.screen

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun HomePostcardScene(
    modifier: Modifier,
    postcard: HomePostcard,
    motionActive: Boolean,
    pressed: Boolean,
) {
    val colors = postcard.colors
    val durationScale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val moving = motionActive && (durationScale?.scaleFactor ?: 1f) > 0f
    val phase = if (moving) {
        rememberInfiniteTransition(label = "postcard").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(6_400, easing = LinearEasing)),
            label = "postcard float",
        )
    } else null
    val pressure = if (moving) {
        animateFloatAsState(
            if (pressed) 1f else 0f,
            spring(dampingRatio = 0.62f, stiffness = 500f),
            label = "sticker press",
        )
    } else null

    Box(modifier) {
        Image(
            painter = painterResource(if (colors.dark) postcard.theme.nightPaper else postcard.theme.dayPaper),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Image(
            painter = painterResource(postcard.portrait),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            alignment = AbsoluteAlignment.BottomRight,
            modifier = Modifier.align(AbsoluteAlignment.BottomRight).fillMaxWidth(0.54f).fillMaxHeight(0.88f)
                .absolutePadding(right = 8.dp, bottom = if (postcard.portrait == R.drawable.home_person_blue) 4.dp else 0.dp)
                .graphicsLayer {
                    val angle = (phase?.value ?: 0f) * (2 * PI).toFloat()
                    val held = pressure?.value ?: 0f
                    val breath = (1f - cos(angle)) * 0.5f
                    val portraitScale = if (postcard.portrait == R.drawable.home_person_black_alt) 1.2f else 1f
                    transformOrigin = TransformOrigin(0.65f, 1f)
                    translationX = when (postcard.portrait) {
                        R.drawable.home_person_black_alt -> size.width * 0.07f
                        R.drawable.home_person_purple -> 14.dp.toPx()
                        else -> 0f
                    }
                    scaleY = portraitScale * (1f + breath * 0.012f - held * 0.025f)
                    scaleX = portraitScale * (1f + held * 0.022f)
                    rotationZ = sin(angle) * 0.32f - held * 1.3f
                },
        )
        Spacer(Modifier.fillMaxSize().drawWithCache {
            val heart = Path().apply {
                moveTo(0f, 6.5f)
                cubicTo(-1.7f, 5.1f, -7.4f, 1.5f, -7.1f, -2.9f)
                cubicTo(-6.9f, -6.2f, -2.5f, -7.0f, -0.1f, -3.6f)
                cubicTo(2.0f, -7.6f, 7.0f, -6.2f, 7.2f, -2.9f)
                cubicTo(7.5f, 0.3f, 4.6f, 3.4f, 0f, 6.5f)
                close()
            }
            val sparkle = Path().apply {
                moveTo(0f, -6.9f)
                quadraticTo(1f, -1.4f, 5.9f, -0.3f)
                quadraticTo(1.6f, 1.1f, 0.1f, 7f)
                quadraticTo(-1.2f, 1.6f, -6.2f, 0.2f)
                quadraticTo(-1.5f, -1.2f, 0f, -6.9f)
                close()
            }
            val border = Stroke(width = 1.05f, join = StrokeJoin.Round)
            val pixel = 1.dp.toPx()
            val spots = arrayOf(Offset(size.width * 0.54f, size.height * 0.45f),
                Offset(size.width * 0.92f, size.height * 0.17f), Offset(size.width * 0.62f, size.height * 0.21f))
            onDrawBehind {
                val time = phase?.value ?: 0f
                val held = (pressure?.value ?: 0f).coerceIn(0f, 1.1f)
                for (index in spots.indices) {
                    if (index == 2 && held == 0f) continue
                    val travel = (time + if (index == 0) 0.20f else 0.69f) % 1f
                    val life = sin(travel * PI.toFloat())
                    val opacity = if (index == 2) held.coerceAtMost(1f) else life * life
                    val factor = pixel * if (index == 2) 0.60f + 0.70f * held else 0.68f + life * 0.26f
                    val path = if (index == 1) sparkle else heart
                    withTransform({
                        translate(
                            spots[index].x + pixel * if (index == 2) held * 2f else life * 3f,
                            spots[index].y - pixel * if (index == 2) held * 4f else travel * 13f,
                        )
                        rotate(if (index == 0) -17f + 8f * travel else 9f + held * 8f, Offset.Zero)
                        scale(factor, factor, Offset.Zero)
                    }) {
                        drawPath(path, if (index == 1) colors.photoCard else colors.accent, alpha = opacity)
                        drawPath(path, colors.ink, alpha = opacity * 0.65f, style = border)
                    }
                }
            }
        })
    }
}
