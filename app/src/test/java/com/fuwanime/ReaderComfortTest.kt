package com.fuwanime

import com.fuwanime.data.backup.settingTypeAccepted
import com.fuwanime.data.local.ReaderMode
import com.fuwanime.ui.manga.ReaderFilter
import com.fuwanime.ui.manga.TapAction
import com.fuwanime.ui.manga.TapLayout
import com.fuwanime.ui.manga.brightnessValue
import com.fuwanime.ui.manga.filterMatrix
import com.fuwanime.ui.manga.tapAction
import com.fuwanime.ui.manga.volumeAction
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderComfortTest {
    private fun tap(x: Float, l: TapLayout, m: ReaderMode = ReaderMode.SINGLE_PAGE) = tapAction(x, 100f, l, m)

    @Test fun offAlwaysToggles() {
        for (x in listOf(0f, 10f, 50f, 90f, 100f)) assertEquals(TapAction.TOGGLE_CONTROLS, tap(x, TapLayout.OFF, ReaderMode.WEBTOON))
    }

    @Test fun edgesBoundaries() {
        assertEquals(TapAction.PREV, tap(0f, TapLayout.EDGES))
        assertEquals(TapAction.PREV, tap(24.9f, TapLayout.EDGES))
        assertEquals(TapAction.TOGGLE_CONTROLS, tap(25f, TapLayout.EDGES))
        assertEquals(TapAction.TOGGLE_CONTROLS, tap(50f, TapLayout.EDGES))
        assertEquals(TapAction.TOGGLE_CONTROLS, tap(75f, TapLayout.EDGES))
        assertEquals(TapAction.NEXT, tap(75.1f, TapLayout.EDGES))
        assertEquals(TapAction.NEXT, tap(100f, TapLayout.EDGES))
    }

    @Test fun thirdsBoundaries() {
        assertEquals(TapAction.PREV, tap(33f, TapLayout.THIRDS))
        assertEquals(TapAction.TOGGLE_CONTROLS, tap(34f, TapLayout.THIRDS))
        assertEquals(TapAction.TOGGLE_CONTROLS, tap(66f, TapLayout.THIRDS))
        assertEquals(TapAction.NEXT, tap(67f, TapLayout.THIRDS))
    }

    @Test fun rightToLeftFlips() {
        assertEquals(TapAction.NEXT, tap(5f, TapLayout.EDGES, ReaderMode.RIGHT_TO_LEFT))
        assertEquals(TapAction.PREV, tap(95f, TapLayout.EDGES, ReaderMode.RIGHT_TO_LEFT))
        assertEquals(TapAction.TOGGLE_CONTROLS, tap(50f, TapLayout.EDGES, ReaderMode.RIGHT_TO_LEFT))
    }

    @Test fun volumeKeys() {
        assertEquals(TapAction.PREV, volumeAction(true, ReaderMode.SINGLE_PAGE))
        assertEquals(TapAction.NEXT, volumeAction(false, ReaderMode.WEBTOON))
        assertEquals(TapAction.NEXT, volumeAction(true, ReaderMode.RIGHT_TO_LEFT))
        assertEquals(TapAction.PREV, volumeAction(false, ReaderMode.RIGHT_TO_LEFT))
    }

    @Test fun brightness() {
        assertNull(brightnessValue(0))
        assertNull(brightnessValue(101))
        assertNull(brightnessValue(-1))
        assertEquals(0.01f, brightnessValue(1)!!, 1e-6f)
        assertEquals(1f, brightnessValue(100)!!, 1e-6f)
    }

    @Test fun filters() {
        assertNull(filterMatrix(ReaderFilter.NONE))
        ReaderFilter.entries.filter { it != ReaderFilter.NONE }.forEach { f ->
            val m = filterMatrix(f)!!
            assertEquals(20, m.size)
            assertArrayEquals(floatArrayOf(0f, 0f, 0f, 1f, 0f), m.copyOfRange(15, 20), 0f)
        }
        val g = filterMatrix(ReaderFilter.GRAYSCALE)!!
        assertEquals(1f, g[0] + g[1] + g[2], 1e-3f)
        assertTrue(g.copyOfRange(0, 5).contentEquals(g.copyOfRange(5, 10)))
    }

    @Test fun backupKeys() {
        assertTrue(settingTypeAccepted("manga_tap_zones", "string"))
        assertTrue(settingTypeAccepted("manga_filter", "string"))
        assertTrue(settingTypeAccepted("manga_volume_keys", "boolean"))
        assertTrue(settingTypeAccepted("manga_dual_cover_alone", "boolean"))
        assertTrue(settingTypeAccepted("manga_brightness", "int"))
        assertTrue(!settingTypeAccepted("manga_brightness", "string"))
    }
}
