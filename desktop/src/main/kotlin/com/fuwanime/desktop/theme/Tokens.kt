package com.fuwanime.desktop.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** The desktop palette: purple-tinted near-black, elevation by lightness alone, lavender only on progress. */
object Fuwa {
    val ground = Color(0xFF0D0A12)
    val card = Color(0xFF16111D)
    val nested = Color(0xFF221A2D)
    val text = Color(0xFFFFFFFF)
    val text2 = Color(0xFFB9B2C4)
    val meta = Color(0xFF9A92A6)
    val navIdle = Color(0xFFBBBBBB)
    val lavender = Color(0xFFD4BBFF)
    val violet = Color(0xFF6E4FD8)
    /** Rule shown under the top bar only while content scrolls beneath it. */
    val rule = Color(0xFF221A2D)

    /** The one gradient: Home's top area, the player's idle backdrop and the About panel. Nowhere else. */
    // It returns to the ground at its end, so the area has no visible edge where it stops.
    val gradientTop = Brush.verticalGradient(0f to Color(0xFF0D0A12), 0.45f to Color(0xFF1B1328), 1f to Color(0xFF0D0A12))

    val topBar = 48.dp
    val column = 1160.dp
    val columnWide = 1440.dp
    val control = 36.dp
}
