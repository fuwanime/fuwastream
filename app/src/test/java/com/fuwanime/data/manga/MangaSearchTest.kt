package com.fuwanime.data.manga

import java.io.IOException
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaSearchTest {
    private fun m(id: String, title: String, alt: List<String> = emptyList(), cover: String? = "cover-$id") =
        Manga(id, title, cover, "", emptyList(), MangaStatus.UNKNOWN, null, null, alt)
    private fun src(ms: Long, vararg hits: Manga): suspend () -> List<Manga> = { delay(ms); hits.toList() }
    private fun MangaSearchProgress.ids() = items.map { it.id }

    @Test fun firstHitsDoNotWaitForASlowSource() = runTest {
        val first = growingSearch(listOf(src(20_000, m("kk:1", "Naruto")), src(600, m("sh:1", "Bleach"))), settleMs = 250).first()
        assertEquals(listOf("sh:1"), first.ids())
        assertFalse(first.complete)
        assertEquals(850, currentTime)
    }

    @Test fun sourcesThatAnswerTogetherAreShownTogetherInRankOrder() = runTest {
        val out = growingSearch(listOf(src(700, m("mp:1", "One Piece")), src(600, m("sh:1", "One Piece Party"))), settleMs = 250).toList()
        assertEquals(listOf(listOf("mp:1", "sh:1")), out.map { it.ids() })
        assertTrue(out.single().complete)
        assertEquals(700, currentTime) // the settle wait ends as soon as everyone has answered
    }

    @Test fun laterHitsGoBelowTheShownOnes() = runTest {
        val out = growingSearch(listOf(src(3_000, m("mp:1", "B")), src(100, m("sh:1", "A")), src(1_000, m("km:1", "C"))), settleMs = 250).toList()
        assertEquals(listOf(listOf("sh:1"), listOf("sh:1", "km:1"), listOf("sh:1", "km:1", "mp:1")), out.map { it.ids() })
        assertEquals(listOf(false, false, true), out.map { it.complete })
    }

    @Test fun aBetterSourceTakesOverTheEntryWithoutChangingHowItLooks() = runTest {
        val out = growingSearch(
            listOf(src(3_000, m("mp:1", "Solo Leveling", cover = "other")), src(100, m("sh:1", "Na Honjaman Level-Up", listOf("Solo Leveling")), m("sh:2", "Bleach"))),
            settleMs = 250,
        ).toList()
        assertEquals(listOf("mp:1", "sh:2"), out.last().ids())
        assertEquals(out.first().items.map { it.title to it.coverUrl }, out.last().items.map { it.title to it.coverUrl })
        assertEquals(out.last().items, dedupeByTitle(out.last().items))
    }

    @Test fun aWorseSourceNeverReplacesAnEntry() = runTest {
        val out = growingSearch(listOf(src(100, m("mp:1", "Bleach")), src(3_000, m("sh:1", "bleach"))), settleMs = 250).toList()
        assertEquals(listOf(listOf("mp:1"), listOf("mp:1")), out.map { it.ids() })
    }

    @Test fun theWinningIdsDoNotDependOnWhoIsFastest() = runTest {
        val a = arrayOf(m("mp:1", "Bleach"), m("mp:2", "Naruto"))
        val b = arrayOf(m("sh:1", "Naruto"), m("sh:2", "Gantz"))
        val c = arrayOf(m("km:1", "Bleach"), m("km:2", "Gantz"))
        val finals = listOf(Triple(100L, 2_000L, 4_000L), Triple(4_000L, 2_000L, 100L), Triple(2_000L, 4_000L, 100L)).map { (x, y, z) ->
            growingSearch(listOf(src(x, *a), src(y, *b), src(z, *c)), settleMs = 250).last().ids().toSet()
        }
        assertEquals(setOf(setOf("mp:1", "mp:2", "sh:2")), finals.toSet())
    }

    @Test fun failingAndEmptySourcesOnlyCountAsAnswered() = runTest {
        val bad: suspend () -> List<Manga> = { delay(10); throw IOException("down") }
        val out = growingSearch(listOf(bad, src(20), src(500, m("sh:1", "Bleach"))), settleMs = 250).toList()
        assertEquals(listOf(listOf("sh:1")), out.map { it.ids() }) // no empty list on the way
        assertTrue(growingSearch(listOf(bad)).last().complete)
        assertTrue(growingSearch(emptyList()).last().complete)
    }

    @Test fun dedupeByTitleFollowsTheSameTitleRule() {
        val names = listOf("Love", "love!", "Love Is War", "loveiswar", "Bleach", "BLEACH", "", "!!", "全知読者", "Solo Leveling")
        val random = Random(7)
        repeat(500) {
            val list = List(12) { i -> m("$i", names.random(random), List(random.nextInt(3)) { names.random(random) }) }
            val pairwise = ArrayList<Manga>()
            for (x in list) if (pairwise.none { k -> sameTitle(k.title, x.title, x.altTitles) || sameTitle(x.title, k.title, k.altTitles) }) pairwise += x
            assertEquals(pairwise, dedupeByTitle(list))
        }
    }
}
