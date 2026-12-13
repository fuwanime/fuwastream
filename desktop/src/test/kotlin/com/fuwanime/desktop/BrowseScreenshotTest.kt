package com.fuwanime.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.fuwanime.data.Anime
import com.fuwanime.data.Episode
import com.fuwanime.data.LatestRelease
import com.fuwanime.data.SortOrder
import com.fuwanime.data.SourceError
import com.fuwanime.data.SourceException
import com.fuwanime.desktop.screens.DetailContent
import com.fuwanime.desktop.screens.ExploreContent
import com.fuwanime.desktop.screens.ExploreState
import com.fuwanime.desktop.screens.HomeContent
import com.fuwanime.desktop.screens.ScheduleContent
import com.fuwanime.desktop.screens.daysFrom
import com.fuwanime.desktop.shell.Screen
import com.fuwanime.desktop.shell.TopBar
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.theme.FuwaTheme
import com.fuwanime.desktop.ui.Load
import java.time.DayOfWeek
import org.junit.Assert.assertTrue
import org.junit.Test

/** Each screen drawn with real-looking data, for review against the design (covers stay blank: no network in tests). */
class BrowseScreenshotTest {
    private val titles = listOf(
        "One Piece", "Sousou no Frieren", "Dandadan Season 2", "Spy x Family Season 3", "Kaijuu 8-gou", "Boku no Hero Academia: Final Season",
        "Jujutsu Kaisen: Shimetsu Kaiyuu", "Chainsaw Man", "Ao no Hako", "Sakamoto Days", "Kimetsu no Yaiba", "Yofukashi no Uta Season 2",
    )
    private val anime = titles.mapIndexed { i, t ->
        Anime(id = "od:$i", title = t, type = if (i % 5 == 4) "Movie" else "TV", year = "2026", status = "ONGOING", studio = "Madhouse",
            genres = listOf("Action", "Adventure", "Fantasy"), nextAirTime = "2${i % 4}:30 WIB",
            synopsis = "Setelah sang pahlawan mengalahkan Raja Iblis, penyihir elf Frieren menyadari betapa sedikit yang ia ketahui tentang teman seperjalanannya. Ia memulai perjalanan baru untuk memahami manusia, ditemani murid muda yang mewarisi sihirnya.")
    }
    private val episodes = (1..12).map { Episode(id = "e$it", number = "$it", title = "", releaseDate = "${it + 1} Des 2026") }

    @Composable private fun Frame(active: Screen, query: String = "", content: @Composable () -> Unit) = FuwaTheme {
        Column(Modifier.fillMaxSize().background(Fuwa.ground)) {
            TopBar(active, scrolled = false, query = query, onQuery = {}, onOpen = {})
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { content() }
        }
    }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        for ((w, h) in listOf(1280 to 800, 1920 to 1080)) assertTrue(screenshot(name, w, h, content).length() > 2_000)
    }

    @Test fun home() = shoot("home") {
        Frame(Screen.Home) { HomeContent(Load.Ready(anime.map { LatestRelease(it, "Ep ${it.id.substringAfter(':').toInt() + 7}", "") }), Load.Ready(anime.reversed())) }
    }

    @Test fun homeLoading() = shoot("home-loading") { Frame(Screen.Home) { HomeContent(Load.Loading, Load.Loading) } }

    @Test fun explore() = shoot("explore") {
        Frame(Screen.Explore, "frieren") { ExploreContent(ExploreState(items = anime, loading = false), SortOrder.POPULAR, "frieren") }
    }

    @Test fun exploreEmpty() = shoot("explore-empty") {
        Frame(Screen.Explore, "zzzz") { ExploreContent(ExploreState(loading = false), SortOrder.POPULAR, "zzzz") }
    }

    @Test fun exploreError() = shoot("explore-error") {
        Frame(Screen.Explore) { ExploreContent(ExploreState(loading = false, error = SourceException(SourceError.NotFound, "kr")), SortOrder.POPULAR, "") }
    }

    @Test fun detail() = shoot("detail") {
        Frame(Screen.Home) { DetailContent(Load.Ready(anime[1]), Load.Ready(episodes), watchedIds = setOf("e1", "e2", "e3", "e4", "e5", "e6")) }
    }

    @Test fun schedule() = shoot("schedule") {
        val days = daysFrom(DayOfWeek.SATURDAY)
        Frame(Screen.Schedule) { ScheduleContent(days, days.first(), Load.Ready(anime.take(7)), favoriteIds = setOf("od:1", "od:4")) }
    }
}
