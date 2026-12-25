package cn.starlight.meowra.ui

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme as materialDarkColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.starlight.meowra.R
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import com.materialkolor.scheme.SchemeCmf
import com.materialkolor.scheme.SchemeContent
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeFidelity
import com.materialkolor.scheme.SchemeFruitSalad
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeRainbow
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec as MiuixColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle as MiuixPaletteStyle

enum class Appearance(val label: Int) {
    Material(R.string.appearance_material),
    Miuix(R.string.appearance_miuix),
    MiuixGlass(R.string.appearance_glass),
}

internal enum class ThemeMode(val label: Int) {
    System(R.string.follow_system),
    Light(R.string.theme_light),
    Dark(R.string.theme_dark),
}

internal enum class ThemePalette(val label: Int, val seed: Color? = null) {
    Default(R.string.palette_default),
    Wallpaper(R.string.palette_wallpaper),
    Background(R.string.palette_background),
    Lavender(R.string.palette_lavender, Color(0xFF8A65CE)),
    Blue(R.string.palette_blue, Color(0xFF2675DC)),
    Mint(R.string.palette_mint, Color(0xFF269D7B)),
    Rose(R.string.palette_rose, Color(0xFFD15383)),
    Amber(R.string.palette_amber, Color(0xFFD08520)),
    Custom(R.string.palette_custom),
}

internal enum class PaletteSpec(val label: Int, val material: ColorSpec.SpecVersion) {
    Spec2021(R.string.palette_spec_2021, ColorSpec.SpecVersion.SPEC_2021),
    Spec2025(R.string.palette_spec_2025, ColorSpec.SpecVersion.SPEC_2025),
    Spec2026(R.string.palette_spec_2026, ColorSpec.SpecVersion.SPEC_2026),
}

internal enum class PaletteStyle(val label: Int, val miuix: MiuixPaletteStyle) {
    TonalSpot(R.string.palette_style_tonal_spot, MiuixPaletteStyle.TonalSpot),
    Neutral(R.string.palette_style_neutral, MiuixPaletteStyle.Neutral),
    Vibrant(R.string.palette_style_vibrant, MiuixPaletteStyle.Vibrant),
    Expressive(R.string.palette_style_expressive, MiuixPaletteStyle.Expressive),
    Rainbow(R.string.palette_style_rainbow, MiuixPaletteStyle.Rainbow),
    FruitSalad(R.string.palette_style_fruit_salad, MiuixPaletteStyle.FruitSalad),
    Monochrome(R.string.palette_style_monochrome, MiuixPaletteStyle.Monochrome),
    Fidelity(R.string.palette_style_fidelity, MiuixPaletteStyle.Fidelity),
    Content(R.string.palette_style_content, MiuixPaletteStyle.Content),
    Cmf(R.string.palette_style_cmf, MiuixPaletteStyle.Cmf);

    val supportedSpecs: List<PaletteSpec>
        get() = when (this) {
            TonalSpot, Neutral, Vibrant, Expressive -> listOf(PaletteSpec.Spec2021, PaletteSpec.Spec2025)
            Cmf -> listOf(PaletteSpec.Spec2026)
            else -> listOf(PaletteSpec.Spec2021)
        }
}

internal data class PaletteSettings(
    val source: ThemePalette,
    val customColor: Int,
    val style: PaletteStyle,
    val preferredSpec: PaletteSpec,
    val amoled: Boolean,
    val backgroundSeed: Int? = null,
) {
    val usesGeneratedColors: Boolean
        get() = when (source) {
            ThemePalette.Default -> false
            ThemePalette.Wallpaper -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            ThemePalette.Background -> backgroundSeed != null
            else -> true
        }

    val effectiveSpec: PaletteSpec
        get() = preferredSpec.takeIf { it in style.supportedSpecs } ?: style.supportedSpecs.first()
}

internal fun SharedPreferences.readPalette(): PaletteSettings {
    val source = getString("theme_palette", null)
    val style = getString("palette_style", null)
    val spec = getString("palette_spec", null)
    return PaletteSettings(
        source = ThemePalette.entries.firstOrNull { it.name == source } ?: ThemePalette.Default,
        customColor = getInt("custom_theme_color", checkNotNull(ThemePalette.Blue.seed).toArgb()),
        style = PaletteStyle.entries.firstOrNull { it.name == style } ?: PaletteStyle.TonalSpot,
        preferredSpec = PaletteSpec.entries.firstOrNull { it.name == spec } ?: PaletteSpec.Spec2021,
        amoled = getBoolean("amoled", false),
    )
}

internal data class BottomBarSettings(
    val blur: Boolean,
    val floating: Boolean,
    val glass: Boolean,
)

internal enum class AppLanguage(val label: Int, val tag: String) {
    System(R.string.follow_system, ""),
    English(R.string.language_english, "en"),
    Chinese(R.string.language_chinese, "zh-Hans"),
}

internal data class HomePostcardColors(
    val dark: Boolean,
    val paper: Color,
    val ink: Color,
    val accent: Color,
    val onAccent: Color,
    val action: Color,
    val photoCard: Color,
    val launchCard: Color,
    val deviceCard: Color,
) {
    val secondaryInk = lerp(ink, accent, 0.5f)
    val onAction = if (dark) onAccent else ink
    val outline = ink.copy(alpha = if (dark) 0.21f else 0.16f)
    val border = BorderStroke(1.dp, outline)
    val inactiveTrack = lerp(deviceCard, ink, 0.28f)
}

internal data class MeowraStyle(
    val appearance: Appearance,
    val background: Color,
    val surface: Color,
    val text: Color,
    val secondaryText: Color,
    val primary: Color,
    val secondaryContainer: Color,
    val tertiaryContainer: Color,
    val accent: Color,
    val onAccent: Color,
    val outline: Color,
    val panelShape: Shape,
    val title: TextStyle,
    val body: TextStyle,
    val caption: TextStyle,
    val postcard: HomePostcardColors?,
)

internal val LocalMeowraStyle = staticCompositionLocalOf<MeowraStyle> { error("MeowraTheme required") }

@Composable
internal fun MeowraTheme(
    appearance: Appearance,
    dark: Boolean,
    palette: PaletteSettings,
    postcard: HomePostcardColors? = null,
    content: @Composable () -> Unit,
) {
    val seed = postcard?.accent ?: when (palette.source) {
        ThemePalette.Custom -> Color(palette.customColor)
        ThemePalette.Background -> palette.backgroundSeed?.let { Color(it) }
        ThemePalette.Wallpaper -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            colorResource(android.R.color.system_accent1_500)
        } else {
            null
        }
        else -> palette.source.seed
    }
    val style = if (postcard == null) palette.style else PaletteStyle.TonalSpot
    val spec = if (postcard == null) palette.effectiveSpec else PaletteSpec.Spec2021
    val pureBlack = dark && palette.amoled
    val paper = if (pureBlack) Color.Black else postcard?.paper ?: Color.Unspecified
    if (appearance == Appearance.Material) {
        val materialSeed = seed ?: checkNotNull(ThemePalette.Blue.seed)
        val materialStyle = if (seed == null) PaletteStyle.TonalSpot else style
        val version = if (seed == null) PaletteSpec.Spec2021.material else spec.material
        val colorScheme = remember(seed, materialSeed, dark, materialStyle, version) {
            val hct = Hct.fromInt(materialSeed.toArgb())
            val blueTertiary = if (seed == null) TonalPalette.fromHueAndChroma(hct.hue, 44.0) else null
            val scheme = when (materialStyle) {
                PaletteStyle.TonalSpot -> SchemeTonalSpot(hct, dark, 0.0, version)
                PaletteStyle.Neutral -> SchemeNeutral(hct, dark, 0.0, version)
                PaletteStyle.Vibrant -> SchemeVibrant(hct, dark, 0.0, version)
                PaletteStyle.Expressive -> SchemeExpressive(hct, dark, 0.0, version)
                PaletteStyle.Rainbow -> SchemeRainbow(hct, dark, 0.0, version)
                PaletteStyle.FruitSalad -> SchemeFruitSalad(hct, dark, 0.0, version)
                PaletteStyle.Monochrome -> SchemeMonochrome(hct, dark, 0.0, version)
                PaletteStyle.Fidelity -> SchemeFidelity(hct, dark, 0.0, version)
                PaletteStyle.Content -> SchemeContent(hct, dark, 0.0, version)
                PaletteStyle.Cmf -> SchemeCmf(hct, dark, 0.0, version)
            }
            val base = if (dark) materialDarkColorScheme() else expressiveLightColorScheme()
            base.copy(
                primary = Color(scheme.primary),
                onPrimary = Color(scheme.onPrimary),
                primaryContainer = Color(scheme.primaryContainer),
                onPrimaryContainer = Color(scheme.onPrimaryContainer),
                inversePrimary = Color(scheme.inversePrimary),
                secondary = Color(scheme.secondary),
                onSecondary = Color(scheme.onSecondary),
                secondaryContainer = Color(scheme.secondaryContainer),
                onSecondaryContainer = Color(scheme.onSecondaryContainer),
                tertiary = Color(blueTertiary?.tone(if (dark) 80 else 40) ?: scheme.tertiary),
                onTertiary = Color(blueTertiary?.tone(if (dark) 20 else 100) ?: scheme.onTertiary),
                tertiaryContainer = Color(blueTertiary?.tone(if (dark) 30 else 90) ?: scheme.tertiaryContainer),
                onTertiaryContainer = Color(blueTertiary?.tone(if (dark) 90 else 30) ?: scheme.onTertiaryContainer),
                background = Color(scheme.background),
                onBackground = Color(scheme.onBackground),
                surface = Color(scheme.surface),
                onSurface = Color(scheme.onSurface),
                surfaceVariant = Color(scheme.surfaceVariant),
                onSurfaceVariant = Color(scheme.onSurfaceVariant),
                surfaceTint = Color(scheme.surfaceTint),
                inverseSurface = Color(scheme.inverseSurface),
                inverseOnSurface = Color(scheme.inverseOnSurface),
                outline = Color(scheme.outline),
                outlineVariant = Color(scheme.outlineVariant),
                surfaceBright = Color(scheme.surfaceBright),
                surfaceDim = Color(scheme.surfaceDim),
                surfaceContainer = Color(scheme.surfaceContainer),
                surfaceContainerHigh = Color(scheme.surfaceContainerHigh),
                surfaceContainerHighest = Color(scheme.surfaceContainerHighest),
                surfaceContainerLow = Color(scheme.surfaceContainerLow),
                surfaceContainerLowest = Color(scheme.surfaceContainerLowest),
                primaryFixed = Color(scheme.primaryFixed),
                primaryFixedDim = Color(scheme.primaryFixedDim),
                onPrimaryFixed = Color(scheme.onPrimaryFixed),
                onPrimaryFixedVariant = Color(scheme.onPrimaryFixedVariant),
                secondaryFixed = Color(scheme.secondaryFixed),
                secondaryFixedDim = Color(scheme.secondaryFixedDim),
                onSecondaryFixed = Color(scheme.onSecondaryFixed),
                onSecondaryFixedVariant = Color(scheme.onSecondaryFixedVariant),
                tertiaryFixed = Color(blueTertiary?.tone(90) ?: scheme.tertiaryFixed),
                tertiaryFixedDim = Color(blueTertiary?.tone(80) ?: scheme.tertiaryFixedDim),
                onTertiaryFixed = Color(blueTertiary?.tone(10) ?: scheme.onTertiaryFixed),
                onTertiaryFixedVariant = Color(blueTertiary?.tone(30) ?: scheme.onTertiaryFixedVariant),
            )
        }
        MaterialExpressiveTheme(
            typography = remember {
                Typography(
                    fontFamily = FontFamily(
                        (100..900 step 100).map {
                            Font(R.font.google_sans_flex, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
                        },
                    ),
                )
            },
            colorScheme = remember(colorScheme, pureBlack, postcard) {
                when {
                    postcard != null -> colorScheme.copy(
                        background = paper, onBackground = postcard.ink,
                        surface = paper, surfaceDim = paper, onSurface = postcard.ink,
                        surfaceVariant = postcard.deviceCard, onSurfaceVariant = postcard.secondaryInk,
                        surfaceBright = postcard.deviceCard, surfaceTint = postcard.accent,
                        outline = lerp(postcard.paper, postcard.ink, 0.55f), outlineVariant = postcard.outline,
                        surfaceContainerLowest = paper, surfaceContainerLow = postcard.deviceCard,
                        surfaceContainer = postcard.photoCard, surfaceContainerHigh = postcard.photoCard,
                        surfaceContainerHighest = lerp(postcard.photoCard, postcard.accent, 0.10f),
                        primary = postcard.accent, onPrimary = postcard.onAccent,
                        secondary = postcard.secondaryInk, onSecondary = postcard.onAccent,
                        tertiary = postcard.accent, onTertiary = postcard.onAccent,
                        primaryContainer = postcard.action, onPrimaryContainer = postcard.onAction,
                        secondaryContainer = postcard.photoCard, onSecondaryContainer = postcard.ink,
                        tertiaryContainer = postcard.launchCard, onTertiaryContainer = postcard.ink,
                    )
                    pureBlack -> colorScheme.copy(background = Color.Black, surface = Color.Black, surfaceDim = Color.Black)
                    else -> colorScheme
                }
            },
        ) {
            val colors = MaterialTheme.colorScheme
            val type = MaterialTheme.typography
            CompositionLocalProvider(
                LocalMeowraStyle provides MeowraStyle(
                    appearance, colors.background, colors.surfaceContainer, colors.onSurface, colors.onSurfaceVariant,
                    colors.primary, colors.secondaryContainer, colors.tertiaryContainer,
                    colors.primaryContainer, colors.onPrimaryContainer,
                    colors.outlineVariant,
                    MaterialTheme.shapes.extraLarge, type.headlineLarge, type.bodyLarge, type.bodyMedium, postcard,
                ),
                content = content,
            )
        }
    } else {
        val controller = remember(dark, seed, style, spec) {
            ThemeController(
                colorSchemeMode = when {
                    seed != null && dark -> ColorSchemeMode.MonetDark
                    seed != null -> ColorSchemeMode.MonetLight
                    dark -> ColorSchemeMode.Dark
                    else -> ColorSchemeMode.Light
                },
                keyColor = seed,
                paletteStyle = style.miuix,
                colorSpec = if (spec == PaletteSpec.Spec2025) MiuixColorSpec.Spec2025 else MiuixColorSpec.Spec2021,
            )
        }
        val scheme = controller.currentColors()
        MiuixTheme(colors = remember(scheme, pureBlack, postcard) {
            when {
                postcard != null -> scheme.copy(
                    background = paper, onBackground = postcard.ink,
                    surface = paper, onSurface = postcard.ink, surfaceVariant = postcard.deviceCard,
                    onBackgroundVariant = postcard.secondaryInk, onSurfaceContainerVariant = postcard.secondaryInk,
                    outline = postcard.outline, dividerLine = postcard.outline,
                    onSurfaceSecondary = postcard.secondaryInk, onSurfaceVariantSummary = postcard.secondaryInk,
                    onSurfaceVariantActions = postcard.accent,
                    surfaceContainer = postcard.photoCard, onSurfaceContainer = postcard.ink,
                    surfaceContainerHigh = postcard.photoCard, onSurfaceContainerHigh = postcard.ink,
                    surfaceContainerHighest = lerp(postcard.photoCard, postcard.accent, 0.10f), onSurfaceContainerHighest = postcard.ink,
                    primary = postcard.accent, onPrimary = postcard.onAccent,
                    primaryVariant = postcard.accent, onPrimaryVariant = postcard.action,
                    primaryContainer = postcard.action, onPrimaryContainer = postcard.onAction,
                    secondary = postcard.inactiveTrack, onSecondary = Color.White,
                    secondaryVariant = postcard.deviceCard, onSecondaryVariant = postcard.ink,
                    secondaryContainerVariant = postcard.deviceCard, onSecondaryContainerVariant = postcard.secondaryInk,
                    tertiaryContainerVariant = postcard.launchCard,
                    disabledOnSurface = postcard.ink.copy(alpha = 0.38f),
                    disabledPrimary = postcard.accent.copy(alpha = 0.28f), disabledOnPrimary = postcard.paper,
                    disabledPrimaryButton = postcard.action.copy(alpha = 0.48f),
                    disabledOnPrimaryButton = postcard.onAction.copy(alpha = 0.45f),
                    disabledPrimarySlider = postcard.accent.copy(alpha = 0.32f),
                    disabledSecondary = postcard.ink.copy(alpha = 0.10f), disabledOnSecondary = postcard.paper,
                    disabledSecondaryVariant = postcard.deviceCard, disabledOnSecondaryVariant = postcard.ink.copy(alpha = 0.38f),
                    sliderBackground = postcard.ink.copy(alpha = 0.10f),
                    sliderKeyPoint = postcard.secondaryInk.copy(alpha = 0.42f), sliderKeyPointForeground = postcard.onAccent,
                    secondaryContainer = postcard.photoCard, onSecondaryContainer = postcard.ink,
                    tertiaryContainer = postcard.launchCard, onTertiaryContainer = postcard.ink,
                )
                pureBlack -> scheme.copy(background = Color.Black)
                !dark && seed == null -> scheme.copy(background = scheme.surface, surface = Color.White)
                else -> scheme
            }
        }) {
            val colors = MiuixTheme.colorScheme
            val type = MiuixTheme.textStyles
            CompositionLocalProvider(
                LocalMeowraStyle provides MeowraStyle(
                    appearance, colors.background, postcard?.photoCard ?: colors.surface, colors.onSurface, colors.onSurfaceSecondary,
                    colors.primary, colors.secondaryContainer, colors.tertiaryContainer,
                    if (seed != null) colors.primaryContainer else colors.tertiaryContainer,
                    if (seed != null) colors.onPrimaryContainer else colors.onSurface,
                    colors.dividerLine,
                    RoundedCornerShape(24.dp), type.headline1, type.body1, type.body2, postcard,
                ),
                content = content,
            )
        }
    }
}
