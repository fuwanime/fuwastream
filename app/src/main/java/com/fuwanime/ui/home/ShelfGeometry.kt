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

/** Fewest cases that can loop: with fewer, a case would be missed on one side when it moves to the other. */
private const val LOOP_MIN = 5

/** Whether a shelf of [count] cases runs round endlessly, so both sides of the front case are always filled. */
fun shelfLoops(count: Int): Boolean = count >= LOOP_MIN

/** Case shown at shelf place [slot]; on a looping shelf the places go on without end in both directions. */
fun shelfIndex(count: Int, slot: Int): Int = when {
    count <= 0 -> 0
    shelfLoops(count) -> slot.mod(count)
    else -> slot.coerceIn(0, count - 1)
}

/** Place where case [index] stands at shelf [position]: on a looping shelf the one nearest to the front. */
fun shelfSlot(count: Int, index: Int, position: Float): Int =
    if (shelfLoops(count)) index + count * floor((position - index) / count + 0.5f).toInt() else index

/** Opacity of the case at [slot]: on a looping shelf it is gone by the time it changes sides. */
fun shelfEdge(count: Int, slot: Int, position: Float): Float =
    if (shelfLoops(count)) ((count / 2f - abs(slot - position)) * 2f).coerceIn(0f, 1f) else 1f

/**
 * X of the edge that the spine and the cover of the case at [slot] share, relative to the middle of the shelf. The
 * shelf slides so the middle of the case at [position] is always centred. Only the two cases around [position] are
 * turned; all others are as wide as their spine.
 */
fun shelfJoint(slot: Int, position: Float, size: ShelfSize): Float {
    val from = floor(position).toInt()
    val to = from + 1
    val fromWidth = shelfCaseWidth(from, position, size)
    val toWidth = shelfCaseWidth(to, position, size)
    val step = size.spine + size.gap
    // Measured from the left edge of the case at `from`.
    val left = when {
        slot <= from -> (slot - from) * step
        slot == to -> fromWidth + size.gap
        else -> fromWidth + toWidth + 2 * size.gap + (slot - to - 1) * step
    }
    val fromCentre = fromWidth / 2f
    val toCentre = fromWidth + size.gap + toWidth / 2f
    val centre = fromCentre + (toCentre - fromCentre) * (position - from)
    return left + size.spine * sin(shelfAngle(slot, position) * PI.toFloat() / 180f) - centre
}

/** Place where the shelf settles after a drag: the nearest one, or the next on a flick, never more than one from [start]. */
fun shelfSettle(count: Int, start: Int, position: Float, velocity: Float, flick: Float): Int {
    if (count <= 0) return 0
    val target = when {
        // Dragging left (negative velocity) brings the next case to the front.
        velocity <= -flick -> start + 1
        velocity >= flick -> start - 1
        else -> position.roundToInt()
    }.coerceIn(start - 1, start + 1)
    return if (shelfLoops(count)) target else target.coerceIn(0, count - 1)
}

/** Cover width in dp: a little under half the screen, so spines show on both sides and the feed starts above the fold. */
fun shelfCoverWidthDp(screenWidthDp: Int, screenHeightDp: Int): Float {
    val widest = if (screenHeightDp < 720) 148f else 200f
    return (screenWidthDp * 0.46f).coerceIn(132f, widest)
}

/** Whether black text reads better than white on a spine of this [luminance] (WCAG contrast, equal at 0.179). */
fun spineTextIsDark(luminance: Float): Boolean = luminance > 0.179f
