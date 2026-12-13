package com.fuwanime.desktop

import com.fuwanime.desktop.shell.Navigator
import com.fuwanime.desktop.shell.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigatorTest {
    @Test fun backFromRootReturnsFalse() = assertFalse(Navigator().back())

    @Test fun detailThenPlayerUnwindsInOrder() {
        val nav = Navigator()
        nav.go(Screen.Detail("od:a")); nav.go(Screen.Player(com.fuwanime.data.Anime("od:a", "A"), com.fuwanime.data.Episode("od:a-1", "1", "")))
        assertTrue(nav.back()); assertEquals(Screen.Detail("od:a"), nav.current)
        assertTrue(nav.back()); assertEquals(Screen.Home, nav.current)
    }

    @Test fun topLevelLinkReplacesTheStack() {
        val nav = Navigator()
        nav.go(Screen.Detail("od:a")); nav.go(Screen.Library)
        assertEquals(listOf<Screen>(Screen.Library), nav.stack)
        assertEquals(Screen.Library, nav.root)
    }

    @Test fun openingTheSameScreenTwiceDoesNotStack() {
        val nav = Navigator()
        nav.go(Screen.Detail("od:a")); nav.go(Screen.Detail("od:a"))
        assertEquals(2, nav.stack.size)
    }
}
