package com.fuwanime.desktop.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuwanime.data.Episode
import com.fuwanime.data.StreamSource
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.desktop_back
import com.fuwanime.desktop.res.desktop_episode_row
import com.fuwanime.desktop.res.desktop_player_exit_fullscreen
import com.fuwanime.desktop.res.desktop_player_fullscreen
import com.fuwanime.desktop.res.desktop_player_mute
import com.fuwanime.desktop.res.desktop_player_next
import com.fuwanime.desktop.res.desktop_player_no_vlc
import com.fuwanime.desktop.res.desktop_player_subtitles
import com.fuwanime.desktop.res.desktop_player_undo
import com.fuwanime.desktop.res.desktop_player_upgraded
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.ui.ErrorState
import com.fuwanime.desktop.ui.PrimaryPill
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** Volume and mute as the user left them, kept for the whole run so the next episode does not start at full volume. */
class SoundMemory(var volume: Int = 100, var muted: Boolean = false)

/** "12:40" or "1:02:03". */
fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun PlayerScreen(
    deps: PlayerDeps,
    episode: Episode,
    title: String,
    startMs: Long,
    fullscreen: Boolean,
    onFullscreen: (Boolean) -> Unit,
    onNext: (() -> Unit)?,
    onBack: () -> Unit,
    autoNext: Boolean = true,
    sound: SoundMemory = SoundMemory(),
    newEngine: () -> PlayerEngine = { VlcEngine() },
) {
    // No VLC runtime is a state of its own: say what is missing instead of showing a black window.
    val engine = remember(episode.id) { runCatching { newEngine().also { it.setVolume(sound.volume); it.setMuted(sound.muted) } }.getOrNull() }
    if (engine == null) {
        Box(Modifier.fillMaxSize().background(Fuwa.gradientTop), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(Res.string.desktop_player_no_vlc), color = Fuwa.text, style = MaterialTheme.typography.bodyLarge)
                PrimaryPill(stringResource(Res.string.desktop_back), onClick = onBack)
            }
        }
        return
    }
    val scope = rememberCoroutineScope()
    val model = remember(engine) { PlayerModel(scope, engine, deps, episode.id, title, episode.number, startMs).also { it.start() } }
    // Release always runs, whatever saving does.
    DisposableEffect(engine) { onDispose { runCatching { model.saveNow() }; engine.release() } }

    val state by model.state.collectAsState()
    val playback by engine.playback.collectAsState()

    // The whole picture, letterboxed: never cropped to fill the window. The frame is read in here, so thirty
    // new frames a second redraw the picture only, not the controls.
    val picture: @Composable () -> Unit = {
        val bitmap by engine.frame.collectAsState()
        bitmap?.let { Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
    }

    // The episode ran to its end: go on to the next one when the user wants that.
    LaunchedEffect(playback.ended) { if (playback.ended) { model.saveNow(); if (autoNext) onNext?.invoke() } }

    fun act(action: PlayerAction) {
        when (action) {
            PlayerAction.TogglePlay -> if (playback.ended) model.replay() else engine.setPlaying(!playback.playing)
            PlayerAction.Back10 -> engine.seekTo(playback.positionMs - SEEK_STEP_MS)
            PlayerAction.Forward10 -> engine.seekTo(playback.positionMs + SEEK_STEP_MS)
            PlayerAction.Fullscreen -> onFullscreen(!fullscreen)
            PlayerAction.Mute -> { sound.muted = !playback.muted; engine.setMuted(sound.muted) }
            PlayerAction.NextEpisode -> onNext?.invoke()
            // Esc leaves fullscreen first, then the player.
            PlayerAction.Escape -> if (fullscreen) onFullscreen(false) else onBack()
            PlayerAction.VolumeUp -> { sound.volume = (playback.volume + VOLUME_STEP).coerceIn(0, 100); engine.setVolume(sound.volume) }
            PlayerAction.VolumeDown -> { sound.volume = (playback.volume - VOLUME_STEP).coerceIn(0, 100); engine.setVolume(sound.volume) }
        }
    }
    PlayerContent(
        title = title, episode = episode, state = state, playback = playback,
        frame = picture,
        fullscreen = fullscreen, hasNext = onNext != null,
        catalogueFor = model::catalogueFor, onAction = ::act, onSeek = engine::seekTo,
        onSelect = model::select, onUndo = model::undoUpgrade, onSubtitles = { engine.setSubtitles(!playback.subtitlesOn) },
        onRetry = model::retry, onOtherSource = model::tryOtherSource, onBack = onBack,
    )
}

/** The player's picture and controls for a given state; no engine, so it is drawn in tests. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlayerContent(
    title: String,
    episode: Episode,
    state: PlayerState,
    playback: Playback,
    frame: (@Composable () -> Unit)? = null,
    fullscreen: Boolean = false,
    hasNext: Boolean = true,
    controlsAlwaysOn: Boolean = false,
    catalogueFor: (StreamSource) -> String? = { null },
    onAction: (PlayerAction) -> Unit = {},
    onSeek: (Long) -> Unit = {},
    onSelect: (StreamSource) -> Unit = {},
    onUndo: () -> Unit = {},
    onSubtitles: () -> Unit = {},
    onRetry: () -> Unit = {},
    onOtherSource: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val focus = remember { FocusRequester() }
    var moved by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(true) }
    var chipOpen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    // Controls leave after a still mouse, but never while paused or while the source list is open.
    LaunchedEffect(moved, playback.playing, chipOpen) {
        visible = true
        if (playback.playing && !chipOpen) { delay(CONTROLS_HIDE_MS); visible = false }
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(focus).focusable()
            .onPreviewKeyEvent { e -> if (e.type != KeyEventType.KeyDown) false else keyToAction(e.key)?.let { onAction(it); moved++; true } ?: false }
            .onPointerEvent(PointerEventType.Move) { moved++ }
            .pointerInput(Unit) { detectTapGestures(onTap = { onAction(PlayerAction.TogglePlay) }, onDoubleTap = { onAction(PlayerAction.Fullscreen) }) },
    ) {
        // Until the first frame arrives the purple backdrop shows, never a leftover picture.
        if (frame != null && playback.started) frame() else Box(Modifier.fillMaxSize().background(Fuwa.gradientTop))

        if (state is PlayerState.Failed) {
            Box(Modifier.fillMaxSize().background(Fuwa.ground.copy(alpha = 0.92f)), contentAlignment = Alignment.Center) {
                ErrorState(state.error, onRetry, onNextSource = if (state.canTryOther) onOtherSource else null)
            }
        }
        if (visible || controlsAlwaysOn || state !is PlayerState.Ready) {
            val ready = state as? PlayerState.Ready
            // Top: where you are, and what is playing from where.
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Label(stringResource(Res.string.desktop_back), onClick = onBack)
                Column(Modifier.weight(1f)) {
                    Text(title, color = Fuwa.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(Res.string.desktop_episode_row, episode.number), color = Fuwa.text2, fontSize = 13.sp, style = MaterialTheme.typography.bodySmall)
                }
                if (ready != null) {
                    Box {
                        Chip(sourceLabel(ready.current, catalogueFor(ready.current))) { chipOpen = !chipOpen }
                    }
                }
            }
            if (ready != null && chipOpen) {
                Column(
                    Modifier.align(Alignment.TopEnd).padding(top = 64.dp, end = 24.dp).width(260.dp).clip(RoundedCornerShape(12.dp)).background(Fuwa.card).padding(6.dp),
                ) {
                    chipEntries(ready.sources, ready.current, catalogueFor).forEach { entry ->
                        Row(
                            Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(8.dp)).background(if (entry.current) Fuwa.nested else Fuwa.card)
                                .clickable { chipOpen = false; onSelect(entry.source) }.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) { Text(entry.label, color = if (entry.current) Fuwa.text else Fuwa.text2, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
            ready?.note?.let { note ->
                Row(
                    Modifier.align(Alignment.TopCenter).padding(top = 72.dp).clip(RoundedCornerShape(12.dp)).background(Fuwa.card).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(stringResource(Res.string.desktop_player_upgraded, note.quality, note.from), color = Fuwa.text, fontSize = 14.sp, style = MaterialTheme.typography.bodyMedium)
                    Label(stringResource(Res.string.desktop_player_undo), onClick = onUndo)
                }
            }
            if (ready != null) {
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SeekBar(playback.positionMs, playback.durationMs, onSeek)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        PlayPause(playback.playing) { onAction(PlayerAction.TogglePlay) }
                        Label("−10") { onAction(PlayerAction.Back10) }
                        Label("+10") { onAction(PlayerAction.Forward10) }
                        Text("${clock(playback.positionMs)} / ${clock(playback.durationMs)}", color = Fuwa.text2, fontSize = 13.sp, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.weight(1f))
                        if (hasNext) Label(stringResource(Res.string.desktop_player_next)) { onAction(PlayerAction.NextEpisode) }
                        if (playback.hasSubtitles) Label(stringResource(Res.string.desktop_player_subtitles), dim = !playback.subtitlesOn, onClick = onSubtitles)
                        Label(stringResource(Res.string.desktop_player_mute), dim = !playback.muted) { onAction(PlayerAction.Mute) }
                        Text("${playback.volume}", color = Fuwa.text2, fontSize = 13.sp, modifier = Modifier.width(28.dp), style = MaterialTheme.typography.bodySmall)
                        Label(stringResource(if (fullscreen) Res.string.desktop_player_exit_fullscreen else Res.string.desktop_player_fullscreen)) { onAction(PlayerAction.Fullscreen) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Label(text: String, dim: Boolean = false, onClick: () -> Unit) {
    Text(text, color = if (dim) Fuwa.meta else Fuwa.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clickable(onClick = onClick).padding(vertical = 6.dp))
}

@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    Box(Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(Fuwa.nested).clickable(onClick = onClick).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Fuwa.text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun PlayPause(playing: Boolean, onClick: () -> Unit) {
    Canvas(Modifier.size(28.dp).clickable(onClick = onClick)) {
        val w = size.width; val h = size.height
        if (playing) {
            drawRect(Color.White, Offset(w * 0.2f, h * 0.15f), Size(w * 0.22f, h * 0.7f))
            drawRect(Color.White, Offset(w * 0.58f, h * 0.15f), Size(w * 0.22f, h * 0.7f))
        } else {
            drawPath(Path().apply { moveTo(w * 0.25f, h * 0.12f); lineTo(w * 0.85f, h * 0.5f); lineTo(w * 0.25f, h * 0.88f); close() }, Color.White)
        }
    }
}

/** The played part is the lavender: the one place the data hue appears in the player. */
@Composable
private fun SeekBar(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Box(
        Modifier.fillMaxWidth().height(16.dp).pointerInput(durationMs) {
            detectTapGestures { at -> if (durationMs > 0) onSeek((at.x / size.width * durationMs).toLong()) }
        },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.25f)))
        Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Fuwa.lavender))
    }
}
