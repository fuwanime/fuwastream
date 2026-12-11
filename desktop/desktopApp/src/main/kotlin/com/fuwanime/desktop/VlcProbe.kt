package com.fuwanime.desktop

import uk.co.caprica.vlcj.factory.MediaPlayerFactory
import uk.co.caprica.vlcj.player.component.EmbeddedMediaPlayerComponent

/** Temporary diagnostic used to prove the local VLC runtime can decode and embed a stream. */
fun main() {
    val factory = MediaPlayerFactory("--vout=dummy", "--no-audio")
    val player = factory.mediaPlayers().newMediaPlayer()
    try {
        println("VLC=" + factory.application().version())
        player.media().play("https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8")
        Thread.sleep(8_000)
        println("STATE=" + player.status().state() + " TIME=" + player.status().time() + " LENGTH=" + player.status().length())
    } finally {
        player.release()
        factory.release()
    }
    val component = runCatching { EmbeddedMediaPlayerComponent() }
    println("EMBEDDED=" + component.isSuccess + " " + component.exceptionOrNull())
    component.getOrNull()?.release()
}
