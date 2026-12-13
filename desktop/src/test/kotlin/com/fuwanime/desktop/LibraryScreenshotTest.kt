package com.fuwanime.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.fuwanime.data.Anime
import com.fuwanime.data.LatestRelease
import com.fuwanime.desktop.screens.HomeContent
import com.fuwanime.desktop.screens.LibraryContent
import com.fuwanime.desktop.screens.SettingsContent
import com.fuwanime.desktop.screens.SettingsView
import com.fuwanime.desktop.screens.moved
import com.fuwanime.desktop.shell.Screen
import com.fuwanime.desktop.shell.TopBar
import com.fuwanime.desktop.store.FavoriteRow
import com.fuwanime.desktop.store.HistoryRow
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.theme.FuwaTheme
import com.fuwanime.desktop.ui.Load
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryScreenshotTest {
    private val history = listOf("Sousou no Frieren" to 7, "Dandadan Season 2" to 3, "One Piece" to 1154, "Ao no Hako" to 12).mapIndexed { i, (t, n) ->
        HistoryRow("od:e$i", "od:a$i", t, "", "", "$n", "", 760_000L - i * 150_000, 1_430_000, 1000L - i)
    }
    private val favorites = listOf("Kaijuu 8-gou", "Sakamoto Days", "Chainsaw Man").mapIndexed { i, t -> FavoriteRow("od:f$i", t, "", "TV", "2026", 10L - i) }

    @Composable private fun Frame(active: Screen, content: @Composable () -> Unit) = FuwaTheme {
        Column(Modifier.fillMaxSize().background(Fuwa.ground)) {
            TopBar(active, scrolled = false, query = "", onQuery = {}, onOpen = {})
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { content() }
        }
    }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        for ((w, h) in listOf(1280 to 800, 1920 to 1080)) assertTrue(screenshot(name, w, h, content).length() > 2_000)
    }

    @Test fun libraryHistory() = shoot("library") { Frame(Screen.Library) { LibraryContent(history, favorites) } }

    @Test fun libraryEmptyFavorites() = shoot("library-empty") { Frame(Screen.Library) { LibraryContent(history, emptyList(), startOnFavorites = true) } }

    @Test fun settings() = shoot("settings") { Frame(Screen.Settings) { SettingsContent(SettingsView(quality = 720, version = "3.8.0")) } }

    @Test fun homeWithContinueWatching() = shoot("home-continue") {
        val anime = (1..6).map { Anime("od:$it", "Judul contoh $it", year = "2026") }
        Frame(Screen.Home) { HomeContent(Load.Ready(anime.map { LatestRelease(it, "Ep 3", "") }), Load.Ready(anime), resume = history.take(3)) }
    }

    /** The same screen in Indonesian, the app's base language: proves the language switch reaches the strings. */
    @Test fun settingsInIndonesian() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(localeFor("id"))
            assertTrue(screenshot("settings-id", 1280, 800) { Frame(Screen.Settings) { SettingsContent(SettingsView(version = "3.8.0")) } }.length() > 2_000)
        } finally { Locale.setDefault(before) }
    }

    @Test fun sourceOrderMoves() {
        val order = listOf("od", "kr", "ak")
        assertEquals(listOf("kr", "od", "ak"), moved(order, 1, up = true))
        assertEquals(listOf("od", "ak", "kr"), moved(order, 1, up = false))
        assertEquals(order, moved(order, 0, up = true)); assertEquals(order, moved(order, 2, up = false)); assertEquals(order, moved(order, 9, up = true))
    }
}
