package com.fuwanime

import com.fuwanime.data.manga.MangaOrder
import com.fuwanime.data.manga.kakaListingPaths
import org.junit.Assert.assertEquals
import org.junit.Test

class MangaBrowseOrderTest {
    @Test fun latestAsksForLatestListingFirst() =
        assertEquals(listOf("latest-manga", "hot-manga"), kakaListingPaths(MangaOrder.LATEST))

    @Test fun popularAsksForHotListingFirst() =
        assertEquals(listOf("hot-manga", "latest-manga"), kakaListingPaths(MangaOrder.POPULAR))

    @Test fun relevanceBehavesLikePopular() =
        assertEquals(kakaListingPaths(MangaOrder.POPULAR), kakaListingPaths(MangaOrder.RELEVANCE))
}
