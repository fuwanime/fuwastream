package com.fuwanime

import com.fuwanime.data.lookupKey
import com.fuwanime.data.matchKey
import com.fuwanime.data.searchQueries
import com.fuwanime.data.searchQuery
import com.fuwanime.data.titleLookups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Titles as Kuramanime and Otakudesu really print them (2026-12-11), which must match across catalogues. */
class CrossCatalogueTitleTest {
    @Test
    fun seasonSpellingsMatch() {
        assertEquals(matchKey("Hyouken no Majutsushi ga Sekai wo Suberu II"), matchKey("Hyouken no Majutsushi ga Sekai wo Suberu Season 2 Subtitle Indonesia"))
        assertEquals(matchKey("Tensei shitara Ken deshita II"), matchKey("Tensei shitara Ken deshita Season 2"))
        assertEquals(matchKey("Koori no Jouheki 2nd Season"), matchKey("Koori no Jouheki Season 2"))
        assertEquals(matchKey("Tantei wa Mou, Shindeiru. Season 2"), matchKey("Tantei wa Mou, Shindeiru. Season 2 Subtitle Indonesia"))
        assertEquals(matchKey("Dr. Stone S4"), matchKey("Dr. Stone Season 4"))
    }

    @Test
    fun episodeRangeAndSubtitleSuffixAreIgnored() {
        assertEquals(matchKey("Tensei shitara Ken deshita"), matchKey("Tensei shitara Ken Deshita (Episode 1 &#8211; 12) Subtitle Indonesia"))
        assertEquals(matchKey("Koori no Jouheki"), matchKey("Koori no Jouheki (Episode 1 – 14)"))
        assertEquals(matchKey("Koori no Jouheki Season 1"), matchKey("Koori no Jouheki"))
    }

    @Test
    fun differentSeasonsStayApart() {
        assertNotEquals(matchKey("Koori no Jouheki"), matchKey("Koori no Jouheki Season 2"))
        assertNotEquals(matchKey("Tensei shitara Ken deshita II"), matchKey("Tensei shitara Ken deshita III"))
        assertNotEquals(matchKey("Tensei shitara Ken deshita"), matchKey("Tensei shitara Slime Datta Ken Season 3"))
    }

    @Test
    fun searchQueryDropsTheSeasonMarker() {
        assertEquals("Hyouken no Majutsushi ga Sekai wo Suberu", searchQuery("Hyouken no Majutsushi ga Sekai wo Suberu II"))
        assertEquals("Koori no Jouheki", searchQuery("Koori no Jouheki 2nd Season"))
        assertEquals("Kaiju No. 8", searchQuery("Kaiju No. 8"))
    }

    @Test
    fun searchTriesBothSpellingsAroundAColon() {
        val spellings = setOf("Re:Zero kara Hajimeru Isekai Seikatsu", "Re: Zero kara Hajimeru Isekai Seikatsu")
        assertEquals(spellings, searchQueries("Re: Zero kara Hajimeru Isekai Seikatsu (Episode 1 &#8211; 25) Subtitle Indonesia").toSet())
        assertEquals(spellings, searchQueries("Re:Zero kara Hajimeru Isekai Seikatsu 3rd Season").toSet())
        assertEquals(listOf("Sousou no Frieren"), searchQueries("Sousou no Frieren"))
    }

    @Test
    fun aSecondNameInBracketsIsLeftOutOfTheLookup() {
        val film = "Toki wo Kakeru Shoujo [The Girl Who Leapt Through Time]"
        assertEquals(lookupKey("Toki wo Kakeru Shoujo"), lookupKey(film))
        assertEquals(listOf("Toki wo Kakeru Shoujo"), searchQueries(film))
        assertEquals(lookupKey("Byousoku 5 Centimeter"), lookupKey("Byousoku 5 Centimeter [5 Centimeters Per Second]"))
        assertEquals("oshinoko", lookupKey("[Oshi no Ko]"))
        assertNotEquals(lookupKey("Another"), lookupKey("Another [Live Action]"))
        assertNotEquals(lookupKey("Free!"), lookupKey("Free! [Part 2]"))
        // Community lists store this key, so it must not move.
        assertEquals("tokiwokakerushoujothegirlwholeaptthroughtime", matchKey(film))
    }

    @Test
    fun aSecondNameCountsOnlyTogetherWithTheFirst() {
        val lookups = titleLookups("Coquelicot zaka kara [From Up on Poppy Hill]").toMap()
        assertEquals(setOf("coquelicotzakakara", "fromuponpoppyhill"), lookups["Coquelicot zaka kara"])
        assertEquals(setOf("coquelicotzakakara"), lookups["From Up on Poppy Hill"])
        assertEquals(mapOf("Sousou no Frieren" to setOf("sousounofrieren")), titleLookups("Sousou no Frieren").toMap())
    }

    @Test
    fun searchTriesPlainHyphensAndQuotes() {
        assertEquals(listOf("Chou Kaguya-hime!", "Chou Kaguya hime!"), searchQueries("Chou Kaguya-hime!"))
        assertEquals(listOf("Poppin’ Dream – Movie", "Poppin' Dream - Movie"), searchQueries("Poppin’ Dream – Movie"))
    }
}
