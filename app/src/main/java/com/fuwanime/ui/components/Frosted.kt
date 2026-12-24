package com.fuwanime.ui.components

import com.fuwanime.ui.navigation.WidthClass
import com.fuwanime.ui.navigation.contentMaxWidthDp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** Height of the bottom bar floating over tab content; tab lists add it to their bottom padding. */
val LocalNavBarPadding = compositionLocalOf<Dp> { 0.dp }

/** Frosted glass for bars over scrolling content: blur on API 31+, a translucent scrim below that. */
@Composable
fun frostedStyle(): HazeStyle {
    val bg = MaterialTheme.colorScheme.background
    return HazeStyle(
        backgroundColor = bg,
        tints = listOf(HazeTint(bg.copy(alpha = 0.72f))),
        blurRadius = 24.dp,
        noiseFactor = 0f,
    )
}

/** Glass in a colour of its own: what is behind shows through blurred, under [amount] of [color]. Only where blur is on. */
fun Modifier.tintedGlass(hazeState: HazeState, color: Color, amount: Float): Modifier = hazeEffect(
    hazeState,
    HazeStyle(
        backgroundColor = color,
        tints = listOf(HazeTint(color.copy(alpha = amount))),
        blurRadius = 24.dp,
        noiseFactor = 0f,
    ),
)

/** Caps reading screens at 840dp, centred, so tablets don't stretch lines across the whole width. */
fun Modifier.readableWidth(): Modifier = fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = contentMaxWidthDp(WidthClass.MEDIUM).dp)

/** Blur is a luxury: off when the user asked for less transparency, on low-RAM devices, and before Android 12 (no real blur). */
fun blurEnabled(reduceTransparency: Boolean, isLowRamDevice: Boolean, sdkInt: Int): Boolean =
    !reduceTransparency && !isLowRamDevice && sdkInt >= 31

/** Single switch for every blur site; set once in FuwaTheme. */
val LocalBlurEnabled = compositionLocalOf { true }

/** Frosted bar when blur is on; otherwise a plain opaque surface, so text on it never depends on what scrolls behind. */
@Composable
fun Modifier.frosted(hazeState: HazeState): Modifier =
    if (LocalBlurEnabled.current) hazeEffect(hazeState, frostedStyle()) else background(MaterialTheme.colorScheme.background)
