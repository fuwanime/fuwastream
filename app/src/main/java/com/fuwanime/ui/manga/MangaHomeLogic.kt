package com.fuwanime.ui.manga

import com.fuwanime.data.local.LibraryUpdateEntity

enum class MangaShelfKey { CONTINUE, UPDATES, POPULAR, LATEST, GENRES, INDONESIA, KOMIKU }

/** Newest detected manga chapter per title, newest first. [rows] arrive newest first. */
fun latestUpdatePerTitle(rows: List<LibraryUpdateEntity>, limit: Int): List<LibraryUpdateEntity> =
    rows.filter { it.mediaType == "MANGA" }.distinctBy { it.contentId }.take(limit)

fun chapterIdOf(row: LibraryUpdateEntity): String = row.id.removePrefix("MANGA:")

/** Shelves to draw, in order; sections without data are skipped. */
fun mangaHomeShelves(state: MangaHomeState): List<MangaShelfKey> = buildList {
    if (state.continueReading.isNotEmpty()) add(MangaShelfKey.CONTINUE)
    if (state.updates.isNotEmpty()) add(MangaShelfKey.UPDATES)
    // Comix shelves stay while cached, but vanish when the catalogue is down and they are empty.
    if (!state.catalogDown || state.popular.items.isNotEmpty()) add(MangaShelfKey.POPULAR)
    if (!state.catalogDown || state.latest.items.isNotEmpty()) add(MangaShelfKey.LATEST)
    add(MangaShelfKey.GENRES)
    if (state.indonesia.shown()) add(MangaShelfKey.INDONESIA)
    if (state.komiku.shown()) add(MangaShelfKey.KOMIKU)
}

/** A shelf draws while loading (skeleton), failed (error card) or filled; an empty finished one is skipped. */
private fun MangaShelf.shown() = loading || error != null || items.isNotEmpty()
