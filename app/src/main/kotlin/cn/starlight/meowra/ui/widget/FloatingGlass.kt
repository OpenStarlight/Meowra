package cn.starlight.meowra.ui.widget

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.ui.*
import kotlin.math.cos
import kotlin.math.sin
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.colorControls
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlurEffect
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.material.EdgeLightSource
import top.yukonga.miuix.kmp.material.EdgePeak
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassColorBlendMode
import top.yukonga.miuix.kmp.material.GlassColorLayer
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.edgeStroke

internal val Os4ControlShadow = GlassShadows.Regular.copy(color = Color.Black.copy(alpha = 0.035f), offsetY = 1f, radius = 40f)
internal val Os4TabShadow = GlassShadows.Float.copy(color = Color.Black.copy(alpha = 0.035f), radius = 16f)

internal fun GlassMaterial.withPostcardTint(color: Color?, alpha: Float = 0.72f) =
    if (color == null) this else copy(third = GlassColorLayer(color.copy(alpha = alpha), GlassColorBlendMode.SrcOver))

@Composable
internal fun meowraPopupVisuals() = GlassPopupDefaults.visuals(
    shadow = Os4ControlShadow, material = GlassPopupDefaults.material().withPostcardTint(LocalMeowraStyle.current.postcard?.photoCard),
)

internal class LayeredBackdrop(private val underneath: Backdrop, private val above: Backdrop) : Backdrop {
    override val isCoordinatesDependent = true

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float,
    ) {
        with(underneath) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
        with(above) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun Modifier.floatingGlassSurface(
    backdrop: Backdrop,
    tint: Color,
    progressiveBlur: Boolean,
    press: () -> Float,
    glowCenter: (Float) -> Float,
    lightAngle: (() -> Float)?,
): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { CircleShape },
    effects = {
        padding = maxOf(padding, 40.dp.toPx())
        colorControls(saturation = 1.5f)
        if (progressiveBlur) progressiveTextureBlurEffect(22f, gradient = ProgressiveBlur.Bottom)
        else blur(4.dp.toPx())
        refract(24.dp.toPx(), 24.dp.toPx())
    },
    layerBlock = if (lightAngle != null) {
        {
            val scale = 1f + 16.dp.toPx() / size.width.coerceAtLeast(1f) * press()
            scaleX = scale
            scaleY = scale
        }
    } else null,
    onDrawSurface = {
        val corner = CornerRadius(size.minDimension / 2f)
        drawRoundRect(tint, cornerRadius = corner)
        val progress = press()
        if (progress > 0f) {
            val white = Color.White.copy(alpha = 0.12f * progress)
            drawRoundRect(Color.White.copy(alpha = 0.06f * progress), cornerRadius = corner, blendMode = BlendMode.Plus)
            drawRoundRect(
                Brush.radialGradient(
                    0f to white, 0.5f to white, 1f to Color.Transparent,
                    center = Offset(glowCenter(size.width).coerceIn(0f, size.width), size.height / 2f),
                    radius = (size.minDimension * 1.2f).coerceAtLeast(1f),
                ),
                cornerRadius = corner,
                blendMode = BlendMode.Plus,
            )
        }
    },
    progressiveGradient = if (progressiveBlur) ProgressiveBlur.Bottom else null,
).then(
    if (lightAngle == null) Modifier
    else Modifier.edgeStroke(CircleShape, { floatingGlassStroke(lightAngle() - 0.7853982f) }, { 0.75f }),
)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun Modifier.floatingGlassLens(
    backdrop: Backdrop,
    dark: Boolean,
    press: () -> Float,
    scale: () -> Float,
    stretch: () -> Float,
    lightAngle: () -> Float,
): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { CircleShape },
    effects = {
        val progress = press()
        refract(10.dp.toPx() * progress, 14.dp.toPx() * progress, dispersion = true)
    },
    layerBlock = {
        val motion = stretch() * press()
        val base = scale()
        scaleX = base * (1f + 0.045f * motion)
        scaleY = base * (1f - 0.02f * motion)
    },
    onDrawSurface = {
        val progress = press()
        val corner = CornerRadius(size.minDimension / 2f)
        drawRoundRect(
            (if (dark) Color.White else Color.Black).copy(alpha = 0.1f * (1f - progress)),
            cornerRadius = corner,
        )
        if (progress > 0f) drawRoundRect(Color.Black.copy(alpha = 0.03f * progress), cornerRadius = corner)
    },
).edgeStroke(CircleShape, { floatingGlassStroke(lightAngle() + 1.5707964f) }, press)
    .innerShadow(CircleShape) {
        val progress = press()
        radius = 8.dp.toPx() * progress
        offset = Offset(0f, radius)
        color = Color.Black.copy(alpha = 0.15f)
        alpha = progress
    }

private fun floatingGlassStroke(angle: Float) = EdgeStroke(
    width = 1.dp,
    bevel = 2.dp,
    color = Color.White.copy(alpha = 0.12f),
    primary = EdgeLightSource(0.5f + cos(angle), 0.7f + sin(angle), -0.05f),
    secondary = EdgeLightSource(0.5f, 0.8f, -0.5f, intensity = 0.4f),
    peak = EdgePeak.Dual,
)

private fun BackdropEffectScope.refract(height: Float, amount: Float, dispersion: Boolean = false) {
    if (height <= 0f || amount <= 0f || size.minDimension <= 0f) return
    padding = maxOf(padding, amount)
    val scale = downscaleFactor.coerceAtLeast(1f)
    val radius = size.minDimension / (2f * scale)
    runtimeShaderEffect(
        key = if (dispersion) "MeowraFloatingLensDispersion" else "MeowraFloatingLens",
        shaderString = if (dispersion) RoundedRectRefractionWithDispersionShaderString else RoundedRectRefractionShaderString,
        uniformShaderName = "content",
    ) {
        setFloatUniform("size", size.width / scale, size.height / scale)
        setFloatUniform("offset", -padding / scale, -padding / scale)
        setFloatUniform("cornerRadii", radius, radius, radius, radius)
        setFloatUniform("refractionHeight", height / scale)
        setFloatUniform("refractionAmount", -amount / scale)
        setFloatUniform("depthEffect", if (dispersion) 1f else 0f)
        if (dispersion) setFloatUniform("chromaticAberration", 0.5f)
    }
}

private const val RoundedRectSDF = """
float radiusAt(float2 centeredCoord, float4 radii) {
    if (centeredCoord.x >= 0.0) {
        if (centeredCoord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (centeredCoord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}"""

private const val RoundedRectRefractionShaderString = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;

$RoundedRectSDF

float circleMap(float x) {
    return 1.0 - sqrt(1.0 - x * x);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));

    float2 refractedCoord = coord + d * grad;
    return content.eval(refractedCoord);
}"""

private const val RoundedRectRefractionWithDispersionShaderString = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float chromaticAberration;

$RoundedRectSDF

float circleMap(float x) {
    return 1.0 - sqrt(1.0 - x * x);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));

    float2 refractedCoord = coord + d * grad;
    float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));
    float2 dispersedCoord = d * grad * dispersionIntensity;

    half4 color = half4(0.0);

    half4 red = content.eval(refractedCoord + dispersedCoord);
    color.r += red.r / 3.5;
    color.a += red.a / 7.0;

    half4 orange = content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0));
    color.r += orange.r / 3.5;
    color.g += orange.g / 7.0;
    color.a += orange.a / 7.0;

    half4 yellow = content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0));
    color.r += yellow.r / 3.5;
    color.g += yellow.g / 3.5;
    color.a += yellow.a / 7.0;

    half4 green = content.eval(refractedCoord);
    color.g += green.g / 3.5;
    color.a += green.a / 7.0;

    half4 cyan = content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0));
    color.g += cyan.g / 3.5;
    color.b += cyan.b / 3.0;
    color.a += cyan.a / 7.0;

    half4 blue = content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0));
    color.b += blue.b / 3.0;
    color.a += blue.a / 7.0;

    half4 purple = content.eval(refractedCoord - dispersedCoord);
    color.r += purple.r / 7.0;
    color.b += purple.b / 3.0;
    color.a += purple.a / 7.0;

    return color;
}"""
