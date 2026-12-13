package com.fuwanime.desktop.player

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.StateFlow

/** What the engine reports back; one immutable snapshot so the UI never reads half an update. */
data class Playback(
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    /** True once the first frame of the current media is playing. */
    val started: Boolean = false,
    val ended: Boolean = false,
    val failed: Boolean = false,
    val volume: Int = 100,
    val muted: Boolean = false,
    val hasSubtitles: Boolean = false,
    val subtitlesOn: Boolean = true,
)

/** The video player, behind an interface so the player's decisions are tested without a native library. */
interface PlayerEngine {
    val playback: StateFlow<Playback>
    val frame: StateFlow<ImageBitmap?>
    fun open(url: String, headers: Map<String, String>, startMs: Long)
    fun setPlaying(playing: Boolean)
    fun seekTo(positionMs: Long)
    fun setVolume(volume: Int)
    fun setMuted(muted: Boolean)
    fun setSubtitles(on: Boolean)
    fun release()
}

/** libVLC media options for the request headers a stream needs. VLC has no option for Origin, so it is dropped. */
fun vlcOptions(headers: Map<String, String>, startMs: Long = 0): Array<String> = buildList {
    headers["User-Agent"]?.let { add(":http-user-agent=$it") }
    headers["Referer"]?.let { add(":http-referrer=$it") }
    if (startMs > 0) add(":start-time=${startMs / 1000}")
}.toTypedArray()
