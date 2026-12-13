package com.fuwanime.desktop.player

import com.fuwanime.data.EpisodeStream
import com.fuwanime.data.SourceError
import com.fuwanime.data.SourceException
import com.fuwanime.data.StreamSource
import com.fuwanime.data.closestTo
import com.fuwanime.data.nextLowerThan
import com.fuwanime.data.upgradeTarget
import com.fuwanime.desktop.ui.sourceName
import com.fuwanime.util.runSuspendCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val UPGRADE_NOTE_MS = 4_000L
const val CONTROLS_HIDE_MS = 2_500L
const val SAVE_EVERY_MS = 10_000L

/** One line of the source chip's list. */
data class ChipEntry(val source: StreamSource, val label: String, val current: Boolean)

/** "Otakudesu · 1080p": where the picture comes from and how sharp it is. Unknown parts are left out. */
fun sourceLabel(source: StreamSource, catalogue: String?): String =
    listOfNotNull(catalogue ?: source.server.takeIf { it.isNotBlank() }, source.quality.takeIf { it.isNotBlank() }).joinToString(" · ")

/** The catalogue an episode id belongs to ("od:..." is Otakudesu), or null for the legacy API. */
fun catalogueOf(episodeId: String): String? = sourceName(episodeId.substringBefore(':', "").takeIf { it.isNotEmpty() })

/** The chip's list: sharpest first, each source once, the playing one marked. */
fun chipEntries(sources: List<StreamSource>, current: StreamSource?, catalogueOf: (StreamSource) -> String?): List<ChipEntry> =
    sources.distinctBy { it.url }.sortedByDescending { it.height }.map { ChipEntry(it, sourceLabel(it, catalogueOf(it)), it.url == current?.url) }

/** Shown for a few seconds after the app raised the quality by itself, with a way back. */
data class UpgradeNote(val quality: String, val from: String, val previous: StreamSource)

sealed interface PlayerState {
    data object Loading : PlayerState
    data class Ready(val sources: List<StreamSource>, val current: StreamSource, val note: UpgradeNote? = null) : PlayerState
    /** Nothing can be played. [canTryOther] offers the same episode from another catalogue. */
    data class Failed(val error: Throwable, val canTryOther: Boolean) : PlayerState
}

/** What the player needs from the outside world; plain functions so tests pass fakes. */
class PlayerDeps(
    val stream: suspend (episodeId: String) -> Result<EpisodeStream>,
    val alternate: suspend (title: String, number: String) -> Result<EpisodeStream>,
    val higher: suspend (title: String, number: String, skipPrefix: String?, above: Int) -> Result<List<StreamSource>>,
    val headers: (url: String) -> Map<String, String>,
    val preferredQuality: () -> Int = { 1080 },
    val savePosition: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
)

/**
 * The decisions of one playing episode: which source starts, what happens when one fails, and the quality upgrade.
 * It never treats "no sources" as "finished": that is an error that names its source and offers another one.
 */
class PlayerModel(
    private val scope: CoroutineScope,
    private val engine: PlayerEngine,
    private val deps: PlayerDeps,
    private val episodeId: String,
    private val title: String,
    private val number: String,
    private val startMs: Long = 0,
) {
    private val _state = MutableStateFlow<PlayerState>(PlayerState.Loading)
    val state: StateFlow<PlayerState> = _state

    /** Catalogue of the stream being played, and of sources that came from elsewhere (by URL). */
    private var catalogue: String? = catalogueOf(episodeId)
    private val foreign = HashSet<String>()
    private val tried = HashSet<String>()
    private var usedAlternate = false
    private var upgradeChecked = false
    private var noteJob: Job? = null
    /** The source that was playing fine before an automatic upgrade; the way back if the upgrade dies. */
    private var beforeUpgrade: StreamSource? = null

    fun catalogueFor(source: StreamSource): String? = if (source.url in foreign) null else catalogue

    fun start() {
        scope.launch { load { deps.stream(episodeId) } }
        scope.launch { engine.playback.collect(::onPlayback) }
    }

    private suspend fun load(fetch: suspend () -> Result<EpisodeStream>) {
        _state.value = PlayerState.Loading
        val result = runSuspendCatching { fetch().getOrThrow() }
        val sources = result.getOrNull()?.sources.orEmpty()
        val first = sources.closestTo(deps.preferredQuality())
        if (first == null) {
            val error = result.exceptionOrNull() ?: SourceException(SourceError.StreamUnavailable, episodeId.substringBefore(':', "").takeIf { it.isNotEmpty() })
            _state.value = PlayerState.Failed(error, canTryOther = !usedAlternate)
        } else {
            play(sources, first, engine.playback.value.positionMs.takeIf { it > 0 } ?: startMs)
        }
    }

    private fun play(sources: List<StreamSource>, source: StreamSource, positionMs: Long, note: UpgradeNote? = null) {
        tried += source.url
        _state.value = PlayerState.Ready(sources, source, note)
        engine.open(source.url, deps.headers(source.url), positionMs)
    }

    private var lastSavedMs = 0L

    private fun onPlayback(p: Playback) {
        val ready = _state.value as? PlayerState.Ready ?: return
        when {
            p.failed -> onSourceFailed(ready, p.positionMs)
            p.started && !upgradeChecked -> { upgradeChecked = true; scope.launch { tryUpgrade() } }
        }
        if (p.started && kotlin.math.abs(p.positionMs - lastSavedMs) >= SAVE_EVERY_MS) {
            lastSavedMs = p.positionMs
            // A full disk must not stop playback decisions: the next save tries again.
            runCatching { deps.savePosition(p.positionMs, p.durationMs) }
        }
    }

    /** "Coba lagi" on a failure: ask the episode's own catalogue again. */
    fun retry() {
        scope.launch { load { deps.stream(episodeId) } }
    }

    /** A dead source steps down to the next lower one; when none is left, the other catalogues are asked once. */
    private fun onSourceFailed(ready: PlayerState.Ready, positionMs: Long) {
        // An upgrade that dies goes straight back to the source that was working a moment ago.
        val previous = beforeUpgrade
        beforeUpgrade = null
        if (previous != null && previous.url != ready.current.url) {
            noteJob?.cancel()
            return play(ready.sources, previous, positionMs)
        }
        val lower = ready.sources.nextLowerThan(ready.current, tried) ?: ready.sources.firstOrNull { it.url !in tried }
        when {
            lower != null -> play(ready.sources, lower, positionMs)
            !usedAlternate -> tryOtherSource()
            else -> _state.value = PlayerState.Failed(SourceException(SourceError.StreamUnavailable), canTryOther = false)
        }
    }

    /** The same episode from the next catalogue in the user's order. */
    fun tryOtherSource() {
        if (usedAlternate) return
        usedAlternate = true
        scope.launch {
            // The alternate stream belongs to another catalogue whose name the lookup does not report.
            catalogue = null
            load { deps.alternate(title, number) }
        }
    }

    private suspend fun tryUpgrade() {
        val ready = _state.value as? PlayerState.Ready ?: return
        val preferred = deps.preferredQuality()
        if (ready.sources.maxOf { it.height } >= preferred) return
        val extra = deps.higher(title, number, episodeId.substringBefore(':', "").takeIf { it.isNotEmpty() }?.let { "$it:" }, ready.current.height).getOrNull().orEmpty()
        val target = upgradeTarget(ready.sources, extra, preferred) ?: return
        val now = _state.value as? PlayerState.Ready ?: return
        // The lookup took a while: a source the user picked meanwhile, or a pause, wins over the upgrade.
        if (now.current.url != ready.current.url || !engine.playback.value.playing) return
        beforeUpgrade = now.current
        foreign += extra.map { it.url }
        val note = UpgradeNote(target.quality, target.server, previous = now.current)
        play((now.sources + extra).distinctBy { it.url }, target, engine.playback.value.positionMs, note)
        noteJob?.cancel()
        noteJob = scope.launch { delay(UPGRADE_NOTE_MS); dismissNote() }
    }

    fun dismissNote() = _state.update { if (it is PlayerState.Ready) it.copy(note = null) else it }

    /** "Batalkan" on the upgrade note: back to the source that was playing, at the same moment. */
    fun undoUpgrade() {
        val ready = _state.value as? PlayerState.Ready ?: return
        val note = ready.note ?: return
        noteJob?.cancel()
        beforeUpgrade = null
        play(ready.sources, note.previous, engine.playback.value.positionMs)
    }

    /** A pick from the source chip. */
    fun select(source: StreamSource) {
        val ready = _state.value as? PlayerState.Ready ?: return
        if (source.url == ready.current.url) return
        noteJob?.cancel()
        beforeUpgrade = null
        play(ready.sources, source, engine.playback.value.positionMs)
    }

    fun saveNow() {
        val p = engine.playback.value
        if (p.started || p.ended) runCatching { deps.savePosition(p.positionMs, p.durationMs) }
    }

    /** Play pressed after the episode ended: start it again from the beginning. */
    fun replay() {
        val ready = _state.value as? PlayerState.Ready ?: return
        play(ready.sources, ready.current, 0)
    }
}
