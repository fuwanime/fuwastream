package com.fuwanime.desktop

import com.fuwanime.desktop.player.VlcEngine
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Runs only where libVLC is installed (CI sets FUWA_VLC=1). It proves the native library loads and accepts our
 * options on Linux; it does not prove a stream plays, which needs a real machine with a screen.
 */
class VlcEngineTest {
    @Test fun engineStartsAndStopsWithInstalledVlc() {
        assumeTrue(System.getProperty("fuwa.vlc") == "1")
        val engine = VlcEngine()
        engine.setVolume(60); engine.setMuted(true)
        engine.release()
    }
}
