package com.fuwanime.ui.community

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import com.fuwanime.data.community.ActivityItem
import com.fuwanime.data.community.ActivityPage
import com.fuwanime.data.community.CommunityCreator
import com.fuwanime.data.community.CommunityList
import com.fuwanime.data.community.FEED_SCOPE_FOLLOWING
import com.fuwanime.data.community.FEED_SCOPE_GLOBAL
import com.fuwanime.data.community.FollowUser
import com.fuwanime.data.community.PROFILE_BIO_MAX
import com.fuwanime.data.community.ProfileSettingsRequest
import com.fuwanime.data.community.PublicProfile
import com.fuwanime.data.community.profileBioTooLong
import com.fuwanime.ui.components.FuwaSnackbarHost
import com.fuwanime.ui.components.MessageState
import com.fuwanime.ui.components.readableWidth
import com.fuwanime.util.fuwaViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

class CommunityProfileViewModel(
    private val api: AccountApiClient,
    private val authStore: AccountAuthStore,
    private val username: String,
) : ViewModel() {
    data class UiState(val profile: PublicProfile? = null, val loading: Boolean = true, val failed: Boolean = false, val busy: Boolean = false)
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val messages: SharedFlow<Int> = _messages

    init { load() }
    fun serverBaseUrl(): String = api.serverBaseUrl()

    fun load() {
        _state.update { it.copy(loading = true, failed = false) }
        viewModelScope.launch {
            when (val res = api.communityProfile(username)) {
                is AccountResult.Ok -> _state.update { it.copy(loading = false, profile = res.data) }
                is AccountResult.Error -> _state.update { it.copy(loading = false, failed = true) }
            }
        }
    }

    fun refreshSilently() {
        val current = _state.value
        if (current.profile == null || current.loading) return
        viewModelScope.launch {
            when (val res = api.communityProfile(username)) {
                is AccountResult.Ok -> _state.update { it.copy(profile = res.data) }
                is AccountResult.Error -> Unit
            }
        }
    }

    fun toggleFollow() {
        val profile = _state.value.profile ?: return
        if (profile.isSelf) return
        if (authStore.current() == null) { _messages.tryEmit(R.string.picks_login_required); return }
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            when (val res = api.followCommunityProfile(profile.user.username, !profile.isFollowing)) {
                is AccountResult.Ok -> _state.update {
                    it.copy(busy = false, profile = profile.copy(
                        isFollowing = res.data.following,
                        followers = if (profile.followers != null) res.data.followers else null,
                    ))
                }
                is AccountResult.Error -> {
                    _state.update { it.copy(busy = false) }
                    _messages.tryEmit(picksErrorRes(res.code))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunityProfileRoute(
    username: String,
    onBack: () -> Unit,
    onOpenList: (String) -> Unit,
    onOpenFollows: (String, String) -> Unit,
    onOpenSettings: () -> Unit,
    onEditList: (String) -> Unit = {},
) {
    val vm: CommunityProfileViewModel = fuwaViewModel { c, _ ->
        CommunityProfileViewModel(c.accountApiClient, c.accountAuthStore, username)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val container = remember(context) { (context.applicationContext as com.fuwanime.FuwaApp).container }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(context.getString(it)) } }
    LifecycleResumeEffect(Unit) { vm.refreshSilently(); onPauseOrDispose { } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(username) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back)) } },
            )
        },
        snackbarHost = { FuwaSnackbarHost(snackbar) },
    ) { padding ->
        val profile = state.profile
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.failed || profile == null -> Box(Modifier.fillMaxSize().padding(padding)) {
                MessageState(
                    icon = Icons.Rounded.Info,
                    title = stringResource(R.string.social_load_failed),
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = vm::load,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            else -> Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp).readableWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    PicksAvatar(
                        name = profile.user.displayName,
                        avatarUrl = resolveAvatarUrl(vm.serverBaseUrl(), profile.user.avatarUrl),
                        size = 64.dp,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(profile.user.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("@${profile.user.username}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (profile.bio.isNotBlank()) Text(profile.bio, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    profile.followers?.let { count ->
                        TextButton(onClick = { onOpenFollows(profile.user.username, "followers") }) {
                            Text(stringResource(R.string.social_followers_count, count))
                        }
                    }
                    profile.following?.let { count ->
                        TextButton(onClick = { onOpenFollows(profile.user.username, "following") }) {
                            Text(stringResource(R.string.social_following_count, count))
                        }
                    }
                    Text(
                        stringResource(R.string.social_public_lists_count, profile.publicLists),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (profile.isSelf) {
                    OutlinedButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.social_edit_profile))
                    }
                    OwnPicksSection(
                        api = container.accountApiClient,
                        authStore = container.accountAuthStore,
                        onOpenList = onOpenList,
                        onEditList = onEditList,
                    )
                } else {
                    FilledTonalButton(onClick = vm::toggleFollow, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (profile.isFollowing) R.string.social_following else R.string.social_follow))
                    }
                    Text(stringResource(R.string.social_public_lists), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
                    if (profile.lists.isEmpty()) {
                        Text(stringResource(R.string.social_empty_lists), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        profile.lists.forEach { list -> ProfileListCard(list) { onOpenList(list.slug) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileListCard(list: CommunityList, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(list.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.picks_items_count, list.itemCount), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(picksCategoryLabel(list.category)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text("♥ ${list.likeCount}  ★ ${list.saveCount}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

class CommunityFollowsViewModel(
    private val api: AccountApiClient,
    private val authStore: AccountAuthStore,
    private val username: String,
    private val kind: String,
) : ViewModel() {
    data class UiState(
        val items: List<FollowUser> = emptyList(), val loading: Boolean = true, val failed: Boolean = false,
        val loadingMore: Boolean = false, val hasMore: Boolean = false, val nextCursor: String? = null, val busyUser: String? = null,
    )
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val messages: SharedFlow<Int> = _messages

    init { load() }
    fun serverBaseUrl(): String = api.serverBaseUrl()

    fun load() {
        _state.update { it.copy(loading = true, failed = false) }
        viewModelScope.launch {
            when (val res = api.communityFollows(username, kind)) {
                is AccountResult.Ok -> _state.update { it.copy(loading = false, items = res.data.items, hasMore = res.data.hasMore, nextCursor = res.data.nextCursor) }
                is AccountResult.Error -> _state.update { it.copy(loading = false, failed = true) }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        val cursor = s.nextCursor ?: return
        if (!s.hasMore || s.loadingMore) return
        _state.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            when (val res = api.communityFollows(username, kind, cursor)) {
                is AccountResult.Ok -> _state.update { st ->
                    val seen = st.items.mapTo(HashSet()) { it.user.username }
                    st.copy(loadingMore = false, items = st.items + res.data.items.filterNot { it.user.username in seen }, hasMore = res.data.hasMore, nextCursor = res.data.nextCursor)
                }
                is AccountResult.Error -> _state.update { it.copy(loadingMore = false) }
            }
        }
    }

    fun toggleFollow(item: FollowUser) {
        if (authStore.current() == null) { _messages.tryEmit(R.string.picks_login_required); return }
        if (_state.value.busyUser != null) return
        _state.update { it.copy(busyUser = item.user.username) }
        viewModelScope.launch {
            when (val res = api.followCommunityProfile(item.user.username, !item.isFollowing)) {
                is AccountResult.Ok -> _state.update { st ->
                    st.copy(busyUser = null, items = st.items.map { if (it.user.username == item.user.username) it.copy(isFollowing = res.data.following) else it })
                }
                is AccountResult.Error -> {
                    _state.update { it.copy(busyUser = null) }
                    _messages.tryEmit(picksErrorRes(res.code))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunityFollowsRoute(username: String, kind: String, onBack: () -> Unit, onOpenProfile: (String) -> Unit) {
    val vm: CommunityFollowsViewModel = fuwaViewModel { c, _ ->
        CommunityFollowsViewModel(c.accountApiClient, c.accountAuthStore, username, kind)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val currentUsername = (context.applicationContext as com.fuwanime.FuwaApp).container.accountAuthStore.current()?.user?.username
    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(context.getString(it)) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (kind == "followers") R.string.social_followers_title else R.string.social_following_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back)) } },
            )
        },
        snackbarHost = { FuwaSnackbarHost(snackbar) },
    ) { padding ->
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.failed -> Box(Modifier.fillMaxSize().padding(padding)) {
                MessageState(
                    icon = Icons.Rounded.Info,
                    title = stringResource(R.string.social_load_failed),
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = vm::load,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            state.items.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding)) {
                MessageState(icon = Icons.Rounded.Info, title = stringResource(R.string.social_users_empty), modifier = Modifier.fillMaxWidth())
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.items, key = { it.user.username }) { item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { onOpenProfile(item.user.username) }.padding(vertical = 4.dp),
                    ) {
                        PicksAvatar(
                            name = item.user.displayName,
                            avatarUrl = resolveAvatarUrl(vm.serverBaseUrl(), item.user.avatarUrl),
                            size = 40.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.user.displayName, style = MaterialTheme.typography.titleSmall)
                            Text("@${item.user.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!item.user.username.equals(currentUsername, ignoreCase = true)) {
                            FilledTonalButton(
                                onClick = { vm.toggleFollow(item) },
                                enabled = state.busyUser != item.user.username,
                            ) {
                                Text(stringResource(if (item.isFollowing) R.string.social_following else R.string.social_follow))
                            }
                        }
                    }
                }
                if (state.hasMore) {
                    item(key = "more") {
                        OutlinedButton(onClick = vm::loadMore, enabled = !state.loadingMore, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(if (state.loadingMore) R.string.picks_loading_more else R.string.picks_load_more))
                        }
                    }
                }
            }
        }
    }
}

class CommunityProfileSettingsViewModel(
    private val api: AccountApiClient,
    private val authStore: AccountAuthStore,
) : ViewModel() {
    data class UiState(
        val loading: Boolean = true, val failed: Boolean = false, val saving: Boolean = false,
        val bio: String = "", val isPublic: Boolean = true, val showFollowers: Boolean = true, val showActivity: Boolean = true,
        val saved: Boolean = false,
    )
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val messages: SharedFlow<Int> = _messages

    init { load() }

    fun load() {
        if (authStore.current() == null) { _state.update { it.copy(loading = false, failed = true) }; return }
        _state.update { it.copy(loading = true, failed = false) }
        viewModelScope.launch {
            when (val res = api.communityMyProfileSettings()) {
                is AccountResult.Ok -> _state.update { it.copy(loading = false, bio = res.data.bio, isPublic = res.data.isPublic, showFollowers = res.data.showFollowers, showActivity = res.data.showActivity) }
                is AccountResult.Error -> _state.update { it.copy(loading = false, failed = true) }
            }
        }
    }

    fun setBio(value: String) = _state.update { it.copy(bio = value.take(PROFILE_BIO_MAX), saved = false) }
    fun setPublic(value: Boolean) = _state.update { it.copy(isPublic = value) }
    fun setShowFollowers(value: Boolean) = _state.update { it.copy(showFollowers = value) }
    fun setShowActivity(value: Boolean) = _state.update { it.copy(showActivity = value) }

    fun save() {
        val s = _state.value
        if (s.saving) return
        if (profileBioTooLong(s.bio)) { _messages.tryEmit(R.string.social_bio_too_long); return }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val res = api.updateCommunityProfileSettings(ProfileSettingsRequest(s.bio.trim(), s.isPublic, s.showFollowers, s.showActivity))
            when (res) {
                is AccountResult.Ok -> _state.update { it.copy(saving = false, saved = true) }
                is AccountResult.Error -> {
                    _state.update { it.copy(saving = false) }
                    _messages.tryEmit(picksErrorRes(res.code))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunityProfileSettingsRoute(onBack: () -> Unit) {
    val vm: CommunityProfileSettingsViewModel = fuwaViewModel { c, _ ->
        CommunityProfileSettingsViewModel(c.accountApiClient, c.accountAuthStore)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(context.getString(it)) } }
    LaunchedEffect(state.saved) {
        if (state.saved) {
            Toast.makeText(context, context.getString(R.string.social_saved), Toast.LENGTH_SHORT).show()
            onBack()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.social_settings_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back)) } },
            )
        },
        snackbarHost = { FuwaSnackbarHost(snackbar) },
    ) { padding ->
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.failed -> Box(Modifier.fillMaxSize().padding(padding)) {
                MessageState(
                    icon = Icons.Rounded.Info,
                    title = stringResource(R.string.social_load_failed),
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = vm::load,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            else -> Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = state.bio,
                    onValueChange = vm::setBio,
                    label = { Text(stringResource(R.string.social_bio_label)) },
                    minLines = 3,
                    enabled = !state.saving,
                    isError = profileBioTooLong(state.bio),
                    modifier = Modifier.fillMaxWidth(),
                )
                SettingsSwitch(stringResource(R.string.social_setting_public), stringResource(R.string.social_setting_public_desc), state.isPublic, !state.saving, vm::setPublic)
                SettingsSwitch(stringResource(R.string.social_setting_followers), stringResource(R.string.social_setting_followers_desc), state.showFollowers, !state.saving, vm::setShowFollowers)
                SettingsSwitch(stringResource(R.string.social_setting_activity), stringResource(R.string.social_setting_activity_desc), state.showActivity, !state.saving, vm::setShowActivity)
                Button(onClick = vm::save, enabled = !state.saving, modifier = Modifier.fillMaxWidth()) {
                    if (state.saving) CircularProgressIndicator(Modifier.width(18.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.social_save))
                }
                Spacer(Modifier.width(8.dp))
            }
        }
    }
}

@Composable
private fun SettingsSwitch(title: String, description: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

class CommunityFeedViewModel(
    private val api: AccountApiClient,
    private val authStore: AccountAuthStore,
) : ViewModel() {
    data class UiState(
        val scope: String = FEED_SCOPE_GLOBAL, val items: List<ActivityItem> = emptyList(), val loading: Boolean = true,
        val loadingMore: Boolean = false, val failed: Boolean = false, val hasMore: Boolean = false, val nextCursor: String? = null,
    )
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val messages: SharedFlow<Int> = _messages

    init { load() }
    fun serverBaseUrl(): String = api.serverBaseUrl()

    fun setScope(scope: String) {
        if (scope == _state.value.scope) return
        if (scope == FEED_SCOPE_FOLLOWING && authStore.current() == null) { _messages.tryEmit(R.string.picks_login_required); return }
        _state.update { it.copy(scope = scope) }
        load()
    }

    fun load() {
        val scope = _state.value.scope
        _state.update { it.copy(loading = true, failed = false) }
        viewModelScope.launch {
            when (val res = api.communityActivityFeed(scope)) {
                is AccountResult.Ok -> _state.update { it.copy(loading = false, items = res.data.items, hasMore = res.data.hasMore, nextCursor = res.data.nextCursor) }
                is AccountResult.Error -> _state.update { it.copy(loading = false, failed = true) }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        val cursor = s.nextCursor ?: return
        if (!s.hasMore || s.loadingMore || s.loading) return
        _state.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            when (val res = api.communityActivityFeed(s.scope, cursor)) {
                is AccountResult.Ok -> _state.update { st ->
                    val seen = st.items.mapTo(HashSet()) { it.id }
                    st.copy(loadingMore = false, items = st.items + res.data.items.filterNot { it.id in seen }, hasMore = res.data.hasMore, nextCursor = res.data.nextCursor)
                }
                is AccountResult.Error -> _state.update { it.copy(loadingMore = false) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunityFeedRoute(onBack: () -> Unit, onOpenList: (String) -> Unit, onOpenProfile: (String) -> Unit) {
    val vm: CommunityFeedViewModel = fuwaViewModel { c, _ -> CommunityFeedViewModel(c.accountApiClient, c.accountAuthStore) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(context.getString(it)) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.social_feed_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back)) } },
            )
        },
        snackbarHost = { FuwaSnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = state.scope == FEED_SCOPE_GLOBAL, onClick = { vm.setScope(FEED_SCOPE_GLOBAL) }, label = { Text(stringResource(R.string.social_feed_global)) })
                FilterChip(selected = state.scope == FEED_SCOPE_FOLLOWING, onClick = { vm.setScope(FEED_SCOPE_FOLLOWING) }, label = { Text(stringResource(R.string.social_feed_following)) })
            }
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.failed -> MessageState(
                    icon = Icons.Rounded.Info,
                    title = stringResource(R.string.social_load_failed),
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = vm::load,
                    modifier = Modifier.fillMaxWidth(),
                )
                state.items.isEmpty() -> MessageState(icon = Icons.Rounded.Info, title = stringResource(R.string.social_feed_empty), modifier = Modifier.fillMaxWidth())
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(state.items, key = { it.id }) { item ->
                        FeedCard(
                            item = item,
                            baseUrl = vm.serverBaseUrl(),
                            onOpenList = onOpenList,
                            onOpenProfile = onOpenProfile,
                        )
                    }
                    if (state.hasMore) {
                        item(key = "more") {
                            OutlinedButton(onClick = vm::loadMore, enabled = !state.loadingMore, modifier = Modifier.fillMaxWidth()) {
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
private fun FeedCard(item: ActivityItem, baseUrl: String, onOpenList: (String) -> Unit, onOpenProfile: (String) -> Unit) {
    val actor = item.actor
    val list = item.list
    val target = item.targetUser
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { onOpenProfile(actor.username) },
            ) {
                PicksAvatar(name = actor.displayName, avatarUrl = resolveAvatarUrl(baseUrl, actor.avatarUrl), size = 32.dp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    val text = when (item.type) {
                        "published_collection" -> stringResource(R.string.social_feed_published, actor.displayName)
                        "liked_collection" -> stringResource(R.string.social_feed_liked, actor.displayName)
                        "followed_user" -> stringResource(R.string.social_feed_followed, actor.displayName, target?.displayName ?: "")
                        else -> actor.displayName
                    }
                    Text(text, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        remember(item.createdAt) { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.createdAt)) },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (list != null) {
                Card(onClick = { onOpenList(list.slug) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(list.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.picks_items_count, list.itemCount), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(stringResource(picksCategoryLabel(list.category)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            } else if (target != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { onOpenProfile(target.username) },
                ) {
                    PicksAvatar(name = target.displayName, avatarUrl = resolveAvatarUrl(baseUrl, target.avatarUrl), size = 28.dp)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(target.displayName, style = MaterialTheme.typography.titleSmall)
                        Text("@${target.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
