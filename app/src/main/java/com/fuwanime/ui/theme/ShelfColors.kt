package com.fuwanime.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** The Home shelf's own colours. Its stage is a colour block of its own, so page roles do not always read on it. */
@Immutable
data class ShelfColors(
    val stage: Color,
    val onStage: Color,
    val onStageVariant: Color,
    /** The line on what is new about a title. */
    val note: Color,
    /** The board the cases stand on. */
    val lip: Color,
    val spine: Color,
    val button: Color,
    val onButton: Color,
)

private val AnimeShelf = ShelfColors(
    stage = Color(0xFF763568),
    onStage = Color(0xFFFFF3EA),
    onStageVariant = Color(0xFFE8CFDD),
    note = Color(0xFFF8ED43),
    lip = Color(0xFFF68C50),
    spine = Color(0xFF34454C),
    button = Color(0xFFF68C50),
    onButton = Color(0xFF2A1006),
)

/** Manga turns the pairing around: the stage is apricot and the cases on it are purple. */
private val MangaShelf = ShelfColors(
    stage = Color(0xFFF68C50),
    onStage = Color(0xFF2A1006),
    onStageVariant = Color(0xFF4A2210),
    note = Color(0xFF501345),
    lip = Color(0xFFF8ED43),
    spine = Color(0xFF763568),
    button = Color(0xFF501345),
    onButton = Color(0xFFFFF3EA),
)

/** Shelf colours worked out from any scheme, for light and wallpaper colours: one family, sunk towards the page. */
internal fun ColorScheme.shelfColors(): ShelfColors {
    val stage = lerp(primaryContainer, background, 0.42f)
    return ShelfColors(
        stage = stage,
        onStage = onBackground,
        onStageVariant = onSurfaceVariant,
        note = primary,
        lip = lerp(stage, onBackground, 0.18f),
        spine = lerp(primaryContainer, primary, 0.12f),
        button = primary,
        onButton = onPrimary,
    )
}

/** [fixed] is the app's own dark palette, as opposed to light or wallpaper colours. */
internal fun shelfColors(scheme: ColorScheme, reading: Boolean, fixed: Boolean): ShelfColors = when {
    !fixed -> scheme.shelfColors()
    reading -> MangaShelf
    else -> AnimeShelf
}

internal fun lerp(a: ShelfColors, b: ShelfColors, t: Float) = ShelfColors(
    stage = lerp(a.stage, b.stage, t),
    onStage = lerp(a.onStage, b.onStage, t),
    onStageVariant = lerp(a.onStageVariant, b.onStageVariant, t),
    note = lerp(a.note, b.note, t),
    lip = lerp(a.lip, b.lip, t),
    spine = lerp(a.spine, b.spine, t),
    button = lerp(a.button, b.button, t),
    onButton = lerp(a.onButton, b.onButton, t),
)

/** Null outside the app's navigation; the shelf then takes its colours from the current scheme. */
val LocalShelfColors = compositionLocalOf<ShelfColors?> { null }
