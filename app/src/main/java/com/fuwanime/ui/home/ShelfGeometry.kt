package com.fuwanime.ui.home

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/** Sizes of one case on the hero shelf, all in the same unit (dp or px). */
data class ShelfSize(val cover: Float, val spine: Float, val gap: Float)

/** How far case [index] is turned to the viewer at shelf [position]: 1 shows its cover, 0 only its spine. */
fun shelfFront(index: Int, position: Float): Float = (1f - abs(index - position)).coerceIn(0f, 1f)

/** Degrees the cover is turned away: 0 faces the viewer, 90 is edge-on with the spine showing. */
fun shelfAngle(index: Int, position: Float): Float = (1f - shelfFront(index, position)) * 90f

/** Width case [index] takes on the shelf while it turns: the spine and the cover as seen from the front. */
fun shelfCaseWidth(index: Int, position: Float, size: ShelfSize): Float {
    val rad = shelfAngle(index, position) * PI.toFloat() / 180f
    return size.spine * sin(rad) + size.cover * cos(rad)
}

/**
 * X of the edge that the spine and the cover of case [index] share, relative to the middle of the shelf. The shelf
 * slides so the middle of the case at [position] is always centred.
 */
fun shelfJoint(count: Int, index: Int, position: Float, size: ShelfSize): Float {
    if (count <= 0) return 0f
    val last = count - 1
    val from = floor(position).toInt().coerceIn(0, last)
    val to = (from + 1).coerceAtMost(last)
    val fraction = (position - from).coerceIn(0f, 1f)
    var left = 0f
    var joint = 0f
    var fromCentre = 0f
    var toCentre = 0f
    for (i in 0..last) {
        val width = shelfCaseWidth(i, position, size)
        if (i == index) joint = left + size.spine * sin(shelfAngle(i, position) * PI.toFloat() / 180f)
        if (i == from) fromCentre = left + width / 2f
        if (i == to) toCentre = left + width / 2f
        left += width + size.gap
    }
    return joint - (fromCentre + (toCentre - fromCentre) * fraction)
}

/** Where the shelf settles after a drag: the nearest case, or the next one on a flick, never more than one from [start]. */
fun shelfSettle(count: Int, start: Int, position: Float, velocity: Float, flick: Float): Int {
    if (count <= 0) return 0
    val target = when {
        // Dragging left (negative velocity) brings the next case to the front.
        velocity <= -flick -> start + 1
        velocity >= flick -> start - 1
        else -> position.roundToInt()
    }
    return target.coerceIn(start - 1, start + 1).coerceIn(0, count - 1)
}

/** Cover width in dp: about half the screen, smaller on short screens so the title and button stay above the fold. */
fun shelfCoverWidthDp(screenWidthDp: Int, screenHeightDp: Int): Float {
    val tallest = if (screenHeightDp < 720) 164f else 208f
    return (screenWidthDp * 0.5f).coerceIn(140f, tallest)
}

/** Whether black text reads better than white on a spine of this [luminance] (WCAG contrast, equal at 0.179). */
fun spineTextIsDark(luminance: Float): Boolean = luminance > 0.179f
