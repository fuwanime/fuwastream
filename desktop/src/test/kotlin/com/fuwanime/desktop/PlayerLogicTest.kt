package com.fuwanime.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import com.fuwanime.data.EpisodeStream
import com.fuwanime.data.SourceError
import com.fuwanime.data.SourceException
import com.fuwanime.data.StreamSource
import com.fuwanime.desktop.player.PlayerAction
import com.fuwanime.desktop.player.PlayerDeps
import com.fuwanime.desktop.player.PlayerEngine
import com.fuwanime.desktop.player.PlayerModel
import com.fuwanime.desktop.player.PlayerState
import com.fuwanime.desktop.player.Playback
import com.fuwanime.desktop.player.UPGRADE_NOTE_MS
import com.fuwanime.desktop.player.catalogueOf
import com.fuwanime.desktop.player.chipEntries
import com.fuwanime.desktop.player.clock
import com.fuwanime.desktop.player.keyToAction
import com.fuwanime.desktop.player.sourceLabel
import com.fuwanime.desktop.player.vlcOptions
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerLogicTest {
    private class FakeEngine : PlayerEngine {
        override val playback = MutableStateFlow(Playback())
        override val frame = MutableStateFlow<ImageBitmap?>(null)
        val opened = mutableListOf<Triple<String, Map<String, String>, Long>>()
        override fun open(url: String, headers: Map<String, String>, startMs: Long) {
            opened += Triple(url, headers, startMs)
            playback.value = Playback(positionMs = startMs)
        }
        override fun setPlaying(playing: Boolean) {}
        override fun seekTo(positionMs: Long) {}
        override fun setVolume(volume: Int) {}
        override fun setMuted(muted: Boolean) {}
        override fun setSubtitles(on: Boolean) {}
        override fun release() {}
        fun started(at: Long = 0) = playback.update { it.copy(started = true, playing = true, positionMs = at) }
        fun fail(at: Long = 0) = playback.update { it.copy(failed = true, playing = false, positionMs = at) }
    }

    private fun src(q: Int, server: String = "Pdrain") = StreamSource("https://v.test/$server-$q.mp4", "${q}p", server)
    private val p360 = src(360); private val p480 = src(480); private val p720 = src(720); private val p1080 = src(1080, "Mega")

    private fun TestScope.model(
        engine: FakeEngine,
        stream: Result<EpisodeStream> = Result.success(EpisodeStream(null, listOf(p360, p480, p720))),
        alternate: Result<EpisodeStream> = Result.failure(IOException("none")),
        higher: List<StreamSource> = emptyList(),
        saved: MutableList<Long> = mutableListOf(),
        startMs: Long = 0,
    ) = PlayerModel(
        backgroundScope, engine,
        PlayerDeps(
            stream = { stream }, alternate = { _, _ -> alternate }, higher = { _, _, _, _ -> Result.success(higher) },
            headers = { mapOf("User-Agent" to "UA") }, savePosition = { pos, _ -> saved += pos },
        ),
        episodeId = "od:ep-7", title = "Frieren", number = "7", startMs = startMs,
    ).also { it.start(); runCurrent() }

    @Test fun startsOnTheSourceClosestToThePreferredQuality() = runTest {
        val engine = FakeEngine()
        val m = model(engine, startMs = 760_000)
        assertEquals(p720, (m.state.value as PlayerState.Ready).current)
        assertEquals(Triple(p720.url, mapOf("User-Agent" to "UA"), 760_000L), engine.opened.single())
    }

    @Test fun emptySourcesIsErrorNotEnd() = runTest {
        val m = model(FakeEngine(), stream = Result.success(EpisodeStream(null, emptyList())))
        val failed = m.state.value as PlayerState.Failed
        assertEquals("od", (failed.error as SourceException).source)
        assertEquals(SourceError.StreamUnavailable, (failed.error as SourceException).error)
        assertTrue(failed.canTryOther)
    }

    @Test fun deadSourceStepsDownAtTheSamePosition() = runTest {
        val engine = FakeEngine()
        val m = model(engine)
        engine.fail(at = 42_000); runCurrent()
        assertEquals(p480, (m.state.value as PlayerState.Ready).current)
        assertEquals(42_000L, engine.opened.last().third)
    }

    @Test fun whenEverySourceDiesTheOtherCatalogueIsAskedOnceThenItIsAnError() = runTest {
        val engine = FakeEngine()
        val other = src(480, "Kurama")
        val m = model(engine, stream = Result.success(EpisodeStream(null, listOf(p360))), alternate = Result.success(EpisodeStream(null, listOf(other))))
        engine.fail(); runCurrent()
        assertEquals(other, (m.state.value as PlayerState.Ready).current)
        engine.fail(); runCurrent()
        val failed = m.state.value as PlayerState.Failed
        assertFalse(failed.canTryOther)
    }

    @Test fun chipSkipsNothingAndNeverPicksAFailedSourceAgain() = runTest {
        val engine = FakeEngine()
        val m = model(engine)
        engine.fail(); runCurrent(); engine.fail(); runCurrent()
        assertEquals(listOf(p720.url, p480.url, p360.url), engine.opened.map { it.first })
        assertEquals(p360, (m.state.value as PlayerState.Ready).current)
    }

    @Test fun upgradeSwitchesShowsANoteAndUndoRestoresTheSource() = runTest {
        val engine = FakeEngine()
        val m = model(engine, higher = listOf(p1080))
        engine.started(at = 5_000); runCurrent()
        val upgraded = m.state.value as PlayerState.Ready
        assertEquals(p1080, upgraded.current)
        assertEquals("1080p", upgraded.note?.quality); assertEquals("Mega", upgraded.note?.from)
        assertEquals(5_000L, engine.opened.last().third)
        // The upgraded source came from another catalogue: its label must not claim the episode's own.
        assertNull(m.catalogueFor(p1080)); assertEquals("Otakudesu", m.catalogueFor(p720))
        m.undoUpgrade(); runCurrent()
        val back = m.state.value as PlayerState.Ready
        assertEquals(p720, back.current); assertNull(back.note)
    }

    @Test fun upgradedSourceThatDiesGoesBackToTheOneThatWorked() = runTest {
        val engine = FakeEngine()
        val m = model(engine, higher = listOf(p1080))
        engine.started(at = 5_000); runCurrent()
        assertEquals(p1080, (m.state.value as PlayerState.Ready).current)
        engine.fail(at = 6_000); runCurrent()
        val back = m.state.value as PlayerState.Ready
        assertEquals(p720, back.current); assertNull(back.note)
        assertEquals(6_000L, engine.opened.last().third)
    }

    @Test fun aManualPickDuringTheUpgradeLookupIsNotOverridden() = runTest {
        val engine = FakeEngine()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val m = PlayerModel(
            backgroundScope, engine,
            PlayerDeps(
                stream = { Result.success(EpisodeStream(null, listOf(p360, p480, p720))) }, alternate = { _, _ -> Result.failure(IOException()) },
                higher = { _, _, _, _ -> gate.await(); Result.success(listOf(p1080)) }, headers = { emptyMap() },
            ),
            episodeId = "od:ep-7", title = "Frieren", number = "7",
        ).also { it.start(); runCurrent() }
        engine.started(); runCurrent()
        m.select(p480); runCurrent()
        engine.started(); gate.complete(Unit); runCurrent()
        assertEquals(p480, (m.state.value as PlayerState.Ready).current)
    }

    @Test fun replayStartsTheEpisodeAgain() = runTest {
        val engine = FakeEngine()
        val m = model(engine, startMs = 700_000)
        m.replay(); runCurrent()
        assertEquals(0L, engine.opened.last().third); assertEquals(p720.url, engine.opened.last().first)
    }

    @Test fun aFailingSaveDoesNotStopThePlayer() = runTest {
        val engine = FakeEngine()
        val m = PlayerModel(
            backgroundScope, engine,
            PlayerDeps(
                stream = { Result.success(EpisodeStream(null, listOf(p480, p720))) }, alternate = { _, _ -> Result.failure(IOException()) },
                higher = { _, _, _, _ -> Result.success(emptyList()) }, headers = { emptyMap() }, savePosition = { _, _ -> throw IOException("disk full") },
            ),
            episodeId = "od:ep-7", title = "Frieren", number = "7",
        ).also { it.start(); runCurrent() }
        engine.started(at = 20_000); runCurrent()
        engine.fail(at = 21_000); runCurrent()
        assertEquals(p480, (m.state.value as PlayerState.Ready).current)
        m.saveNow()
    }

    @Test fun onlyTheRealEndCountsAsEnded() {
        assertTrue(com.fuwanime.desktop.player.reachedEnd(1_425_000, 1_430_000))
        assertFalse(com.fuwanime.desktop.player.reachedEnd(300_000, 1_430_000))
        assertFalse(com.fuwanime.desktop.player.reachedEnd(0, 0))
        assertTrue(com.fuwanime.desktop.player.reachedEnd(20_000, 20_000))
    }

    @Test fun upgradeNoteLeavesByItself() = runTest {
        val engine = FakeEngine()
        val m = model(engine, higher = listOf(p1080))
        engine.started(); runCurrent()
        advanceTimeBy(UPGRADE_NOTE_MS + 1); runCurrent()
        val ready = m.state.value as PlayerState.Ready
        assertNull(ready.note); assertEquals(p1080, ready.current)
    }

    @Test fun noUpgradeWhenNothingHigherExists() = runTest {
        val engine = FakeEngine()
        val m = model(engine)
        engine.started(); runCurrent()
        assertEquals(p720, (m.state.value as PlayerState.Ready).current)
        assertEquals(1, engine.opened.size)
    }

    @Test fun positionIsSavedEveryTenSeconds() = runTest {
        val engine = FakeEngine(); val saved = mutableListOf<Long>()
        model(engine, saved = saved)
        engine.started(at = 1_000); runCurrent()
        engine.started(at = 9_000); runCurrent()
        engine.started(at = 11_500); runCurrent()
        assertEquals(listOf(11_500L), saved)
    }

    @Test fun chipListsSharpestFirstAndMarksTheCurrent() {
        val entries = chipEntries(listOf(p360, p1080, p720, p720), p720) { if (it == p1080) null else "Otakudesu" }
        assertEquals(listOf("Mega · 1080p", "Otakudesu · 720p", "Otakudesu · 360p"), entries.map { it.label })
        assertEquals(listOf(false, true, false), entries.map { it.current })
    }

    @Test fun labelsAndCatalogues() {
        assertEquals("Otakudesu", catalogueOf("od:abc")); assertEquals("Kuramanime", catalogueOf("kr:1")); assertNull(catalogueOf("12345"))
        assertEquals("720p", sourceLabel(StreamSource("u", "720p", ""), null))
    }

    @Test fun keyMapMatchesSpec() {
        assertEquals(PlayerAction.TogglePlay, keyToAction(Key.Spacebar)); assertEquals(PlayerAction.TogglePlay, keyToAction(Key.K))
        assertEquals(PlayerAction.Back10, keyToAction(Key.DirectionLeft)); assertEquals(PlayerAction.Back10, keyToAction(Key.J))
        assertEquals(PlayerAction.Forward10, keyToAction(Key.DirectionRight)); assertEquals(PlayerAction.Forward10, keyToAction(Key.L))
        assertEquals(PlayerAction.Fullscreen, keyToAction(Key.F)); assertEquals(PlayerAction.Mute, keyToAction(Key.M))
        assertEquals(PlayerAction.NextEpisode, keyToAction(Key.N)); assertEquals(PlayerAction.Escape, keyToAction(Key.Escape))
        assertEquals(PlayerAction.VolumeUp, keyToAction(Key.DirectionUp)); assertEquals(PlayerAction.VolumeDown, keyToAction(Key.DirectionDown))
        assertNull(keyToAction(Key.A))
    }

    @Test fun vlcOptionsCarryHeaders() {
        val options = vlcOptions(mapOf("User-Agent" to "UA/1", "Referer" to "https://ak.test/", "Origin" to "https://ak.test"), startMs = 125_900).toList()
        assertEquals(listOf(":http-user-agent=UA/1", ":http-referrer=https://ak.test/", ":start-time=125"), options)
        assertEquals(emptyList<String>(), vlcOptions(emptyMap()).toList())
    }

    @Test fun clockFormats() {
        assertEquals("12:40", clock(760_000)); assertEquals("1:02:03", clock(3_723_000)); assertEquals("0:00", clock(-5))
    }
}
