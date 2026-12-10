package com.fuwanime

import com.fuwanime.data.matchKey
import com.fuwanime.data.searchQuery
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
}
