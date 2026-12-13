package com.fuwanime.desktop.shell

import androidx.compose.runtime.mutableStateListOf

sealed interface Screen {
    data object Home : Screen
    data object Explore : Screen
    data object Schedule : Screen
    data object Library : Screen
    data object Settings : Screen
    data class Detail(val animeId: String) : Screen
    data class Player(val animeId: String, val title: String, val episode: com.fuwanime.data.Episode) : Screen
}

/** The five destinations of the top bar; opening one replaces the whole stack. */
val TOP_LEVEL = listOf(Screen.Home, Screen.Explore, Screen.Schedule, Screen.Library, Screen.Settings)

/** A back stack small enough not to need a navigation library. */
class Navigator(start: Screen = Screen.Home) {
    private val _stack = mutableStateListOf(start)
    val stack: List<Screen> get() = _stack
    val current: Screen get() = _stack.last()

    /** The top-bar item to mark active: the root the current screen was opened from. */
    val root: Screen get() = _stack.first()

    fun go(screen: Screen) {
        if (screen in TOP_LEVEL) { _stack.clear(); _stack.add(screen) } else if (current != screen) _stack.add(screen)
    }

    /** False at a root: the caller decides what Back means there (nothing, on desktop). */
    fun back(): Boolean = if (_stack.size > 1) { _stack.removeAt(_stack.lastIndex); true } else false
}
