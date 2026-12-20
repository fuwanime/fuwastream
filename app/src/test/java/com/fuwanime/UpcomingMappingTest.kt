package com.fuwanime

import com.fuwanime.data.meta.AniListCoverImage
import com.fuwanime.data.meta.AniListMedia
import com.fuwanime.data.meta.AniListRelationEdge
import com.fuwanime.data.meta.AniListRelationNode
import com.fuwanime.data.meta.AniListTitle
import com.fuwanime.data.meta.FuzzyDate
import com.fuwanime.data.meta.UPCOMING_ID_PREFIX
import com.fuwanime.data.meta.anilistIdOf
import com.fuwanime.data.meta.fuzzyDateText
import com.fuwanime.data.meta.relationLabel
import com.fuwanime.data.meta.relatedAnime
import com.fuwanime.data.meta.stripHtml
import com.fuwanime.data.meta.upcomingAnime
import com.fuwanime.data.meta.upcomingId
import com.fuwanime.data.meta.upcomingSeasons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpcomingMappingTest {

    private fun media(
        id: Int = 1,
        romaji: String? = "Sekai Saikou no Ansatsusha S2",
        english: String? = "The World's Greatest Assassin S2",
        description: String? = "<p>Season 2 of <i>the</i> assassin story.<br>A second paragraph.</p>",
        startDate: FuzzyDate? = FuzzyDate(2027, 10, 9),
        cover: String? = "https://s4.anilist.co/c.jpg",
    ) = AniListMedia(
        id = id,
        format = "TV",
        status = "NOT_YET_RELEASED",
        seasonYear = 2027,
        startDate = startDate,
        coverImage = AniListCoverImage(extraLarge = cover, large = cover),
        description = description,
        title = AniListTitle(romaji, english, "native"),
    )

    @Test
    fun `stripHtml keeps paragraphs and drops tags`() {
        val out = stripHtml("<p>Season 2 of <i>the</i> assassin story.<br>A second paragraph.</p>")
        assertTrue(out.contains("Season 2 of the assassin story."))
        assertTrue(out.contains("\n"))
        assertTrue(!out.contains("<"))
    }

    @Test
    fun `id round-trips through the sentinel prefix`() {
        assertEquals("al-up:56732", upcomingId(56732))
        assertEquals(56732, anilistIdOf(upcomingId(56732)))
        assertNull(anilistIdOf("rw-56732"))
        assertNull(anilistIdOf("al-up:abc"))
    }

    @Test
    fun `partial dates are formatted year-month-day with omissions`() {
        assertEquals("2027-10-09", fuzzyDateText(FuzzyDate(2027, 10, 9)))
        assertEquals("2027-10", fuzzyDateText(FuzzyDate(2027, 10)))
        assertEquals("2027", fuzzyDateText(FuzzyDate(2027)))
        assertEquals("", fuzzyDateText(FuzzyDate()))
        assertEquals("", fuzzyDateText(null))
    }

    @Test
    fun `title-less media is dropped`() {
        val m = media(romaji = null, english = null)
        assertNull(upcomingAnime(m))
    }

    @Test
    fun `upcoming mapping carries the sentinel id and upcoming status`() {
        val anime = upcomingAnime(media())!!
        assertEquals(UPCOMING_ID_PREFIX + 1, anime.id)
        assertEquals("UPCOMING", anime.status)
        assertTrue(anime.isUpcoming)
        assertEquals("2027-10-09", anime.airedStart)
        assertEquals("Sekai Saikou no Ansatsusha S2", anime.title)
        assertEquals("The World's Greatest Assassin S2", anime.alternativeTitles.split(",").first().trim())
        assertEquals("https://s4.anilist.co/c.jpg", anime.poster)
        assertTrue(anime.synopsis.isNotBlank())
    }

    @Test
    fun `related anime excludes self and non-anime nodes`() {
        val self = AniListRelationEdge("PREQUEL", AniListRelationNode(id = 1, type = "ANIME", title = AniListTitle("Self")))
        val manga = AniListRelationEdge("ADAPTATION", AniListRelationNode(id = 9, type = "MANGA", title = AniListTitle("Manga")))
        val prequel = AniListRelationEdge("PREQUEL", AniListRelationNode(id = 2, type = "ANIME", status = "FINISHED", title = AniListTitle("S1")))
        assertEquals("S1", relatedAnime(prequel, 1)?.title)
        assertNull(relatedAnime(manga, 1))
        assertNull(relatedAnime(self, 1))
        assertEquals(UPCOMING_ID_PREFIX + 2, relatedAnime(prequel, 1)?.id)
    }

    @Test
    fun `seasons list self first with relation labels`() {
        val m = media(id = 7).copy(
            relations = com.fuwanime.data.meta.AniListRelations(
                edges = listOf(
                    AniListRelationEdge("PREQUEL", AniListRelationNode(id = 1, type = "ANIME", startDate = FuzzyDate(2025), title = AniListTitle("S1"))),
                    AniListRelationEdge("SEQUEL", AniListRelationNode(id = 2, type = "ANIME", startDate = FuzzyDate(2028), title = AniListTitle("S3"))),
                ),
            ),
        )
        val seasons = upcomingSeasons(m)
        assertEquals(3, seasons.size)
        assertEquals(UPCOMING_ID_PREFIX + 7, seasons.first().anime.id)
        assertEquals("Prequel", relationLabel("PREQUEL"))
        assertTrue(seasons.drop(1).all { it.label.isNotBlank() })
        // Dated related entries sort by airing date.
        assertEquals("S1", seasons[1].anime.title)
        assertEquals("S3", seasons[2].anime.title)
    }
}
