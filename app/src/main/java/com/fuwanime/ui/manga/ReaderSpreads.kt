package com.fuwanime.ui.manga

import com.fuwanime.data.local.ReaderMode

/** Page indexes grouped per screen: the cover (when [coverAlone]) stands alone, then pairs, an odd last page stands alone. */
fun spreads(pageCount: Int, coverAlone: Boolean): List<List<Int>> {
    if (pageCount <= 0) return emptyList()
    val head = if (coverAlone) listOf(listOf(0)) else emptyList()
    val from = if (coverAlone) 1 else 0
    return head + (from until pageCount).chunked(2)
}

/** Index of the spread that shows [page] (clamped to the last spread; 0 when there are none). */
fun spreadOfPage(page: Int, spreads: List<List<Int>>): Int =
    spreads.indexOfFirst { page in it }.takeIf { it >= 0 } ?: (spreads.lastIndex).coerceAtLeast(0)

/** The page that counts as read once [unit] is on screen: the end card and the last spread both report the last page. */
fun pageReadAtUnit(unit: Int, units: List<List<Int>>, pageCount: Int): Int =
    if (unit >= units.size) (pageCount - 1).coerceAtLeast(0) else units[unit].last()

/** Right-to-left puts the first page of a pair on the right. */
fun spreadOrder(rtl: Boolean, pair: List<Int>): List<Int> = if (rtl) pair.asReversed() else pair

/** Two pages side by side only fit wide landscape windows (tablets, unfolded foldables); phones in landscape (height under 480 dp) stay single. */
fun dualPageActive(widthDp: Int, heightDp: Int): Boolean = widthDp >= 600 && heightDp >= 480 && widthDp >= heightDp * 1.2f

fun ReaderMode.isDual(): Boolean = this == ReaderMode.DUAL_PAGE || this == ReaderMode.DUAL_PAGE_RTL

fun ReaderMode.isRtl(): Boolean = this == ReaderMode.RIGHT_TO_LEFT || this == ReaderMode.DUAL_PAGE_RTL

/** The stored dual modes behave like their single-page twins whenever the window is not wide enough. */
fun effectiveReaderMode(stored: ReaderMode, dualActive: Boolean): ReaderMode = when {
    dualActive -> stored
    stored == ReaderMode.DUAL_PAGE -> ReaderMode.SINGLE_PAGE
    stored == ReaderMode.DUAL_PAGE_RTL -> ReaderMode.RIGHT_TO_LEFT
    else -> stored
}
