package com.fuwanime

import com.fuwanime.data.manga.MangaTag
import com.fuwanime.ui.manga.MangaExploreState
import com.fuwanime.ui.manga.genreTagId
import com.fuwanime.ui.manga.withGenre
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class MangaGenreHandoffTest {
    private val tags = listOf(MangaTag("7", "Romance", "genre"), MangaTag("9", "Action", "genre"))

    @Test fun knownGenreMatchesIgnoringCaseAndSpaces() = assertEquals("7", genreTagId("  romance ", tags))

    @Test fun unknownGenreHasNoTag() = assertNull(genreTagId("Isekai", tags))

    @Test fun knownGenreBecomesTheOnlyTagFilterAndClearsOthers() {
        val s = withGenre(MangaExploreState(query = "x", tagIds = setOf("9")), "Romance", tags)
        assertEquals(setOf("7"), s.tagIds)
        assertEquals("", s.query)
    }

    @Test fun unknownGenreFallsBackToTextSearchWithoutTags() {
        val s = withGenre(MangaExploreState(tagIds = setOf("9")), "Isekai", tags)
        assertEquals("Isekai", s.query)
        assertEquals(emptySet<String>(), s.tagIds)
    }

    @Test fun oldMangaTabHandoffIsGone() {
        val src = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        assertFalse(src.contains("MANGA_TAB"))
        assertFalse(src.contains("pendingMangaGenre"))
    }
}
