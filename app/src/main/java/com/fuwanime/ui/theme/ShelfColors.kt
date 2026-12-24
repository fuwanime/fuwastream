package com.fuwanime.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** The colours around the Home shelf: the light that falls on it, the floor it stands on and the cases themselves. */
@Immutable
data class ShelfColors(
    /** Top of the app's top bar, fading into the page. */
    val header: Color,
    /** The stage where it starts and in front of the cases. */
    val stage: Color,
    /** The stage right behind the foot of the cases; the wall behind the cases runs from [stage] to here. */
    val glow: Color,
    val onStage: Color,
    val onStageVariant: Color,
    /** The line on what is new about a title. */
    val note: Color,
    /**
     * What the floor starts with at the foot of the cases, fading into [stage]. The same as [glow] lets the light on the
     * wall run on without an edge; anything darker is a shade the cases stand in.
     */
    val floor: Color,
    /** The plain strip between the stage and the first box on Home. */
    val gap: Color,
    val spineTop: Color,
    val spineBottom: Color,
    /** How much of the poster's own colour a spine takes on (0..1). */
    val spineTint: Float,
    val button: Color,
    val buttonEnd: Color,
    val onButton: Color,
    /** Where a progress line starts; it ends in the tertiary role. */
    val progressStart: Color,
    /** The page as it sinks under the bottom bar. */
    val pageEnd: Color,
    /** The boxes that slide over the shelf on Home, from the first one down, and the cards on each. */
    val layers: List<Color>,
    val layerCards: List<Color>,
    /** The one card in a box that stands out, e.g. what airs next. */
    val nextCard: Color,
    /** What is live: air times and links. */
    val live: Color,
    val onLive: Color,
    /** The floating bottom bar, which also tints the glass it is made of, and the open tab on it. */
    val navBar: Color,
    val navPill: Color,
    val onNavPill: Color,
)

/** Whether the light behind the cases falls on across the floor, with no shade or line at their foot. */
internal val ShelfColors.lightRunsOn: Boolean get() = floor == glow

/** How much of [ShelfColors.navBar] the frosted bar keeps; its labels stay readable even over a white poster. */
internal const val NavGlass = 0.76f

/** Anime: dark at the top, light at the foot of the cases. */
private val AnimeShelf = ShelfColors(
    header = Color(0xFF522759),
    stage = Color(0xFF763568),
    glow = Color(0xFF96508F),
    onStage = Color(0xFFFDF4FF),
    onStageVariant = Color(0xFFE6CFEA),
    note = Color(0xFFB9E0EC),
    floor = Color(0xFF96508F),
    gap = Color(0xFF24102E),
    spineTop = Color(0xFF784773),
    spineBottom = Color(0xFF462048),
    spineTint = 0.05f,
    button = Color(0xFFFDF4FF),
    buttonEnd = Color(0xFFE5C6E8),
    onButton = Color(0xFF2D1238),
    progressStart = Color(0xFFC797CC),
    pageEnd = Color(0xFF522759),
    layers = listOf(Color(0xFF4A2054), Color(0xFF2F1539), Color(0xFF1F3346)),
    layerCards = listOf(Color(0xFF5A2C64), Color(0xFF3E1F4A), Color(0xFF2C4860)),
    nextCard = Color(0xFF6A3873),
    live = Color(0xFFB9E0EC),
    onLive = Color(0xFF172A35),
    navBar = Color(0xFF3F1B49),
    navPill = Color(0xFF96508F),
    onNavPill = Color(0xFFFDF4FF),
)

/** Manga turns the light around: bright at the top, deep at the foot of the cases. */
private val MangaShelf = AnimeShelf.copy(
    header = Color(0xFF8A4A86),
    glow = Color(0xFF4A2350),
    floor = Color(0xFF4A2350),
    spineTop = Color(0xFF5E2C60),
    spineBottom = Color(0xFF895087),
)

/** Shelf colours worked out from any scheme, for light and wallpaper colours: one family, flat, sunk towards the page. */
internal fun ColorScheme.shelfColors(): ShelfColors {
    val stage = lerp(primaryContainer, background, 0.42f)
    val spine = lerp(primaryContainer, primary, 0.12f)
    return ShelfColors(
        header = surface,
        stage = stage,
        glow = stage,
        onStage = onBackground,
        onStageVariant = onSurfaceVariant,
        note = primary,
        floor = lerp(stage, Color.Black, 0.12f),
        gap = background,
        spineTop = spine,
        spineBottom = spine,
        spineTint = 0.16f,
        button = primary,
        buttonEnd = primary,
        onButton = onPrimary,
        progressStart = tertiary,
        pageEnd = background,
        layers = listOf(surfaceContainerLow, lerp(secondaryContainer, surface, 0.5f), lerp(primaryContainer, surface, 0.5f)),
        layerCards = List(3) { surfaceContainerLowest },
        nextCard = primaryContainer,
        live = primary,
        onLive = onPrimary,
        navBar = surfaceContainer,
        navPill = primary,
        onNavPill = onPrimary,
    )
}

/** The scheme inside one of Home's boxes: its own surface and cards, with [ShelfColors.live] as the accent. */
internal fun ColorScheme.layerScheme(shelf: ShelfColors, layer: Int): ColorScheme {
    val card = shelf.layerCards[layer]
    return copy(
        primary = shelf.live,
        onPrimary = shelf.onLive,
        primaryContainer = shelf.nextCard,
        background = shelf.layers[layer],
        surface = shelf.layers[layer],
        surfaceContainerLow = card,
        surfaceContainerHigh = lerp(card, onSurface, 0.05f),
        surfaceContainerHighest = lerp(card, onSurface, 0.12f),
        outlineVariant = lerp(card, onSurface, 0.2f),
    )
}

/** [fixed] is the app's own dark palette, as opposed to light or wallpaper colours. */
internal fun shelfColors(scheme: ColorScheme, reading: Boolean, fixed: Boolean): ShelfColors {
    if (!fixed) return scheme.shelfColors()
    val shelf = if (reading) MangaShelf else AnimeShelf
    if (scheme.background != Color.Black) return shelf
    // AMOLED keeps its pure black page; the shelf stays a purple block on it and the boxes are a breath above black.
    return shelf.copy(
        header = Color.Black,
        pageEnd = Color.Black,
        gap = Color.Black,
        layers = listOf(Color(0xFF1C0B21), Color(0xFF0C0410), Color(0xFF0A151E)),
        layerCards = listOf(Color(0xFF2E1535), Color(0xFF1E0E25), Color(0xFF172A39)),
        nextCard = Color(0xFF4A2054),
        navBar = Color(0xFF1E0E25),
    )
}

internal fun lerp(a: ShelfColors, b: ShelfColors, t: Float) = ShelfColors(
    header = lerp(a.header, b.header, t),
    stage = lerp(a.stage, b.stage, t),
    glow = lerp(a.glow, b.glow, t),
    onStage = lerp(a.onStage, b.onStage, t),
    onStageVariant = lerp(a.onStageVariant, b.onStageVariant, t),
    note = lerp(a.note, b.note, t),
    floor = lerp(a.floor, b.floor, t),
    gap = lerp(a.gap, b.gap, t),
    spineTop = lerp(a.spineTop, b.spineTop, t),
    spineBottom = lerp(a.spineBottom, b.spineBottom, t),
    spineTint = a.spineTint + (b.spineTint - a.spineTint) * t,
    button = lerp(a.button, b.button, t),
    buttonEnd = lerp(a.buttonEnd, b.buttonEnd, t),
    onButton = lerp(a.onButton, b.onButton, t),
    progressStart = lerp(a.progressStart, b.progressStart, t),
    pageEnd = lerp(a.pageEnd, b.pageEnd, t),
    layers = a.layers.zip(b.layers) { from, to -> lerp(from, to, t) },
    layerCards = a.layerCards.zip(b.layerCards) { from, to -> lerp(from, to, t) },
    nextCard = lerp(a.nextCard, b.nextCard, t),
    live = lerp(a.live, b.live, t),
    onLive = lerp(a.onLive, b.onLive, t),
    navBar = lerp(a.navBar, b.navBar, t),
    navPill = lerp(a.navPill, b.navPill, t),
    onNavPill = lerp(a.onNavPill, b.onNavPill, t),
)

/** Null outside the app's navigation; the shelf then takes its colours from the current scheme. */
val LocalShelfColors = compositionLocalOf<ShelfColors?> { null }
