package com.fuwanime

import com.fuwanime.data.ProfileRules
import com.fuwanime.data.Rarity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BorderRarityTest {
    private val sakura = ProfileRules.border(ProfileRules.BORDER_SAKURA)!!
    private val ocean = ProfileRules.border(ProfileRules.BORDER_OCEAN)!!
    private val gold = ProfileRules.border(ProfileRules.BORDER_GOLD)!!

    @Test fun tiers() {
        assertEquals(Rarity.COMMON, sakura.rarity)
        assertEquals(Rarity.RARE, ocean.rarity)
        assertEquals(Rarity.EPIC, gold.rarity)
    }

    @Test fun ringHasNoSeamAndTwoTonesAboveCommon() {
        ProfileRules.borders.forEach { b -> ProfileRules.ringColors(b).let { assertEquals(it.first(), it.last()) } }
        assertEquals(setOf(sakura.color), ProfileRules.ringColors(sakura).toSet())
        assertEquals(setOf(ocean.color, ocean.color2), ProfileRules.ringColors(ocean).toSet())
    }

    @Test fun onlyEpicTurnsAndReduceMotionStopsIt() {
        assertTrue(ProfileRules.ringAnimates(gold, reduceMotion = false))
        assertFalse(ProfileRules.ringAnimates(gold, reduceMotion = true))
        assertFalse(ProfileRules.ringAnimates(ocean, reduceMotion = false))
        assertFalse(ProfileRules.ringAnimates(null, reduceMotion = false))
    }
}
