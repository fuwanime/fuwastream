package com.fuwanime.data

/**
 * Catalogues the user can reorder, best resolution first. Oploverz is the only one that reliably
 * carries 1080p (filedon mp4); Anoboy tops out at 720p (PixelDrain); then the older three.
 */
val DEFAULT_SOURCE_ORDER = listOf("opl", "od", "kr", "ak", "ab")

/** Parses the saved "od,kr,ak" value: unknown ids and repeats are dropped, missing ids appended in default order. */
fun sourceOrder(saved: String?): List<String> {
    val picked = saved.orEmpty().split(',').map { it.trim() }.filter { it in DEFAULT_SOURCE_ORDER }.distinct()
    return picked + (DEFAULT_SOURCE_ORDER - picked.toSet())
}

/** Sorts (episode id prefix like "od:", value) pairs by [order]; ids not in it go last. */
fun <T> List<Pair<String, T>>.byOrder(order: List<String>): List<Pair<String, T>> =
    sortedBy { (prefix, _) -> order.indexOf(prefix.removeSuffix(":")).let { if (it < 0) Int.MAX_VALUE else it } }
