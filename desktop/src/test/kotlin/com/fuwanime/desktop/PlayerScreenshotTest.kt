package com.fuwanime.desktop

import com.fuwanime.data.Episode
import com.fuwanime.data.SourceError
import com.fuwanime.data.SourceException
import com.fuwanime.data.StreamSource
import com.fuwanime.desktop.player.PlayerContent
import com.fuwanime.desktop.player.PlayerState
import com.fuwanime.desktop.player.Playback
import com.fuwanime.desktop.player.UpgradeNote
import com.fuwanime.desktop.theme.FuwaTheme
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerScreenshotTest {
    private val episode = Episode("od:ep-7", "7", "")
    private val p720 = StreamSource("u720", "720p", "Pdrain")
    private val p1080 = StreamSource("u1080", "1080p", "Mega")

    @Test fun playerWithUpgradeNote() {
        val file = screenshot("player", 1280, 800) {
            FuwaTheme {
                PlayerContent(
                    "Sousou no Frieren", episode,
                    PlayerState.Ready(listOf(p720, p1080), p1080, UpgradeNote("1080p", "Mega", p720)),
                    Playback(playing = true, positionMs = 760_000, durationMs = 1_430_000, hasSubtitles = true, volume = 80),
                    controlsAlwaysOn = true, catalogueFor = { if (it == p720) "Otakudesu" else null },
                )
            }
        }
        assertTrue(file.length() > 2_000)
    }

    @Test fun playerError() {
        val file = screenshot("player-error", 1280, 800) {
            FuwaTheme { PlayerContent("Sousou no Frieren", episode, PlayerState.Failed(SourceException(SourceError.StreamUnavailable, "od"), canTryOther = true), Playback()) }
        }
        assertTrue(file.length() > 2_000)
    }
}
