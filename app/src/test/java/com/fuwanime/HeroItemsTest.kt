package com.fuwanime

import com.fuwanime.data.Anime
import com.fuwanime.data.local.MangaHistoryEntity
import com.fuwanime.data.local.WatchHistoryEntity
import com.fuwanime.ui.home.HeroPage
import com.fuwanime.ui.home.HomeContinue
import com.fuwanime.ui.home.heroItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroItemsTest {
    private fun a(id: String) = Anime(id = id, title = id, poster = "p")
    private fun watch(id: String, pos: Long = 10, dur: Long = 100, at: Long = 1) =
        HomeContinue.Anime(WatchHistoryEntity("$id-1", id, id, "", "", "1", "", "", pos, dur, at))
    private fun manga(id: String) =
        HomeContinue.Manga(MangaHistoryEntity("c-$id", id, id, null, "1", 1, 10, 1))

    @Test fun noHistoryGivesTrendingPagesOnly() {
        val r = heroItems(emptyList(), listOf(a("x"), a("y")))
        assertEquals(listOf(HeroPage.Spotlight(a("x")), HeroPage.Spotlight(a("y"))), r.pages)
        assertTrue(r.continueRemainder.isEmpty())
    }

    @Test fun unfinishedAnimeLeadsAndIsSkippedInTrending() {
        val cw = watch("x")
        val r = heroItems(listOf(cw), listOf(a("x"), a("y")))
        assertEquals(listOf(HeroPage.Continue(cw.entry), HeroPage.Spotlight(a("y"))), r.pages)
        assertTrue(r.continueRemainder.isEmpty())
    }

    @Test fun remainderKeepsOtherItemsInOrder() {
        val first = watch("x"); val m = manga("m"); val other = watch("z")
        val r = heroItems(listOf(first, m, other), emptyList())
        assertEquals(listOf(m, other), r.continueRemainder)
    }

    @Test fun finishedAnimeIsNotPromoted() {
        val done = watch("x", pos = 99)
        val r = heroItems(listOf(done), listOf(a("x")))
        assertEquals(listOf(HeroPage.Spotlight(a("x"))), r.pages)
        assertEquals(listOf<HomeContinue>(done), r.continueRemainder)
    }

    @Test fun spotlightIsCappedAtMax() {
        val r = heroItems(emptyList(), (1..9).map { a("t$it") }, max = 3)
        assertEquals(3, r.pages.size)
    }

    @Test fun emptyEverythingGivesNoPages() {
        assertTrue(heroItems(emptyList(), emptyList()).pages.isEmpty())
    }
}
