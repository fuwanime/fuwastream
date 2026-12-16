package com.fuwanime.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/** Mode accent roles overridden in Reading (Manga) mode so indicators and pills harmonize with sakura pink. */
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

private val MangaDark = AccentColors(
    primary = Color(0xFFFFB0C9),
    onPrimary = Color(0xFF5B1236),
    primaryContainer = Color(0xFF6B2344),
    onPrimaryContainer = Color(0xFFFFD9E4),
    secondaryContainer = Color(0xFF4A2538),
    onSecondaryContainer = Color(0xFFFFD9E4),
    tertiary = Color(0xFFFFB7C5),
    onTertiary = Color(0xFF551526),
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

/** Anime keeps the base lavender (null); Manga shifts primary, secondaryContainer, and tertiary to rose-sakura. */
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
    )
