package cn.starlight.meowra.ui

import cn.starlight.meowra.R

internal enum class PageGestureMode(val label: Int) {
    Native(R.string.settings_pager_gesture_native),
    CrossAxis(R.string.settings_pager_gesture_cross_axis),
    IosLike(R.string.settings_pager_gesture_ios_like),
}

internal data class InteractionSettings(
    val predictiveBack: Boolean = false,
    val swipeDismiss: Boolean = true,
    val pageGesture: PageGestureMode = PageGestureMode.CrossAxis,
    val pageScale: Int = 100,
)
