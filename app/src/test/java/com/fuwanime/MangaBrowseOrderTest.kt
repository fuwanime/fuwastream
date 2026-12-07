package com.fuwanime

import com.fuwanime.data.manga.MangaOrder
import com.fuwanime.data.manga.kakaListingPaths
import com.fuwanime.data.manga.orderEnglishSources
import org.junit.Assert.assertEquals
import org.junit.Test

class MangaBrowseOrderTest {
    @Test fun latestAsksForLatestListingFirst() =
        assertEquals(listOf("latest-manga", "hot-manga"), kakaListingPaths(MangaOrder.LATEST))

    @Test fun popularAsksForHotListingFirst() =
        assertEquals(listOf("hot-manga", "latest-manga"), kakaListingPaths(MangaOrder.POPULAR))

    @Test fun relevanceBehavesLikePopular() =
        assertEquals(kakaListingPaths(MangaOrder.POPULAR), kakaListingPaths(MangaOrder.RELEVANCE))

    @Test fun latestLeadsWithTheSourceThatSortsByDate() =
        assertEquals(listOf("kk"), orderEnglishSources(MangaOrder.LATEST, listOf("mp"), listOf("kk")).take(1))

    @Test fun popularKeepsMangaParkFirst() {
        assertEquals(listOf("mp", "kk"), orderEnglishSources(MangaOrder.POPULAR, listOf("mp"), listOf("kk")))
        assertEquals(listOf("mp", "kk"), orderEnglishSources(MangaOrder.RELEVANCE, listOf("mp"), listOf("kk")))
    }
}
