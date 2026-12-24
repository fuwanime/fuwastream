package com.fuwanime.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Colour roles overridden in Reading (Manga) mode. */
data class AccentColors(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
)

private val MangaLight = AccentColors(
    primary = Color(0xFF9A3F63),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFD9E4),
    onPrimaryContainer = Color(0xFF3E0021),
    secondaryContainer = Color(0xFFFADCE6),
    onSecondaryContainer = Color(0xFF3B1224),
    tertiary = Color(0xFF8C3B58),
    onTertiary = Color(0xFFFFFFFF),
)

/** Anime keeps the base scheme (null). Manga stays murasaki when dark, where only its shelf differs, and shifts to rose when light. */
fun modeAccent(reading: Boolean, dark: Boolean): AccentColors? = if (reading && !dark) MangaLight else null

fun ColorScheme.withAccent(accent: AccentColors?): ColorScheme =
    if (accent == null) this else copy(
        primary = accent.primary,
        onPrimary = accent.onPrimary,
        primaryContainer = accent.primaryContainer,
        onPrimaryContainer = accent.onPrimaryContainer,
        secondaryContainer = accent.secondaryContainer,
        onSecondaryContainer = accent.onSecondaryContainer,
        tertiary = accent.tertiary,
        onTertiary = accent.onTertiary,
    )

/** Every role a mode can change, [t] of the way from this scheme to [to]; the rest stays as it is. */
internal fun ColorScheme.towards(to: ColorScheme, t: Float): ColorScheme = when (t) {
    0f -> this
    1f -> to
    else -> copy(
        primary = lerp(primary, to.primary, t),
        onPrimary = lerp(onPrimary, to.onPrimary, t),
        primaryContainer = lerp(primaryContainer, to.primaryContainer, t),
        onPrimaryContainer = lerp(onPrimaryContainer, to.onPrimaryContainer, t),
        secondaryContainer = lerp(secondaryContainer, to.secondaryContainer, t),
        onSecondaryContainer = lerp(onSecondaryContainer, to.onSecondaryContainer, t),
        tertiary = lerp(tertiary, to.tertiary, t),
        onTertiary = lerp(onTertiary, to.onTertiary, t),
        background = lerp(background, to.background, t),
        onBackground = lerp(onBackground, to.onBackground, t),
        surface = lerp(surface, to.surface, t),
        onSurface = lerp(onSurface, to.onSurface, t),
        surfaceVariant = lerp(surfaceVariant, to.surfaceVariant, t),
        onSurfaceVariant = lerp(onSurfaceVariant, to.onSurfaceVariant, t),
        outline = lerp(outline, to.outline, t),
        outlineVariant = lerp(outlineVariant, to.outlineVariant, t),
        surfaceBright = lerp(surfaceBright, to.surfaceBright, t),
        surfaceDim = lerp(surfaceDim, to.surfaceDim, t),
        surfaceContainerLowest = lerp(surfaceContainerLowest, to.surfaceContainerLowest, t),
        surfaceContainerLow = lerp(surfaceContainerLow, to.surfaceContainerLow, t),
        surfaceContainer = lerp(surfaceContainer, to.surfaceContainer, t),
        surfaceContainerHigh = lerp(surfaceContainerHigh, to.surfaceContainerHigh, t),
        surfaceContainerHighest = lerp(surfaceContainerHighest, to.surfaceContainerHighest, t),
    )
}
