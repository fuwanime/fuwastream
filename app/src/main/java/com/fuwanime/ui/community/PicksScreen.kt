package com.fuwanime.ui.community

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fuwanime.R
import com.fuwanime.data.account.AccountApiClient
import com.fuwanime.data.account.AccountAuthStore
import com.fuwanime.data.account.AccountResult
import com.fuwanime.data.comments.resolveAvatarUrl
import com.fuwanime.data.community.CommunityList
import com.fuwanime.data.community.PICKS_CATEGORIES
import com.fuwanime.data.community.PICKS_SORT_MOST_SAVED
import com.fuwanime.data.community.PICKS_SORT_NEWEST
import com.fuwanime.data.community.PICKS_SORT_TRENDING
import com.fuwanime.ui.components.FuwaSnackbarHost
import com.fuwanime.ui.components.MessageState
import com.fuwanime.ui.components.NetImage
import com.fuwanime.ui.components.readableWidth
import com.fuwanime.util.fuwaViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class PicksViewModel(private val api: AccountApiClient, private val authStore: AccountAuthStore) : ViewModel() {
    data class UiState(
        val query: String = "",
        val sort: String = PICKS_SORT_TRENDING,
        val category: String? = null,
        val mediaType: String? = null,
        val items: List<CommunityList> = emptyList(),
        val hasMore: Boolean = false,
        val nextCursor: String? = null,
        val loading: Boolean = true,
        val loadingMore: Boolean = false,
        val failed: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val loggedIn: StateFlow<Boolean> = authStore.state
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, authStore.current() != null)

    private var ticket = 0
    private var searchJob: Job? = null

    init {
        load()
    }

    fun serverBaseUrl(): String = api.serverBaseUrl()

    fun setSort(value: String) {
        if (value == _state.value.sort) return
        _state.update { it.copy(sort = value) }
        load()
    }

    fun setCategory(value: String?) {
        if (value == _state.value.category) return
        _state.update { it.copy(category = value) }
        load()
    }

    fun setMediaType(value: String?) {
        if (value == _state.value.mediaType) return
        _state.update { it.copy(mediaType = value) }
        load()
    }

    fun setQuery(value: String) {
        if (value == _state.value.query) return
        _state.update { it.copy(query = value) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(350)
            load()
        }
    }

    fun retry() = load()

    fun loadMore() {
        val s = _state.value
        val cursor = s.nextCursor ?: return
        if (!s.hasMore || s.loading || s.loadingMore) return
        val mine = ++ticket
        _state.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            val res = api.communityFeed(s.sort, s.category, s.mediaType, s.query.trim().ifEmpty { null }, cursor, 20)
            if (mine != ticket) return@launch
            when (res) {
                is AccountResult.Ok -> _state.update { st ->
                    val seen = st.items.mapTo(HashSet()) { it.id }
                    st.copy(
                        loadingMore = false,
                        items = st.items + res.data.items.filterNot { it.id in seen },
                        hasMore = res.data.hasMore,
                        nextCursor = res.data.nextCursor,
                    )
                }
                is AccountResult.Error -> _state.update { it.copy(loadingMore = false) }
            }
        }
    }

    private fun load() {
        val mine = ++ticket
        val s = _state.value
        _state.update { it.copy(loading = true, failed = false, loadingMore = false) }
        viewModelScope.launch {
            val res = api.communityFeed(s.sort, s.category, s.mediaType, s.query.trim().ifEmpty { null }, null, 20)
            if (mine != ticket) return@launch
            when (res) {
                is AccountResult.Ok -> _state.update {
                    it.copy(
                        loading = false,
                        failed = false,
                        items = res.data.items,
                        hasMore = res.data.hasMore,
                        nextCursor = res.data.nextCursor,
                    )
                }
                is AccountResult.Error -> _state.update { it.copy(loading = false, failed = true) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PicksRoute(onBack: () -> Unit, onOpenDetail: (String) -> Unit, onPublish: () -> Unit, onOpenFeed: () -> Unit = {}) {
    val vm: PicksViewModel = fuwaViewModel { c, _ -> PicksViewModel(c.accountApiClient, c.accountAuthStore) }
    val state by vm.state.collectAsStateWithLifecycle()
    val loggedIn by vm.loggedIn.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val loginMessage = stringResource(R.string.picks_login_required)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.picks_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back))
                    }
                },
                actions = {
                    TextButton(onClick = onOpenFeed) { Text(stringResource(R.string.picks_feed)) }
                    IconButton(onClick = {
                        if (loggedIn) onPublish() else scope.launch { snackbar.showSnackbar(loginMessage) }
                    }) {
                        Icon(Icons.Rounded.Add, stringResource(R.string.picks_publish))
                    }
                },
            )
        },
        snackbarHost = { FuwaSnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).readableWidth()) {
            OutlinedTextField(
                value = state.query,
                onValueChange = vm::setQuery,
                placeholder = { Text(stringResource(R.string.picks_search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(listOf(PICKS_SORT_TRENDING, PICKS_SORT_NEWEST, PICKS_SORT_MOST_SAVED)) { sort ->
                    FilterChip(
                        selected = state.sort == sort,
                        onClick = { vm.setSort(sort) },
                        label = { Text(stringResource(picksSortLabel(sort))) },
                    )
                }
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = state.mediaType == null,
                        onClick = { vm.setMediaType(null) },
                        label = { Text(stringResource(R.string.picks_filter_all)) },
                    )
                }
                items(listOf("anime", "manga")) { media ->
                    FilterChip(
                        selected = state.mediaType == media,
                        onClick = { vm.setMediaType(media) },
                        label = { Text(stringResource(picksMediaLabel(media))) },
                    )
                }
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = state.category == null,
                        onClick = { vm.setCategory(null) },
                        label = { Text(stringResource(R.string.picks_filter_all)) },
                    )
                }
                items(PICKS_CATEGORIES) { category ->
                    FilterChip(
                        selected = state.category == category,
                        onClick = { vm.setCategory(category) },
                        label = { Text(stringResource(picksCategoryLabel(category))) },
                    )
                }
            }
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.failed && state.items.isEmpty() -> MessageState(
                    icon = Icons.Rounded.Info,
                    title = stringResource(R.string.picks_error),
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = vm::retry,
                    modifier = Modifier.fillMaxWidth(),
                )
                state.items.isEmpty() -> MessageState(
                    icon = Icons.Rounded.Bookmark,
                    title = stringResource(R.string.picks_empty),
                    modifier = Modifier.fillMaxWidth(),
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.items, key = { it.id }) { list ->
                        PicksCard(
                            list = list,
                            baseUrl = vm.serverBaseUrl(),
                            onClick = { onOpenDetail(list.slug) },
                        )
                    }
                    if (state.hasMore) {
                        item(key = "load_more") {
                            OutlinedButton(
                                onClick = vm::loadMore,
                                enabled = !state.loadingMore,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(if (state.loadingMore) R.string.picks_loading_more else R.string.picks_load_more))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PicksCard(list: CommunityList, baseUrl: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    list.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(picksCategoryLabel(list.category)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            list.creator?.let { creator ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PicksAvatar(
                        name = creator.displayName,
                        avatarUrl = resolveAvatarUrl(baseUrl, creator.avatarUrl),
                        size = 20.dp,
                    )
                    Text(
                        stringResource(R.string.picks_by, creator.displayName),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (list.description.isNotBlank()) {
                Text(
                    list.description,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (list.previewPosters.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    list.previewPosters.take(4).forEach { poster ->
                        NetImage(
                            url = poster,
                            modifier = Modifier.size(width = 52.dp, height = 74.dp).clip(RoundedCornerShape(8.dp)),
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.picks_items_count, list.itemCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                list.mediaTypes.take(2).forEach { media ->
                    Text(
                        stringResource(picksMediaLabel(media)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.weight(1f))
                Icon(
                    Icons.Rounded.Favorite,
                    contentDescription = stringResource(R.string.picks_like),
                    modifier = Modifier.size(16.dp),
                    tint = if (list.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(list.likeCount.toString(), style = MaterialTheme.typography.labelSmall)
                Icon(
                    Icons.Rounded.Bookmark,
                    contentDescription = stringResource(R.string.picks_save),
                    modifier = Modifier.size(16.dp),
                    tint = if (list.saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(list.saveCount.toString(), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
