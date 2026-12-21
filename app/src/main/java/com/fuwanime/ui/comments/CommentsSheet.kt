package com.fuwanime.ui.comments

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.fuwanime.R
import com.fuwanime.data.account.AccountApiClient
import com.fuwanime.data.account.AccountAuthStore
import com.fuwanime.data.account.AccountResult
import com.fuwanime.data.comments.COMMENT_MAX_LENGTH
import com.fuwanime.data.comments.CommentDto
import com.fuwanime.data.comments.resolveAvatarUrl
import com.fuwanime.data.comments.withoutComment
import com.fuwanime.ui.donate.donorInitials
import com.fuwanime.util.fuwaViewModel
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One-shot messages; the sheet turns them into a toast. */
enum class CommentEvent(val messageRes: Int) {
    Posted(R.string.comments_posted),
    RateLimited(R.string.comments_rate_limited),
    PostFailed(R.string.comments_post_failed),
    Deleted(R.string.comments_deleted),
    DeleteFailed(R.string.comments_delete_failed),
    Reported(R.string.comments_reported),
    ReportFailed(R.string.comments_report_failed),
}

data class CommentsUiState(
    val items: List<CommentDto> = emptyList(),
    val hasMore: Boolean = false,
    val nextCursor: String? = null,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val failed: Boolean = false,
    val posting: Boolean = false,
)

/** A top-level comment with its (one level of) replies; replies go oldest first. */
data class CommentThread(val root: CommentDto, val replies: List<CommentDto>)

/**
 * Roots newest first; replies attached to their parent oldest first. A reply whose parent is missing from the
 * loaded page still shows as its own root so nothing disappears.
 */
fun groupComments(items: List<CommentDto>): List<CommentThread> {
    val ids = items.mapTo(HashSet()) { it.id }
    val byParent = items.filter { it.parentId != null }.groupBy { it.parentId }
    return items
        .filter { it.parentId == null || it.parentId !in ids }
        .map { root -> CommentThread(root, byParent[root.id].orEmpty().sortedBy { it.createdAt }) }
}

class CommentsViewModel(
    private val api: AccountApiClient,
    private val kind: String,
    private val key: String,
    authStore: AccountAuthStore,
) : ViewModel() {
    private val _state = MutableStateFlow(CommentsUiState())
    val state: StateFlow<CommentsUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<CommentEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<CommentEvent> = _events

    /** True while an account is signed in; guests can read but only see the sign-in hint instead of the input. */
    val loggedIn: StateFlow<Boolean> = authStore.state
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, authStore.current() != null)

    /** Account server base URL used to turn relative comment avatar paths into full URLs. */
    fun serverBaseUrl(): String = api.serverBaseUrl()

    init {
        // Refresh on first show and whenever the signed-in account changes, so `mine` stays accurate.
        viewModelScope.launch { authStore.state.collect { refresh() } }
    }

    /** Reloads the first page; keeps showing the current list while refreshing so reopening never blanks out. */
    fun refresh() {
        val empty = _state.value.items.isEmpty()
        _state.update { it.copy(loading = empty, failed = false) }
        viewModelScope.launch {
            when (val res = api.listComments(kind, key)) {
                is AccountResult.Ok -> _state.update {
                    it.copy(
                        loading = false,
                        failed = false,
                        items = res.data.items,
                        hasMore = res.data.hasMore,
                        nextCursor = res.data.nextCursor,
                    )
                }
                is AccountResult.Error -> _state.update { it.copy(loading = false, failed = it.items.isEmpty()) }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        val cursor = s.nextCursor ?: return
        if (!s.hasMore || s.loadingMore) return
        _state.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            when (val res = api.listComments(kind, key, cursor = cursor)) {
                is AccountResult.Ok -> _state.update { st ->
                    val seen = st.items.mapTo(HashSet()) { it.id }
                    st.copy(
                        loadingMore = false,
                        items = st.items + res.data.items.filterNot { it.id in seen },
                        hasMore = res.data.hasMore,
                        nextCursor = res.data.nextCursor,
                    )
                }
                is AccountResult.Error -> {
                    _state.update { it.copy(loadingMore = false) }
                    _events.tryEmit(CommentEvent.PostFailed)
                }
            }
        }
    }

    /** Posts [body]; [onPosted] clears the input once the server accepted it. */
    fun post(body: String, parentId: String?, onPosted: () -> Unit) {
        val text = body.trim()
        if (text.isEmpty() || _state.value.posting) return
        _state.update { it.copy(posting = true) }
        viewModelScope.launch {
            when (val res = api.postComment(kind, key, text, parentId)) {
                is AccountResult.Ok -> {
                    _state.update { st -> st.copy(posting = false, items = listOf(res.data) + st.items) }
                    onPosted()
                    _events.tryEmit(CommentEvent.Posted)
                }
                is AccountResult.Error -> {
                    _state.update { it.copy(posting = false) }
                    _events.tryEmit(if (res.code == 429) CommentEvent.RateLimited else CommentEvent.PostFailed)
                }
            }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            when (api.deleteComment(id)) {
                is AccountResult.Ok -> {
                    _state.update { st -> st.copy(items = withoutComment(st.items, id)) }
                    _events.tryEmit(CommentEvent.Deleted)
                }
                is AccountResult.Error -> _events.tryEmit(CommentEvent.DeleteFailed)
            }
        }
    }

    fun report(id: String) {
        viewModelScope.launch {
            when (api.reportComment(id)) {
                is AccountResult.Ok -> _events.tryEmit(CommentEvent.Reported)
                is AccountResult.Error -> _events.tryEmit(CommentEvent.ReportFailed)
            }
        }
    }
}

/** Bottom sheet with the thread for [kind] + [key]; used by Detail pages. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsSheet(kind: String, key: String, onDismiss: () -> Unit) {
    val vm: CommentsViewModel = fuwaViewModel(key = "comments:$kind:$key") { c, _ ->
        CommentsViewModel(c.accountApiClient, kind, key, c.accountAuthStore)
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        CommentsContent(
            vm,
            onClose = onDismiss,
            modifier = Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        )
    }
}

/** Inline comment thread card, placed under the episode list on a detail page. */
@Composable
fun CommentsSection(kind: String, key: String, modifier: Modifier = Modifier) {
    val vm: CommentsViewModel = fuwaViewModel(key = "comments:$kind:$key") { c, _ ->
        CommentsViewModel(c.accountApiClient, kind, key, c.accountAuthStore)
    }
    Card(modifier.fillMaxWidth()) {
        CommentsContent(vm, onClose = null, modifier = Modifier.fillMaxWidth().padding(16.dp))
    }
}

@Composable
private fun CommentsContent(vm: CommentsViewModel, onClose: (() -> Unit)?, modifier: Modifier = Modifier) {
    val s by vm.state.collectAsStateWithLifecycle()
    val loggedIn by vm.loggedIn.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<CommentDto?>(null) }
    var pendingDelete by remember { mutableStateOf<CommentDto?>(null) }

    LaunchedEffect(vm) {
        vm.events.collect { ev -> Toast.makeText(context, context.getString(ev.messageRes), Toast.LENGTH_SHORT).show() }
    }

    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.comments_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (onClose != null) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, stringResource(R.string.comments_close)) }
            }
        }
        when {
            s.loading -> Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            s.failed -> Column(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.comments_error), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = vm::refresh) { Text(stringResource(R.string.common_retry)) }
            }
            s.items.isEmpty() -> Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.comments_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            else -> LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 360.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(groupComments(s.items), key = { it.root.id }) { thread ->
                    CommentRow(thread.root, avatarUrl = resolveAvatarUrl(vm.serverBaseUrl(), thread.root.user?.avatarUrl), onReply = { replyTo = it }, onDelete = { pendingDelete = it }, onReport = { vm.report(it.id) })
                    thread.replies.forEach { reply ->
                        CommentRow(reply, indented = true, avatarUrl = resolveAvatarUrl(vm.serverBaseUrl(), reply.user?.avatarUrl), onReply = { replyTo = it }, onDelete = { pendingDelete = it }, onReport = { vm.report(it.id) })
                    }
                }
                if (s.hasMore) {
                    item(key = "loadMore") {
                        TextButton(onClick = vm::loadMore, enabled = !s.loadingMore, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(if (s.loadingMore) R.string.comments_loading_more else R.string.comments_load_more))
                        }
                    }
                }
            }
        }
        if (!loggedIn) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Text(
                    stringResource(R.string.comments_login_required),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                )
            }
        } else {
            replyTo?.let { target ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.comments_replying, target.user?.displayName.orEmpty()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { replyTo = null }) { Text(stringResource(R.string.comments_cancel_reply)) }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(COMMENT_MAX_LENGTH) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.comments_hint)) },
                    maxLines = 4,
                    enabled = !s.posting,
                )
                IconButton(
                    onClick = { vm.post(text, replyTo?.id) { text = ""; replyTo = null } },
                    enabled = text.isNotBlank() && !s.posting,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.comments_send_cd))
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.comments_delete_confirm_title)) },
            text = { Text(stringResource(R.string.comments_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.delete(target.id)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.comments_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.comments_cancel)) }
            },
        )
    }
}

@Composable
private fun CommentRow(
    c: CommentDto,
    indented: Boolean = false,
    avatarUrl: String? = null,
    onReply: (CommentDto) -> Unit,
    onDelete: (CommentDto) -> Unit,
    onReport: (CommentDto) -> Unit,
) {
    val displayName = c.user?.displayName.orEmpty()
    // Uploaded photo over the initials circle on the left, like the donor list.
    Row(
        Modifier.fillMaxWidth().padding(start = if (indented) 24.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(if (indented) 28.dp else 36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                donorInitials(displayName),
                style = if (indented) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            // Uploaded profile photo covers the initials once loaded; initials stay visible while loading or offline.
            if (avatarUrl != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(avatarUrl).crossfade(150).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
                val stamp = remember(c.createdAt, locale) {
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(c.createdAt))
                }
                Text(stamp, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(c.body, style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onReply(c) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text(stringResource(R.string.comments_reply), style = MaterialTheme.typography.labelMedium)
                }
                if (c.mine) {
                    TextButton(onClick = { onDelete(c) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                        Text(stringResource(R.string.comments_delete), style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    TextButton(onClick = { onReport(c) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                        Text(stringResource(R.string.comments_report), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
