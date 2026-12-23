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
    /** Set when the mode also has pages and cards of its own. */
    val surfaces: ModeSurfaces? = null,
)

/** The page and card colours of a mode. */
data class ModeSurfaces(
    val background: Color,
    val onBackground: Color,
    val variant: Color,
    val onVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
    val bright: Color,
    val lowest: Color,
    val low: Color,
    val container: Color,
    val high: Color,
    val highest: Color,
)

private val MangaDark = AccentColors(
    primary = Color(0xFFF68C50),
    onPrimary = Color(0xFF2A1006),
    primaryContainer = Color(0xFF34454C),
    onPrimaryContainer = Color(0xFFF1F4F2),
    secondaryContainer = Color(0xFF5B2951),
    onSecondaryContainer = Color(0xFFFBEEF4),
    tertiary = Color(0xFFF8ED43),
    onTertiary = Color(0xFF23200A),
    surfaces = ModeSurfaces(
        background = Color(0xFF2B1027),
        onBackground = Color(0xFFFBEEF4),
        variant = Color(0xFF5B3A53),
        onVariant = Color(0xFFD0B0C6),
        outline = Color(0xFF9C7A92),
        outlineVariant = Color(0xFF55304E),
        bright = Color(0xFF64405C),
        lowest = Color(0xFF1F0A1C),
        low = Color(0xFF38182F),
        container = Color(0xFF3D1C36),
        high = Color(0xFF43203C),
        highest = Color(0xFF4B2744),
    ),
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

/** Anime keeps the base scheme (null); Manga swaps slate and purple when dark, and shifts to rose when light. */
fun modeAccent(reading: Boolean, dark: Boolean): AccentColors? =
    if (!reading) null else if (dark) MangaDark else MangaLight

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
    ).withSurfaces(accent.surfaces)

private fun ColorScheme.withSurfaces(s: ModeSurfaces?): ColorScheme = when {
    s == null -> this
    // AMOLED keeps its pure black page; only the text follows the mode.
    background == Color.Black -> copy(onBackground = s.onBackground, onSurface = s.onBackground, onSurfaceVariant = s.onVariant)
    else -> copy(
        background = s.background,
        onBackground = s.onBackground,
        surface = s.background,
        onSurface = s.onBackground,
        surfaceVariant = s.variant,
        onSurfaceVariant = s.onVariant,
        outline = s.outline,
        outlineVariant = s.outlineVariant,
        surfaceBright = s.bright,
        surfaceDim = s.background,
        surfaceContainerLowest = s.lowest,
        surfaceContainerLow = s.low,
        surfaceContainer = s.container,
        surfaceContainerHigh = s.high,
        surfaceContainerHighest = s.highest,
    )
}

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
