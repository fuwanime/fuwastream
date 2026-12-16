package com.fuwanime.ui.navigation

import com.fuwanime.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ModeTopBarTest {
    @Test fun centreButtonNamesTheActiveMode() {
        assertEquals(R.string.mode_anime, modeActive(reading = false))
        assertEquals(R.string.mode_manga, modeActive(reading = true))
    }

    @Test fun switchSitsInTheBottomBarNotTheTopBar() {
        val nav = File("src/main/java/com/fuwanime/ui/navigation/FuwaNavHost.kt").readText()
        val top = File("src/main/java/com/fuwanime/ui/navigation/ModeTopBar.kt").readText()
        assertEquals(2, Regex("ModeNavButton\\(").findAll(nav).count()) // bottom bar + rail
        assertFalse(top.contains("ToggleButton"))
        assertTrue(top.contains("role = Role.Switch"))
    }

    @Test fun libraryTabIconFollowsMode() {
        assertEquals(Tab.LIBRARY.icon, tabIcon(Tab.LIBRARY, reading = false, selected = false))
        assertNotSame(Tab.LIBRARY.icon, tabIcon(Tab.LIBRARY, reading = true, selected = false))
        assertEquals(Tab.HOME.selectedIcon, tabIcon(Tab.HOME, reading = true, selected = true))
    }

    @Test fun avatarSitsTopRightAndOpensTheSheet() {
        val top = File("src/main/java/com/fuwanime/ui/navigation/ModeTopBar.kt").readText()
        val nav = File("src/main/java/com/fuwanime/ui/navigation/FuwaNavHost.kt").readText()
        // Settings comes before the avatar in the row, so the avatar is the last item on the right.
        assertTrue(top.indexOf("TopBarAvatar(profile") > top.indexOf("R.string.browse_settings"))
        assertTrue(top.contains("Role.Button"))
        assertTrue(nav.contains("ProfileSheet("))
        assertTrue(nav.contains("reduceMotion = reduceMotion"))
    }

    @Test fun trakteerSettingsAccountAndAvatarSitInOrder() {
        val top = File("src/main/java/com/fuwanime/ui/navigation/ModeTopBar.kt").readText()
        val settings = File("src/main/java/com/fuwanime/ui/settings/SettingsScreen.kt").readText()
        assertFalse(top.contains("onSearch"))
        assertTrue(top.contains("onSupport"))
        assertTrue(top.contains("Icons.Rounded.Favorite"))
        assertTrue(top.indexOf("R.string.browse_settings") > top.indexOf("Icons.Rounded.Favorite"))
        assertTrue(top.indexOf("R.string.account_section_title") > top.indexOf("R.string.browse_settings"))
        assertTrue(top.indexOf("TopBarAvatar(profile") > top.indexOf("R.string.account_section_title"))
        assertFalse(settings.contains("https://trakteer.id"))
    }
}
