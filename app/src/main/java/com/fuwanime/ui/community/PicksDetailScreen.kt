package com.fuwanime.ui.community

import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fuwanime.R
import com.fuwanime.data.account.AccountApiClient
import com.fuwanime.data.account.AccountAuthStore
import com.fuwanime.data.account.AccountResult
import com.fuwanime.data.comments.resolveAvatarUrl
import com.fuwanime.data.community.CommunityItem
import com.fuwanime.data.community.CommunityList
import com.fuwanime.data.community.ListAnalytics
import com.fuwanime.data.community.PICKS_REPORT_REASONS
import com.fuwanime.data.community.PICKS_VISIBILITY_PRIVATE
import com.fuwanime.data.community.ReportListRequest
import com.fuwanime.data.community.UpdateListRequest
import com.fuwanime.data.community.picksShareUrl
import com.fuwanime.ui.components.FuwaSnackbarHost
import com.fuwanime.ui.components.MessageState
import com.fuwanime.ui.components.NetImage
import com.fuwanime.ui.components.readableWidth
import com.fuwanime.ui.navigation.openInBrowser
import com.fuwanime.util.fuwaViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface PicksDetailEvent {
    data class Toast(@StringRes val res: Int) : PicksDetailEvent
    data object Deleted : PicksDetailEvent
}

class PicksDetailViewModel(
    private val api: AccountApiClient,
    private val authStore: AccountAuthStore,
    private val slug: String,
) : ViewModel() {
    data class UiState(
        val list: CommunityList? = null,
        val analytics: ListAnalytics? = null,
        val loading: Boolean = true,
        val failed: Boolean = false,
        val busy: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<PicksDetailEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<PicksDetailEvent> = _events

    init {
        load()
    }

    fun serverBaseUrl(): String = api.serverBaseUrl()

    fun load() {
        _state.update { it.copy(loading = true, failed = false) }
        viewModelScope.launch {
            when (val res = api.communityDetail(slug)) {
                is AccountResult.Ok -> {
                    _state.update { it.copy(loading = false, failed = false, list = res.data) }
                    if (res.data.version != null) loadAnalytics(res.data.id)
                }
                is AccountResult.Error -> _state.update { it.copy(loading = false, failed = true) }
            }
        }
    }

    private fun loadAnalytics(id: String) {
        viewModelScope.launch {
            when (val res = api.communityListAnalytics(id)) {
                is AccountResult.Ok -> _state.update { it.copy(analytics = res.data) }
                is AccountResult.Error -> Unit
            }
        }
    }

    /** Reloads on resume (e.g. returning from the editor) without flashing the loading state. */
    fun refreshSilently() {
        if (_state.value.list == null || _state.value.loading) return
        viewModelScope.launch {
            when (val res = api.communityDetail(slug)) {
                is AccountResult.Ok -> _state.update { it.copy(list = res.data) }
                is AccountResult.Error -> Unit
            }
        }
    }

    fun toggleLike() = act(
        requireAuth = true,
        action = { list -> api.likeCommunityList(list.id, !list.liked) },
    ) { list, res ->
        when (res) {
            is AccountResult.Ok -> list.copy(liked = res.data.liked, likeCount = res.data.likeCount)
            is AccountResult.Error -> list
        }
    }

    fun toggleSave() = act(
        requireAuth = true,
        action = { list -> api.saveCommunityList(list.id, !list.saved) },
    ) { list, res ->
        when (res) {
            is AccountResult.Ok -> list.copy(saved = res.data.saved, saveCount = res.data.saveCount)
            is AccountResult.Error -> list
        }
    }

    private fun <T> act(
        requireAuth: Boolean,
        action: suspend (CommunityList) -> AccountResult<T>,
        onOk: (CommunityList, AccountResult<T>) -> CommunityList,
    ) {
        val list = _state.value.list ?: return
        if (requireAuth && authStore.current() == null) {
            _events.tryEmit(PicksDetailEvent.Toast(R.string.picks_login_required))
            return
        }
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val res = action(list)
            if (res is AccountResult.Ok) {
                _state.update { it.copy(busy = false, list = onOk(list, res)) }
            } else if (res is AccountResult.Error) {
                _state.update { it.copy(busy = false) }
                _events.tryEmit(PicksDetailEvent.Toast(picksErrorRes(res.code)))
            }
        }
    }

    fun report(reason: String) {
        val list = _state.value.list ?: return
        if (authStore.current() == null) {
            _events.tryEmit(PicksDetailEvent.Toast(R.string.picks_login_required))
            return
        }
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            when (val res = api.reportCommunityList(list.id, ReportListRequest(reason))) {
                is AccountResult.Ok -> {
                    _state.update { it.copy(busy = false) }
                    _events.tryEmit(PicksDetailEvent.Toast(R.string.picks_report_sent))
                }
                is AccountResult.Error -> {
                    _state.update { it.copy(busy = false) }
                    _events.tryEmit(PicksDetailEvent.Toast(if (res.code == 429) R.string.picks_rate_limited else R.string.picks_report_failed))
                }
            }
        }
    }

    fun unpublish() {
        val list = _state.value.list ?: return
        if (authStore.current() == null) {
            _events.tryEmit(PicksDetailEvent.Toast(R.string.picks_login_required))
            return
        }
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val res = api.updateCommunityList(
                list.id,
                UpdateListRequest(
                    title = list.title,
                    description = list.description,
                    category = list.category,
                    visibility = PICKS_VISIBILITY_PRIVATE,
                    version = list.version ?: 1,
                ),
            )
            when (res) {
                is AccountResult.Ok -> _state.update { it.copy(busy = false, list = res.data) }
                is AccountResult.Error -> {
                    _state.update { it.copy(busy = false) }
                    _events.tryEmit(PicksDetailEvent.Toast(picksErrorRes(res.code)))
                }
            }
        }
    }

    fun delete() {
        val list = _state.value.list ?: return
        if (authStore.current() == null) {
            _events.tryEmit(PicksDetailEvent.Toast(R.string.picks_login_required))
            return
        }
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            when (val res = api.deleteCommunityList(list.id)) {
                is AccountResult.Ok -> _events.tryEmit(PicksDetailEvent.Deleted)
                is AccountResult.Error -> {
                    _state.update { it.copy(busy = false) }
                    _events.tryEmit(PicksDetailEvent.Toast(picksErrorRes(res.code)))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PicksDetailRoute(
    slug: String,
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    fallbackUrl: String? = null,
    onOpenProfile: (String) -> Unit = {},
    onOpenItem: (CommunityItem) -> Unit = {},
) {
    val vm: PicksDetailViewModel = fuwaViewModel { c, _ ->
        PicksDetailViewModel(c.accountApiClient, c.accountAuthStore, slug)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(vm) {
        vm.events.collect { ev ->
            when (ev) {
                is PicksDetailEvent.Toast -> snackbar.showSnackbar(context.getString(ev.res))
                PicksDetailEvent.Deleted -> onBack()
            }
        }
    }
    LifecycleResumeEffect(Unit) {
        vm.refreshSilently()
        onPauseOrDispose { }
    }
    // Deep-linked lists that don't resolve (deleted/private/unknown slug) fall back to the web page.
    LaunchedEffect(state.failed, fallbackUrl) {
        if (state.failed && fallbackUrl != null) {
            openInBrowser(context, fallbackUrl)
            onBack()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.picks_detail_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back))
                    }
                },
            )
        },
        snackbarHost = { FuwaSnackbarHost(snackbar) },
    ) { padding ->
        val list = state.list
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.failed || list == null -> Box(Modifier.fillMaxSize().padding(padding)) {
                MessageState(
                    icon = Icons.Rounded.Info,
                    title = stringResource(if (state.failed) R.string.picks_error else R.string.picks_not_found),
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = vm::load,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            else -> PicksDetailContent(
                list = list,
                analytics = state.analytics,
                busy = state.busy,
                baseUrl = vm.serverBaseUrl(),
                onBack = onBack,
                onEdit = { onEdit(list.slug) },
                onOpenProfile = onOpenProfile,
                onOpenItem = onOpenItem,
                onLike = vm::toggleLike,
                onSave = vm::toggleSave,
                onReport = vm::report,
                onUnpublish = vm::unpublish,
                onDelete = vm::delete,
                modifier = Modifier.padding(padding),
            )
        }
    }
}

@Composable
private fun PicksDetailContent(
    list: CommunityList,
    analytics: ListAnalytics?,
    busy: Boolean,
    baseUrl: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onOpenItem: (CommunityItem) -> Unit,
    onLike: () -> Unit,
    onSave: () -> Unit,
    onReport: (String) -> Unit,
    onUnpublish: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showReport by remember { mutableStateOf(false) }
    var showUnpublish by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    val account = (context.applicationContext as com.fuwanime.FuwaApp).container.accountAuthStore
    val auth by account.state.collectAsStateWithLifecycle()
    val owner = auth?.user?.username?.let { list.creator?.username?.equals(it, ignoreCase = true) == true } ?: false

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).readableWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(picksCategoryLabel(list.category)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            if (owner) {
                Text(
                    stringResource(picksStatusLabel(list)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(list.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        list.creator?.let { creator ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().clickable { onOpenProfile(creator.username) },
            ) {
                PicksAvatar(
                    name = creator.displayName,
                    avatarUrl = resolveAvatarUrl(baseUrl, creator.avatarUrl),
                    size = 32.dp,
                )
                Column {
                    Text(creator.displayName, style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.picks_by, "@${creator.username}"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (list.description.isNotBlank()) {
            Text(list.description, style = MaterialTheme.typography.bodyMedium)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onLike, enabled = !busy) {
                Icon(Icons.Rounded.Favorite, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("${stringResource(R.string.picks_like)} ${list.likeCount}")
            }
            FilledTonalButton(onClick = onSave, enabled = !busy) {
                Icon(Icons.Rounded.Bookmark, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("${stringResource(R.string.picks_save)} ${list.saveCount}")
            }
            OutlinedButton(onClick = {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "${list.title}\n${picksShareUrl(list.slug)}")
                }
                context.startActivity(Intent.createChooser(share, context.getString(R.string.picks_share_chooser)))
            }, enabled = !busy) {
                Text(stringResource(R.string.picks_share))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (owner) {
                OutlinedButton(onClick = onEdit, enabled = !busy) { Text(stringResource(R.string.picks_edit)) }
                if (list.visibility != PICKS_VISIBILITY_PRIVATE) {
                    OutlinedButton(onClick = { showUnpublish = true }, enabled = !busy) {
                        Text(stringResource(R.string.picks_unpublish))
                    }
                }
                TextButton(onClick = { showDelete = true }, enabled = !busy) {
                    Text(stringResource(R.string.picks_delete), color = MaterialTheme.colorScheme.error)
                }
            } else {
                TextButton(onClick = { showReport = true }, enabled = !busy) {
                    Text(stringResource(R.string.picks_report))
                }
            }
        }
        if (owner && analytics != null) {
            Text(
                stringResource(R.string.picks_owner_views, analytics.totalVisits, analytics.visits7d),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            stringResource(R.string.picks_items_count, list.items.size.takeIf { it > 0 } ?: list.itemCount),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 4.dp),
        )
        list.items.forEach { item -> PicksItemRow(item) { onOpenItem(item) } }
    }

    if (showReport) {
        var reason by remember { mutableStateOf(PICKS_REPORT_REASONS.first()) }
        AlertDialog(
            onDismissRequest = { showReport = false },
            title = { Text(stringResource(R.string.picks_report_title)) },
            text = {
                Column {
                    PICKS_REPORT_REASONS.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable { reason = option },
                        ) {
                            RadioButton(selected = reason == option, onClick = { reason = option })
                            Text(stringResource(picksReasonLabel(option)))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showReport = false; onReport(reason) }) {
                    Text(stringResource(R.string.picks_report))
                }
            },
            dismissButton = {
                TextButton(onClick = { showReport = false }) { Text(stringResource(R.string.picks_cancel)) }
            },
        )
    }
    if (showUnpublish) {
        AlertDialog(
            onDismissRequest = { showUnpublish = false },
            title = { Text(stringResource(R.string.picks_unpublish_confirm_title)) },
            text = { Text(stringResource(R.string.picks_unpublish_confirm_body)) },
            confirmButton = {
                Button(onClick = { showUnpublish = false; onUnpublish() }) { Text(stringResource(R.string.picks_unpublish)) }
            },
            dismissButton = {
                TextButton(onClick = { showUnpublish = false }) { Text(stringResource(R.string.picks_cancel)) }
            },
        )
    }
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text(stringResource(R.string.picks_delete_confirm_title)) },
            text = { Text(stringResource(R.string.picks_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = { showDelete = false; onDelete() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.picks_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) { Text(stringResource(R.string.picks_cancel)) }
            },
        )
    }
}

@Composable
private fun PicksItemRow(item: CommunityItem, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val poster = item.posterUrl
            if (poster != null) {
                NetImage(
                    url = poster,
                    modifier = Modifier.width(54.dp).height(76.dp).clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Box(
                    Modifier.width(54.dp).height(76.dp).clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                ) { }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(picksMediaLabel(item.mediaType)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (!item.note.isNullOrBlank()) {
                    Text(
                        item.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
