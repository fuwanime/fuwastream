package com.fuwanime.ui.manga

import com.fuwanime.data.local.LibraryUpdateEntity
import com.fuwanime.data.local.MangaHistoryEntity
import com.fuwanime.data.manga.Manga
import com.fuwanime.data.manga.MangaStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class MangaHomeLogicTest {
    private fun row(id: String, content: String, found: Long, type: String = "MANGA") =
        LibraryUpdateEntity(id, type, content, "T$content", "p", "1", 1.0, found, false)

    @Test fun latestUpdatePerTitleKeepsNewestMangaRowPerTitle() {
        val rows = listOf(
            row("MANGA:c3", "a", 300), row("ANIME:e1", "x", 250, "ANIME"),
            row("MANGA:c2", "b", 200), row("MANGA:c1", "a", 100),
        )
        assertEquals(listOf("MANGA:c3", "MANGA:c2"), latestUpdatePerTitle(rows, 12).map { it.id })
    }

    @Test fun latestUpdatePerTitleHonoursLimit() {
        val rows = (1..20).map { row("MANGA:c$it", "m$it", (100 - it).toLong()) }
        assertEquals(12, latestUpdatePerTitle(rows, 12).size)
    }

    @Test fun chapterIdStripsMangaPrefix() {
        assertEquals("c9", chapterIdOf(row("MANGA:c9", "a", 1)))
    }

    private fun shelf(n: Int) = MangaShelf(List(n) { Manga("$it", "t", null, "", emptyList(), MangaStatus.ONGOING, null, null) }, loading = false)

    @Test fun shelvesFollowSpecOrderAndSkipEmpty() {
        val state = MangaHomeState(
            indonesia = shelf(1), komiku = shelf(1), popular = shelf(1), latest = shelf(1),
            continueReading = listOf(MangaHistoryEntity("c", "m", "t", null, "1", 0, 1, 0)),
        )
        assertEquals(
            listOf(MangaShelfKey.CONTINUE, MangaShelfKey.UPDATES, MangaShelfKey.POPULAR, MangaShelfKey.LATEST, MangaShelfKey.GENRES, MangaShelfKey.INDONESIA, MangaShelfKey.KOMIKU),
            mangaHomeShelves(state.copy(updates = listOf(row("MANGA:c", "a", 1)))),
        )
    }

    @Test fun noHistoryNoUpdatesStartsWithTrending() {
        val state = MangaHomeState(popular = shelf(1), latest = shelf(1), indonesia = shelf(0), komiku = shelf(0))
        assertEquals(listOf(MangaShelfKey.POPULAR, MangaShelfKey.LATEST, MangaShelfKey.GENRES), mangaHomeShelves(state))
    }

    @Test fun loadingShelfStaysForItsSkeleton() {
        val state = MangaHomeState(popular = shelf(1), latest = shelf(1), indonesia = MangaShelf(), komiku = shelf(0))
        assertEquals(listOf(MangaShelfKey.POPULAR, MangaShelfKey.LATEST, MangaShelfKey.GENRES, MangaShelfKey.INDONESIA), mangaHomeShelves(state))
    }

    @Test fun catalogDownHidesEmptyComixShelves() {
        val state = MangaHomeState(indonesia = shelf(1), komiku = shelf(0), popular = shelf(0), latest = shelf(0), catalogDown = true)
        assertEquals(listOf(MangaShelfKey.GENRES, MangaShelfKey.INDONESIA), mangaHomeShelves(state))
    }
}
