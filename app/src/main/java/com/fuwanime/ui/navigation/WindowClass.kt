package com.fuwanime.ui.navigation

/** Material width breakpoints (600 / 840 dp), kept pure so they are testable on the JVM. */
enum class WidthClass { COMPACT, MEDIUM, EXPANDED }

fun widthClass(widthDp: Int): WidthClass = when {
    widthDp >= 840 -> WidthClass.EXPANDED
    widthDp >= 600 -> WidthClass.MEDIUM
    else -> WidthClass.COMPACT
}

/** Widest a text column may grow; phones are never capped. */
fun contentMaxWidthDp(cls: WidthClass): Int = if (cls == WidthClass.COMPACT) Int.MAX_VALUE else 840

/** Detail splits into info and episodes only on wide windows that are also tall enough (not a landscape phone). */
fun twoPaneDetail(widthDp: Int, heightDp: Int): Boolean = widthClass(widthDp) == WidthClass.EXPANDED && heightDp >= 480
