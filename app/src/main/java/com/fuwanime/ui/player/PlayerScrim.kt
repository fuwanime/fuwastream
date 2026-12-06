package com.fuwanime.ui.player

/** White text over video needs a scrim at least this opaque behind it. */
const val MIN_TEXT_SCRIM = 0.6f

/** Fill for pills and plates that carry white text. */
const val PILL_SCRIM = 0.62f

/** Vertical bands (fractions of the overlay height) that hold white text: top bar, then time row and seekbar. */
fun textZones(fullscreen: Boolean): List<ClosedFloatingPointRange<Float>> =
    if (fullscreen) listOf(0f..0.22f, 0.78f..1f) else listOf(0f..0.32f, 0.68f..1f)

/** Gradient stops (position to black alpha): opaque enough over both text bands, clear in the middle of the frame. */
fun scrimStops(fullscreen: Boolean): List<Pair<Float, Float>> {
    val zones = textZones(fullscreen)
    val top = zones[0].endInclusive
    val bottom = zones[1].start
    return listOf(0f to 0.8f, top to MIN_TEXT_SCRIM, top + 0.15f to 0f, bottom - 0.15f to 0f, bottom to MIN_TEXT_SCRIM, 1f to 0.8f)
}

/** Linear interpolation of [stops] at [position], as the gradient draws it. */
fun scrimAlphaAt(stops: List<Pair<Float, Float>>, position: Float): Float {
    val next = stops.indexOfFirst { it.first >= position }
    if (next <= 0) return stops[maxOf(next, 0)].second
    val (p0, a0) = stops[next - 1]
    val (p1, a1) = stops[next]
    return a0 + (a1 - a0) * (position - p0) / (p1 - p0)
}
