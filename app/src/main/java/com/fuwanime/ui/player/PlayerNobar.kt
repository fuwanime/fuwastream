package com.fuwanime.ui.player

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.fuwanime.R
import com.fuwanime.data.ProfileRules
import com.fuwanime.data.nobar.Connection
import com.fuwanime.data.nobar.EchoGuard
import com.fuwanime.data.nobar.NobarProtocol
import com.fuwanime.data.nobar.NobarSession
import com.fuwanime.data.nobar.NobarSync
import com.fuwanime.data.nobar.PublicRoom
import com.fuwanime.data.nobar.RoomCode
import com.fuwanime.data.nobar.RoomMember
import com.fuwanime.data.nobar.SyncAction
import com.fuwanime.ui.motion.rememberReduceMotion
import com.fuwanime.ui.profile.AvatarWithBorder
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Reaction emoji in wire order: the index goes over the socket, so this order must not change. */
internal val NOBAR_REACTIONS = listOf("😂", "😍", "😱", "👏", "😭", "🔥")

/** Host broadcasts and guest corrections for the room the player is in; no UI. */
@Composable
internal fun NobarPlayerSync(
    session: NobarSession,
    player: ExoPlayer,
    playback: PlaybackState,
    episodeId: String,
    animeId: String,
    animeTitle: String,
    ready: Boolean,
    userSpeed: Float,
    echo: EchoGuard,
) {
    val code by session.code.collectAsStateWithLifecycle()
    val isHost by session.isHost.collectAsStateWithLifecycle()
    val everyone by session.everyoneCanControl.collectAsStateWithLifecycle()
    val inRoom = code != null
    val ep by rememberUpdatedState(episodeId)
    val anime by rememberUpdatedState(animeId)
    val title by rememberUpdatedState(animeTitle)
    val isReady by rememberUpdatedState(ready)
    val canControl by rememberUpdatedState(isHost || everyone)
    val speed by rememberUpdatedState(userSpeed)

    fun broadcast() {
        if (inRoom && canControl && isReady && !echo.active) session.sendState(player.playWhenReady, player.effectivePosition(playback).coerceAtLeast(0), ep, anime, title)
    }

    // A user's own play, pause or seek. Buffering does not change playWhenReady, so a stall is never sent as a pause.
    DisposableEffect(player, inRoom) {
        if (!inRoom) return@DisposableEffect onDispose {}
        val l = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = broadcast()
            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) broadcast()
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }

    // Episode change by the host, or by anyone while everyone may control and the room is not already on this episode.
    LaunchedEffect(episodeId, ready, inRoom, isHost) {
        if (!inRoom || !ready || echo.active) return@LaunchedEffect
        if (isHost || (everyone && session.remoteState.value?.episodeId != episodeId)) broadcast()
    }

    // Heartbeat: late joiners and drifting guests are corrected from the host's latest position.
    LaunchedEffect(inRoom, isHost) {
        if (!inRoom || !isHost) return@LaunchedEffect
        while (true) {
            delay(1_000)
            broadcast()
        }
    }

    // Follow the last state somebody else sent; a different episode is left to the "Pindah ke episode host" button.
    LaunchedEffect(inRoom, player) {
        if (!inRoom) return@LaunchedEffect
        var lastCorrection = 0L
        while (true) {
            delay(500)
            val r = session.remoteState.value ?: continue
            if (r.by == session.me.value || r.episodeId != ep || !isReady || !playback.firstFrame) continue
            val now = System.currentTimeMillis()
            val action = NobarSync.decide(
                r.playing, r.posMs, r.atMs, session.serverNow(), player.effectivePosition(playback), player.playWhenReady,
                now - lastCorrection, player.playbackParameters.speed,
            )
            when (action) {
                SyncAction.Hold -> Unit
                is SyncAction.Speed -> { echo.mark(); player.setPlaybackSpeed(action.rate) }
                is SyncAction.Seek -> { echo.mark(); lastCorrection = now; player.seekSafely(action.posMs, playback) }
                SyncAction.Play -> { echo.mark(); lastCorrection = now; player.play() }
                SyncAction.Pause -> { echo.mark(); player.pause() }
            }
        }
    }

    // Back to the user's own speed once the room is left from inside the player.
    var wasInRoom by remember { mutableStateOf(false) }
    LaunchedEffect(inRoom) {
        if (wasInRoom && !inRoom) player.setPlaybackSpeed(speed)
        wasInRoom = inRoom
    }
}

/** Create or join a room; once in one, shows the code with share, the control switch and leave. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NobarSheet(session: NobarSession, showChat: Boolean, onShowChat: (Boolean) -> Unit, onDismiss: () -> Unit, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val code by session.code.collectAsStateWithLifecycle()
    val isHost by session.isHost.collectAsStateWithLifecycle()
    val everyone by session.everyoneCanControl.collectAsStateWithLifecycle()
    val isPublic by session.isPublic.collectAsStateWithLifecycle()
    val connection by session.connection.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var rooms by remember { mutableStateOf<List<PublicRoom>?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    val failed = stringResource(R.string.nobar_err_create)
    val joined = code != null
    // The public list is only useful before joining; a refresh reloads it.
    LaunchedEffect(reloadKey, joined) {
        if (!joined) { rooms = null; rooms = session.publicRooms() }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.nobar_title), style = MaterialTheme.typography.titleLarge)
            val room = code
            if (room == null) {
                Button(
                    onClick = {
                        busy = true
                        scope.launch {
                            if (session.create() == null) onMessage(failed)
                            busy = false
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.nobar_create)) }
                FilledTonalButton(
                    onClick = {
                        busy = true
                        scope.launch {
                            if (session.create(public = true) == null) onMessage(failed)
                            busy = false
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.nobar_create_public)) }
                val normalized = RoomCode.normalize(input)
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.take(RoomCode.LENGTH + 2).uppercase() },
                        label = { Text(stringResource(R.string.nobar_code_label)) },
                        isError = input.isNotBlank() && normalized == null,
                        supportingText = if (input.isNotBlank() && normalized == null) ({ Text(stringResource(R.string.nobar_code_invalid)) }) else null,
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = {
                            val c = normalized ?: return@OutlinedButton
                            busy = true
                            scope.launch {
                                if (!session.join(c)) onMessage(failed)
                                busy = false
                            }
                        },
                        enabled = normalized != null && !busy,
                        modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.nobar_join)) }
                }
                NobarPublicRooms(
                    rooms = rooms,
                    onJoin = { pub ->
                        busy = true
                        scope.launch {
                            if (!session.join(pub.code)) onMessage(failed)
                            busy = false
                        }
                    },
                    onRefresh = { reloadKey++ },
                )
            } else {
                val codeCd = stringResource(R.string.nobar_room_code_cd, room.toList().joinToString(" "))
                Text(room, style = MaterialTheme.typography.displaySmall, letterSpacing = 6.sp, modifier = Modifier.semantics { contentDescription = codeCd })
                if (connection != Connection.CONNECTED) {
                    Text(
                        stringResource(if (connection == Connection.RECONNECTING) R.string.nobar_reconnecting else R.string.nobar_connecting),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, context.getString(R.string.nobar_share_text, room))
                        context.startActivity(Intent.createChooser(send, context.getString(R.string.nobar_share)))
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Share, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.nobar_share))
                }
                if (isHost) SwitchRow(stringResource(R.string.nobar_everyone), everyone) { session.setEveryoneCanControl(it) }
                if (isHost) SwitchRow(stringResource(R.string.nobar_public_switch), isPublic) { session.setPublic(it) }
                SwitchRow(stringResource(R.string.nobar_show_chat), showChat, onShowChat)
                TextButton(onClick = { session.leave(); onDismiss() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.nobar_leave)) }
            }
        }
    }
}

/**
 * Public rooms anyone may join. [rooms] is null while the first load is running; tapping a row joins it.
 * Shared by the player sheet and the Home join sheet.
 */
@Composable
internal fun NobarPublicRooms(
    rooms: List<PublicRoom>?,
    onJoin: (PublicRoom) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.nobar_public_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRefresh, modifier = Modifier.heightIn(min = 40.dp)) { Text(stringResource(R.string.nobar_public_refresh)) }
        }
        when {
            rooms == null -> Text(
                stringResource(R.string.nobar_connecting),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            rooms.isEmpty() -> Text(
                stringResource(R.string.nobar_public_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> rooms.take(MAX_PUBLIC_ROOMS_SHOWN).forEach { room -> PublicRoomRow(room, onJoin) }
        }
    }
}

private const val MAX_PUBLIC_ROOMS_SHOWN = 12

@Composable
private fun PublicRoomRow(room: PublicRoom, onJoin: (PublicRoom) -> Unit) {
    Surface(
        onClick = { onJoin(room) },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    room.title ?: stringResource(R.string.nobar_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(
                        room.host.takeIf { it.isNotBlank() }?.let { stringResource(R.string.nobar_public_host, it) },
                        stringResource(R.string.nobar_public_members, room.members),
                        room.code,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(stringResource(R.string.nobar_join), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Members, chat and reactions of the current room. [container] is opaque when it sits below the video, translucent over it. */
@Composable
internal fun NobarPanel(session: NobarSession, onClose: () -> Unit, modifier: Modifier = Modifier, container: Color = MaterialTheme.colorScheme.surface) {
    val members by session.members.collectAsStateWithLifecycle()
    val chat by session.chat.collectAsStateWithLifecycle()
    val connection by session.connection.collectAsStateWithLifecycle()
    val remote by session.remoteState.collectAsStateWithLifecycle()
    val isHost by session.isHost.collectAsStateWithLifecycle()
    val me by session.me.collectAsStateWithLifecycle()
    val slow = stringResource(R.string.nobar_chat_slow)
    var text by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf<String?>(null) }
    val hintText = hint.orEmpty()
    val listState = rememberLazyListState()
    LaunchedEffect(chat.size) { if (chat.isNotEmpty()) listState.animateScrollToItem(chat.lastIndex) }
    fun send() {
        if (text.isBlank()) return
        if (session.chat(text)) { text = ""; hint = null } else hint = slow
    }
    Surface(modifier, color = container) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(members, key = { it.id }) { NobarMember(it) }
                }
                IconButton(onClick = onClose, Modifier.size(48.dp)) { Icon(Icons.Rounded.Close, stringResource(R.string.nobar_close_chat)) }
            }
            if (connection != Connection.CONNECTED) {
                Text(
                    stringResource(if (connection == Connection.RECONNECTING) R.string.nobar_reconnecting else R.string.nobar_connecting),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (remote == null && !isHost) {
                Text(stringResource(R.string.nobar_waiting_host), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
                items(chat) { line ->
                    val own = line.from == me
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = if (own) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)) { append(line.name) }
                            append("  ")
                            append(line.text)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                NOBAR_REACTIONS.forEachIndexed { i, emoji ->
                    val cd = stringResource(R.string.nobar_react_cd, emoji)
                    IconButton(onClick = { session.react(i) }, Modifier.size(48.dp).semantics { contentDescription = cd }) { Text(emoji, fontSize = 22.sp) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(NobarProtocol.MAX_CHAT); hint = null },
                    placeholder = { Text(stringResource(R.string.nobar_chat_hint)) },
                    supportingText = if (hint != null) ({ Text(hintText) }) else null,
                    isError = hint != null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = ::send, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.nobar_send)) }
            }
        }
    }
}

@Composable
private fun NobarMember(m: RoomMember) {
    val hostCd = stringResource(R.string.nobar_host_cd)
    Column(Modifier.width(56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            AvatarWithBorder(m.border?.let(ProfileRules::border), 40.dp, rememberReduceMotion())
            if (m.host) {
                Icon(
                    Icons.Rounded.Star, hostCd, tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.align(Alignment.BottomEnd).size(16.dp).background(MaterialTheme.colorScheme.surface, androidx.compose.foundation.shape.CircleShape),
                )
            }
        }
        Text(m.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A reaction from anyone in the room, shown big for a moment over the video. */
@Composable
internal fun NobarReactionBurst(session: NobarSession, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(session) {
        session.reactions.collectLatest {
            shown = NOBAR_REACTIONS.getOrNull(it.index)
            delay(1_500)
            shown = null
        }
    }
    shown?.let { Text(it, fontSize = 48.sp, modifier = modifier) }
}

/** Offered when the room is on another episode than this player. */
@Composable
internal fun NobarEpisodeButton(session: NobarSession, episodeId: String, onGo: (animeId: String, episodeId: String) -> Unit, modifier: Modifier = Modifier) {
    val remote by session.remoteState.collectAsStateWithLifecycle()
    val me by session.me.collectAsStateWithLifecycle()
    val r = remote ?: return
    if (r.by == me || r.episodeId == episodeId) return
    FilledTonalButton(onClick = { onGo(r.animeId, r.episodeId) }, modifier = modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.nobar_switch_episode)) }
}
