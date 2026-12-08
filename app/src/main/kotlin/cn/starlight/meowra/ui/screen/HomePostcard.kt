package cn.starlight.meowra.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.lifecycle.ViewModel
import cn.starlight.meowra.R
import cn.starlight.meowra.ui.LocalMeowraStyle

internal enum class HomePostcardTheme(val label: Int, val dayPaper: Int, val nightPaper: Int, vararg val portraits: Int) {
    Brown(R.string.home_style_brown, R.drawable.home_paper_brown, R.drawable.home_paper_brown_night,
        R.drawable.home_person_brown, R.drawable.home_person_brown_alt),
    Yellow(R.string.home_style_yellow, R.drawable.home_paper_yellow, R.drawable.home_paper_yellow_night,
        R.drawable.home_person_yellow, R.drawable.home_person_yellow_alt),
    Blue(R.string.home_style_blue, R.drawable.home_paper_blue, R.drawable.home_paper_blue_night,
        R.drawable.home_person_blue, R.drawable.home_person_blue_alt),
    Black(R.string.home_style_black, R.drawable.home_paper_black, R.drawable.home_paper_black_night,
        R.drawable.home_person_black, R.drawable.home_person_black_alt),
    Purple(R.string.home_style_purple, R.drawable.home_paper_purple, R.drawable.home_paper_purple_night,
        R.drawable.home_person_purple, R.drawable.home_person_purple_alt);

    @Composable
    fun colors(): HomePostcardColors {
        val dark = LocalMeowraStyle.current.background.luminance() < 0.4f
        return when (this) {
            Brown -> HomePostcardColors(
                dark, paper = if (dark) Color(0xFF342823) else Color(0xFFFFF7EF),
                ink = if (dark) Color(0xFFFFEBDD) else Color(0xFF493128),
                accent = if (dark) Color(0xFFF3B795) else Color(0xFF884D36),
                onAccent = if (dark) Color(0xFF3E2318) else Color(0xFFFFFAF6),
                photoCard = if (dark) Color(0xFF4A3430) else Color(0xFFF4DCD0),
                launchCard = if (dark) Color(0xFF43392C) else Color(0xFFF5E6CE),
                deviceCard = if (dark) Color(0xFF392E28) else Color(0xFFF5EBE2),
            )
            Yellow -> HomePostcardColors(
                dark, paper = if (dark) Color(0xFF322C21) else Color(0xFFFFFAE8),
                ink = if (dark) Color(0xFFFFF0C7) else Color(0xFF49381D),
                accent = if (dark) Color(0xFFEAC26E) else Color(0xFF825C16),
                onAccent = if (dark) Color(0xFF37280D) else Color(0xFFFFFAEC),
                photoCard = if (dark) Color(0xFF493D24) else Color(0xFFFAE6AA),
                launchCard = if (dark) Color(0xFF423C2E) else Color(0xFFF4ECCF),
                deviceCard = if (dark) Color(0xFF393326) else Color(0xFFF7EFD8),
            )
            Blue -> HomePostcardColors(
                dark, paper = if (dark) Color(0xFF22323F) else Color(0xFFF2FAFD),
                ink = if (dark) Color(0xFFE0F1FC) else Color(0xFF243E50),
                accent = if (dark) Color(0xFF95CFE8) else Color(0xFF32657D),
                onAccent = if (dark) Color(0xFF173142) else Color(0xFFF5FBFF),
                photoCard = if (dark) Color(0xFF2D4050) else Color(0xFFD7EAF5),
                launchCard = if (dark) Color(0xFF2B4145) else Color(0xFFD9EFF0),
                deviceCard = if (dark) Color(0xFF283945) else Color(0xFFE8F1F7),
            )
            Black -> HomePostcardColors(
                dark, paper = if (dark) Color(0xFF28282E) else Color(0xFFF5F3F0),
                ink = if (dark) Color(0xFFF4F1EB) else Color(0xFF292830),
                accent = if (dark) Color(0xFFD0CDD6) else Color(0xFF505059),
                onAccent = if (dark) Color(0xFF24242B) else Color(0xFFFAF9F7),
                photoCard = if (dark) Color(0xFF38373F) else Color(0xFFE1DFE4),
                launchCard = if (dark) Color(0xFF353436) else Color(0xFFE8E4DF),
                deviceCard = if (dark) Color(0xFF2D2D32) else Color(0xFFEBE9E7),
            )
            Purple -> HomePostcardColors(
                dark, paper = if (dark) Color(0xFF322938) else Color(0xFFFBF5FF),
                ink = if (dark) Color(0xFFF4E9FE) else Color(0xFF46314F),
                accent = if (dark) Color(0xFFD7B6F1) else Color(0xFF714888),
                onAccent = if (dark) Color(0xFF35223E) else Color(0xFFFFFAFF),
                photoCard = if (dark) Color(0xFF46344F) else Color(0xFFEADAF3),
                launchCard = if (dark) Color(0xFF3E3449) else Color(0xFFE7E0F4),
                deviceCard = if (dark) Color(0xFF382F3F) else Color(0xFFF2EAF6),
            )
        }
    }
}

internal data class HomePostcardColors(
    val dark: Boolean,
    val paper: Color,
    val ink: Color,
    val accent: Color,
    val onAccent: Color,
    val photoCard: Color,
    val launchCard: Color,
    val deviceCard: Color,
)

internal data class HomePostcard(val theme: HomePostcardTheme, val portrait: Int)

internal class HomePostcardSession : ViewModel() {
    private val postcards = HomePostcardTheme.entries.associateWith { theme ->
        HomePostcard(theme, theme.portraits.random())
    }
    private val randomTheme = HomePostcardTheme.entries.random()

    fun postcard(theme: HomePostcardTheme?) = postcards.getValue(theme ?: randomTheme)
}
