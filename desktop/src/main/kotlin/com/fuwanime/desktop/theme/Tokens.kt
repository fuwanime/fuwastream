package com.fuwanime.desktop.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Obsidian v4.2 palette shared with Android:
 * matte near-black base, clear lightness elevation, one deliberate Lavender accent,
 * and WCAG AA text contrast across every surface.
 */
object Fuwa {
    val ground = Color(0xFF0B0A0F)
    val card = Color(0xFF14121B)
    val nested = Color(0xFF1E1B29)
    val hover = Color(0xFF252133)
    val border = Color(0xFF282436)
    val borderStrong = Color(0xFF3C3650)

    val text = Color(0xFFF5F3F8)
    val text2 = Color(0xFFB8B0C6)
    val meta = Color(0xFF948BA4)
    val navIdle = Color(0xFFB8B0C6)

    val lavender = Color(0xFFD4BBFF)
    val lavenderHover = Color(0xFFE1CEFF)
    val lavenderDim = Color(0x24D4BBFF)
    val onLavender = Color(0xFF171126)
    val danger = Color(0xFFF28B82)

    val rule = Color(0xFF282436)

    val topBar = 60.dp
    val column = 1200.dp
    val columnWide = 1440.dp
    val control = 38.dp
    val radiusSm = 8.dp
    val radiusMd = 12.dp
    val radiusLg = 16.dp
}
