package com.fuwanime.desktop.player

import androidx.compose.ui.input.key.Key

enum class PlayerAction { TogglePlay, Back10, Forward10, Fullscreen, Mute, NextEpisode, Escape, VolumeUp, VolumeDown }

const val SEEK_STEP_MS = 10_000L
const val VOLUME_STEP = 5

/** The player's keys; any other key does nothing. */
fun keyToAction(key: Key): PlayerAction? = when (key) {
    Key.Spacebar, Key.K -> PlayerAction.TogglePlay
    Key.DirectionLeft, Key.J -> PlayerAction.Back10
    Key.DirectionRight, Key.L -> PlayerAction.Forward10
    Key.F -> PlayerAction.Fullscreen
    Key.M -> PlayerAction.Mute
    Key.N -> PlayerAction.NextEpisode
    Key.Escape -> PlayerAction.Escape
    Key.DirectionUp -> PlayerAction.VolumeUp
    Key.DirectionDown -> PlayerAction.VolumeDown
    else -> null
}
