package com.fuwanime

import com.fuwanime.ui.player.MIN_TEXT_SCRIM
import com.fuwanime.ui.player.PILL_SCRIM
import com.fuwanime.ui.player.scrimAlphaAt
import com.fuwanime.ui.player.scrimStops
import com.fuwanime.ui.player.textZones
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerScrimTest {
    @Test fun stopsAreOrderedAndInRange() {
        for (fs in listOf(false, true)) {
            val stops = scrimStops(fs)
            assertTrue(stops.zipWithNext().all { (a, b) -> a.first < b.first })
            assertEquals(0f, stops.first().first, 0f)
            assertEquals(1f, stops.last().first, 0f)
            assertTrue(stops.all { it.second in 0f..1f })
        }
    }

    @Test fun everyTextRowSitsOnAtLeastTheMinimumScrim() {
        for (fs in listOf(false, true)) {
            val stops = scrimStops(fs)
            for (zone in textZones(fs)) {
                for (i in 0..100) {
                    val p = zone.start + (zone.endInclusive - zone.start) * i / 100f
                    assertTrue("fs=$fs p=$p", scrimAlphaAt(stops, p) >= MIN_TEXT_SCRIM - 1e-4f)
                }
            }
        }
    }

    @Test fun middleOfTheFrameIsNotDimmed() {
        assertEquals(0f, scrimAlphaAt(scrimStops(false), 0.5f), 0f)
    }

    private val player = File(System.getProperty("user.dir"), "src/main/java/com/fuwanime/ui/player")

    @Test fun noBlurOverVideo() {
        val banned = Regex("""hazeEffect|\.blur\(|RenderEffect""")
        val hits = player.walkTopDown().filter { it.extension == "kt" && banned.containsMatchIn(it.readText()) }.toList()
        assertEquals(emptyList<File>(), hits)
    }

    /** A black plate under white text must be at least [MIN_TEXT_SCRIM]; mid-gradient and decorative fills are whitelisted by line. */
    @Test fun blackPlatesInPlayerScreenAreOpaqueEnough() {
        val rx = Regex("""Color\.Black\.copy\(alpha = (0\.\d+)f\)""")
        val low = File(player, "PlayerScreen.kt").readLines().mapIndexedNotNull { i, l ->
            rx.findAll(l).firstOrNull { it.groupValues[1].toFloat() < MIN_TEXT_SCRIM }?.let { "line ${i + 1}: ${l.trim()}" }
        }
        assertEquals(emptyList<String>(), low)
        assertTrue(PILL_SCRIM >= MIN_TEXT_SCRIM)
    }
}
