package com.fuwanime.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ModeTopBarTest {
    @Test fun wordmarkOnlyFrom480dp() {
        assertFalse(topBarLayout(360, 1f).showWordmark)
        assertFalse(topBarLayout(390, 1f).showWordmark)
        assertEquals(true, topBarLayout(480, 1f).showWordmark)
        assertEquals(true, topBarLayout(600, 1f).showWordmark)
    }

    @Test fun modeIconsDropOnLargeFonts() {
        assertEquals(true, topBarLayout(390, 1f).showModeIcons)
        assertEquals(true, topBarLayout(390, 1.15f).showModeIcons)
        assertFalse(topBarLayout(360, 1.3f).showModeIcons)
        assertFalse(topBarLayout(600, 1.3f).showModeIcons)
    }

    @Test fun navHostHasNoModeFab() {
        val src = File("src/main/java/com/fuwanime/ui/navigation/FuwaNavHost.kt").readText()
        assertFalse(src.contains("ModeNavFab"))
        assertFalse(src.contains("SmallFloatingActionButton"))
    }

    @Test fun libraryTabIconFollowsMode() {
        assertEquals(Tab.LIBRARY.icon, tabIcon(Tab.LIBRARY, reading = false, selected = false))
        assertNotSame(Tab.LIBRARY.icon, tabIcon(Tab.LIBRARY, reading = true, selected = false))
        assertEquals(Tab.HOME.selectedIcon, tabIcon(Tab.HOME, reading = true, selected = true))
    }

    @Test fun modeButtonsExposeOnlyRadioSemantics() {
        val src = File("src/main/java/com/fuwanime/ui/navigation/ModeTopBar.kt").readText()
        assertTrue(src.contains("clearAndSetSemantics"))
        assertTrue(src.contains("role = Role.RadioButton"))
    }
}
