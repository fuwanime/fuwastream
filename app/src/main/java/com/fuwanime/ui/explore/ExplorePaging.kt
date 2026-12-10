package com.fuwanime.ui.explore

import com.fuwanime.data.Anime

/** A catalogue page that is empty or only repeats known titles means that catalogue has no more pages. */
fun pageExhausted(page: List<Anime>, knownIds: Set<String>): Boolean = page.none { it.id !in knownIds }

/** Infinite scroll stops only when the legacy listing and every extra catalogue are exhausted. */
fun exploreEnded(legacyEnd: Boolean, catalogueEnds: Collection<Boolean>): Boolean = legacyEnd && catalogueEnds.all { it }
