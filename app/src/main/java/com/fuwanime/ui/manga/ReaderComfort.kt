package com.fuwanime.ui.manga

import com.fuwanime.data.local.ReaderMode

/** OFF keeps today's behaviour (a tap only toggles the controls). */
enum class TapLayout { OFF, EDGES, THIRDS }

enum class TapAction { TOGGLE_CONTROLS, PREV, NEXT }

/** Left/right zones turn pages; in right-to-left mode the left zone goes forward, matching the reversed pager. */
fun tapAction(x: Float, width: Float, layout: TapLayout, mode: ReaderMode): TapAction {
    if (layout == TapLayout.OFF || width <= 0f) return TapAction.TOGGLE_CONTROLS
    val edge = if (layout == TapLayout.EDGES) 0.25f else 1f / 3f
    val frac = x / width
    val left = frac < edge
    val right = frac > 1f - edge
    return when {
        left -> if (mode == ReaderMode.RIGHT_TO_LEFT) TapAction.NEXT else TapAction.PREV
        right -> if (mode == ReaderMode.RIGHT_TO_LEFT) TapAction.PREV else TapAction.NEXT
        else -> TapAction.TOGGLE_CONTROLS
    }
}

/** Volume up goes back and volume down goes forward; right-to-left swaps them like the tap zones. */
fun volumeAction(up: Boolean, mode: ReaderMode): TapAction =
    if (up == (mode != ReaderMode.RIGHT_TO_LEFT)) TapAction.PREV else TapAction.NEXT

/** Stored brightness is a percent; 0 (default) follows the system and the screen can never go fully black. */
fun brightnessValue(percent: Int): Float? = percent.takeIf { it in 1..100 }?.let { it / 100f }

/** Webtoon taps scroll by this share of the viewport. */
const val WEBTOON_TAP_SCROLL = 0.85f

enum class ReaderFilter { NONE, SEPIA, NIGHT, GRAYSCALE }

/** 4x5 row-major colour matrix (offsets on the 0..255 scale), or null for no filter. */
fun filterMatrix(f: ReaderFilter): FloatArray? = when (f) {
    ReaderFilter.NONE -> null
    ReaderFilter.SEPIA -> floatArrayOf(
        0.393f, 0.769f, 0.189f, 0f, 0f,
        0.349f, 0.686f, 0.168f, 0f, 0f,
        0.272f, 0.534f, 0.131f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
    ReaderFilter.NIGHT -> floatArrayOf(
        0.8f, 0f, 0f, 0f, 0f,
        0f, 0.65f, 0f, 0f, 0f,
        0f, 0f, 0.45f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
    ReaderFilter.GRAYSCALE -> floatArrayOf(
        0.213f, 0.715f, 0.072f, 0f, 0f,
        0.213f, 0.715f, 0.072f, 0f, 0f,
        0.213f, 0.715f, 0.072f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
}

/** Process-wide hook the reader sets while it is open and the option is on; MainActivity forwards volume keys here. */
object ReaderKeys {
    @Volatile var handler: ((up: Boolean) -> Unit)? = null
}
