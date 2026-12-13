package com.fuwanime.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.fuwanime.desktop.player.PlayerScreen
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fuwanime.desktop.screens.DetailScreen
import com.fuwanime.desktop.screens.ExploreScreen
import com.fuwanime.desktop.screens.HomeScreen
import com.fuwanime.desktop.screens.ScheduleScreen
import com.fuwanime.desktop.shell.Navigator
import com.fuwanime.desktop.shell.Screen
import com.fuwanime.desktop.shell.TopBar
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.theme.FuwaTheme

/** The window's content: the top bar over the current screen. [graph] is null only in layout tests. */
@Composable
fun App(graph: AppGraph? = null, nav: Navigator = remember { Navigator() }, fullscreen: Boolean = false, onFullscreen: (Boolean) -> Unit = {}) {
    FuwaTheme {
        var query by remember { mutableStateOf("") }
        val screen = nav.current
        // The player owns the whole window: no top bar, and leaving it always leaves fullscreen too.
        if (screen is Screen.Player && graph != null) {
            val scope = rememberCoroutineScope()
            key(screen.episode.id) {
                PlayerScreen(
                    deps = graph.playerDeps(), episode = screen.episode, title = screen.title, startMs = 0,
                    fullscreen = fullscreen, onFullscreen = onFullscreen,
                    onNext = {
                        scope.launch {
                            graph.repository.adjacentEpisode(screen.animeId, screen.episode, newer = true)?.let { next ->
                                nav.back(); nav.go(Screen.Player(screen.animeId, screen.title, next))
                            }
                        }
                    },
                    onBack = { onFullscreen(false); nav.back() },
                )
            }
            return@FuwaTheme
        }
        // One scroll position per screen instance: going back to a list finds it where it was left.
        key(screen) {
            val listState = rememberLazyListState()
            val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
            Column(Modifier.fillMaxSize().background(Fuwa.ground)) {
                TopBar(
                    active = nav.root, scrolled = scrolled, query = query,
                    // Typing anywhere is a search: it lands on Explore.
                    onQuery = { query = it; if (nav.current != Screen.Explore) nav.go(Screen.Explore) },
                    onOpen = { if (it != Screen.Explore) query = ""; nav.go(it) },
                )
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    val repo = graph?.repository
                    when {
                        repo == null -> Placeholder(screen)
                        screen == Screen.Home -> HomeScreen(repo, listState) { repo.prime(it); nav.go(Screen.Detail(it.id)) }
                        screen == Screen.Explore -> ExploreScreen(repo, query, listState, onClearQuery = { query = "" }) { repo.prime(it); nav.go(Screen.Detail(it.id)) }
                        screen == Screen.Schedule -> ScheduleScreen(repo, favoriteIds = emptySet(), listState) { repo.prime(it); nav.go(Screen.Detail(it.id)) }
                        screen is Screen.Detail -> DetailScreen(repo, screen.animeId, watchedIds = emptySet(), listState) { title, e -> nav.go(Screen.Player(screen.animeId, title, e)) }
                        else -> Placeholder(screen)
                    }
                }
            }
        }
    }
}

/** Destinations whose screen has not landed yet show their name. */
@Composable
private fun Placeholder(screen: Screen) {
    Text(screen::class.simpleName.orEmpty(), color = Fuwa.meta, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp))
}
