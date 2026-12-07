package com.fuwanime.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/** The four primary roles a mode may override; everything else in the scheme stays as is. */
data class AccentColors(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
)

private val MangaDark = AccentColors(Color(0xFFFFB0CB), Color(0xFF5B1236), Color(0xFF7A2A4C), Color(0xFFFFD9E4))
private val MangaLight = AccentColors(Color(0xFF9A3F63), Color(0xFFFFFFFF), Color(0xFFFFD9E4), Color(0xFF3E0021))

/** Anime keeps the base lavender (null); Manga shifts the primary roles to pink. */
fun modeAccent(reading: Boolean, dark: Boolean): AccentColors? =
    if (!reading) null else if (dark) MangaDark else MangaLight

fun ColorScheme.withAccent(accent: AccentColors?): ColorScheme =
    if (accent == null) this else copy(
        primary = accent.primary,
        onPrimary = accent.onPrimary,
        primaryContainer = accent.primaryContainer,
        onPrimaryContainer = accent.onPrimaryContainer,
    )
