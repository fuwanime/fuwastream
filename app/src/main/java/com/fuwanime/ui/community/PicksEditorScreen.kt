package com.fuwanime.ui.community

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fuwanime.R
import com.fuwanime.data.CollectionListRepository
import com.fuwanime.data.account.AccountApiClient
import com.fuwanime.data.account.AccountAuthStore
import com.fuwanime.data.account.AccountResult
import com.fuwanime.data.community.CommunityItemInput
import com.fuwanime.data.community.CreateListRequest
import com.fuwanime.data.community.PICKS_CATEGORIES
import com.fuwanime.data.community.PICKS_DESCRIPTION_MAX
import com.fuwanime.data.community.PICKS_TITLE_MAX
import com.fuwanime.data.community.PICKS_VISIBILITIES
import com.fuwanime.data.community.PICKS_VISIBILITY_PUBLIC
import com.fuwanime.data.community.PicksDraftItem
import com.fuwanime.data.community.PicksIssue
import com.fuwanime.data.community.PublishedListsStore
import com.fuwanime.data.community.PublishedRef
import com.fuwanime.data.community.ReplaceItemsRequest
import com.fuwanime.data.community.UpdateListRequest
import com.fuwanime.data.community.picksClientRef
import com.fuwanime.data.community.picksDraftItemToInput
import com.fuwanime.data.community.picksIssue
import com.fuwanime.data.local.CollectionItemEntity
import com.fuwanime.ui.components.FuwaSnackbarHost
import com.fuwanime.ui.components.MessageState
import com.fuwanime.ui.components.NetImage
import com.fuwanime.util.fuwaViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class PicksEditorViewModel(
    private val api: AccountApiClient,
    private val authStore: AccountAuthStore,
    private val collections: CollectionListRepository,
    private val publishedStore: PublishedListsStore,
    private val editSlug: String?,
) : ViewModel() {
    data class LocalOption(val id: Long, val name: String, val emoji: String?, val itemCount: Int, val publishedSlug: String?)

    data class ItemDraft(
        val mediaType: String,
        val canonicalKey: String,
        val title: String,
        val sourceKey: String? = null,
        val sourceId: String? = null,
        val posterUrl: String? = null,
        val note: String? = null,
    ) {
        fun toInput() = CommunityItemInput(mediaType, canonicalKey, title, sourceKey, sourceId, posterUrl, note)
    }

    data class UiState(
        val editMode: Boolean = false,
        val loading: Boolean = true,
        val failedLoad: Boolean = false,
        val localLists: List<LocalOption> = emptyList(),
        val selectedLocalListId: Long? = null,
        val selectedPublishedSlug: String? = null,
        val serverId: String? = null,
        val version: Int? = null,
        val title: String = "",
        val description: String = "",
        val category: String = "other",
        val visibility: String = PICKS_VISIBILITY_PUBLIC,
        val items: List<ItemDraft> = emptyList(),
        val saving: Boolean = false,
        val messageRes: Int? = null,
        val publishedSlug: String? = null,
        val savedDone: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState(editMode = editSlug != null))
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var allLocalItems: List<CollectionItemEntity> = emptyList()

    init {
        if (editSlug != null) loadForEdit() else observeLocalLists()
    }

    fun reload() {
        if (editSlug != null) loadForEdit() else observeLocalLists()
    }

    private fun loadForEdit() {
        val slug = editSlug ?: return
        _state.update { it.copy(loading = true, failedLoad = false) }
        viewModelScope.launch {
            when (val res = api.communityDetail(slug)) {
                is AccountResult.Ok -> {
                    val d = res.data
                    val version = d.version
                    if (version == null) {
                        _state.update { it.copy(loading = false, failedLoad = true) }
                        return@launch
                    }
                    _state.update {
                        it.copy(
                            loading = false,
                            failedLoad = false,
                            serverId = d.id,
                            version = version,
                            title = d.title.take(PICKS_TITLE_MAX),
                            description = d.description.take(PICKS_DESCRIPTION_MAX),
                            category = PICKS_CATEGORIES.firstOrNull { c -> c == d.category } ?: "other",
                            visibility = d.visibility,
                            items = d.items.sortedBy { item -> item.position }.map { item ->
                                ItemDraft(item.mediaType, item.canonicalKey, item.title, item.sourceKey, item.sourceId, item.posterUrl, item.note)
                            },
                        )
                    }
                }
                is AccountResult.Error -> _state.update { it.copy(loading = false, failedLoad = true) }
            }
        }
    }

    private fun observeLocalLists() {
        viewModelScope.launch {
            combine(collections.lists, collections.items) { lists, items -> lists to items }.collect { (lists, items) ->
                allLocalItems = items
                val options = lists.map { list ->
                    LocalOption(
                        id = list.id,
                        name = list.name,
                        emoji = list.emoji,
                        itemCount = items.count { it.listId == list.id },
                        publishedSlug = publishedStore.get(list.id)?.slug,
                    )
                }
                _state.update { st ->
                    val selected = st.selectedLocalListId
                    st.copy(
                        localLists = options,
                        loading = false,
                        selectedPublishedSlug = selected?.let { id -> options.firstOrNull { it.id == id }?.publishedSlug },
                    )
                }
            }
        }
    }

    fun selectLocalList(id: Long) {
        val option = _state.value.localLists.firstOrNull { it.id == id } ?: return
        val items = allLocalItems
            .filter { it.listId == id }
            .sortedByDescending { it.addedAt }
            .map { picksDraftItemToInput(PicksDraftItem(it.title, it.poster, it.mediaType, it.contentId)) }
            .map { ItemDraft(it.mediaType, it.canonicalKey, it.title, it.sourceKey, it.sourceId, it.posterUrl, it.note) }
        _state.update {
            it.copy(
                selectedLocalListId = id,
                selectedPublishedSlug = option.publishedSlug,
                title = option.name.trim().take(PICKS_TITLE_MAX),
                description = "",
                items = items,
                messageRes = null,
            )
        }
    }

    fun setTitle(value: String) = _state.update { it.copy(title = value.take(PICKS_TITLE_MAX), messageRes = null) }
    fun setDescription(value: String) = _state.update { it.copy(description = value.take(PICKS_DESCRIPTION_MAX), messageRes = null) }
    fun setCategory(value: String) = _state.update { it.copy(category = value, messageRes = null) }
    fun setVisibility(value: String) = _state.update { it.copy(visibility = value, messageRes = null) }

    fun moveItem(index: Int, up: Boolean) {
        val list = _state.value.items.toMutableList()
        val target = if (up) index - 1 else index + 1
        if (index !in list.indices || target !in list.indices) return
        val moved = list[index]
        list[index] = list[target]
        list[target] = moved
        _state.update { it.copy(items = list, messageRes = null) }
    }

    fun removeItem(index: Int) {
        val list = _state.value.items.toMutableList()
        if (index !in list.indices || list.size <= 1) return
        list.removeAt(index)
        _state.update { it.copy(items = list, messageRes = null) }
    }

    fun dismissMessage() = _state.update { it.copy(messageRes = null) }
    fun consumePublished() = _state.update { it.copy(publishedSlug = null) }
    fun consumeSaved() = _state.update { it.copy(savedDone = false) }

    fun submit() {
        val s = _state.value
        if (s.saving) return
        picksIssue(s.title, s.description, s.items.size)?.let { issue ->
            val res = when (issue) {
                PicksIssue.TITLE_LENGTH -> R.string.picks_err_title_length
                PicksIssue.DESCRIPTION_LENGTH -> R.string.picks_err_description_length
                PicksIssue.ITEMS_COUNT -> R.string.picks_err_items
            }
            _state.update { it.copy(messageRes = res) }
            return
        }
        if (s.editMode) saveEdit(s) else publish(s)
    }

    private fun publish(s: UiState) {
        val localId = s.selectedLocalListId
        if (localId == null) {
            _state.update { it.copy(messageRes = R.string.picks_err_select_list) }
            return
        }
        if (s.selectedPublishedSlug != null) {
            _state.update { it.copy(messageRes = R.string.picks_err_already_published) }
            return
        }
        if (authStore.current() == null) {
            _state.update { it.copy(messageRes = R.string.picks_login_required) }
            return
        }
        _state.update { it.copy(saving = true, messageRes = null) }
        viewModelScope.launch {
            val req = CreateListRequest(
                title = s.title.trim(),
                description = s.description.trim(),
                category = s.category,
                visibility = s.visibility,
                clientRef = picksClientRef(localId),
                items = s.items.map { it.toInput() },
            )
            when (val res = api.publishCommunityList(req)) {
                is AccountResult.Ok -> {
                    publishedStore.put(localId, PublishedRef(res.data.id, res.data.slug))
                    _state.update { it.copy(saving = false, publishedSlug = res.data.slug) }
                }
                is AccountResult.Error -> _state.update { it.copy(saving = false, messageRes = picksSubmitErrorRes(res.code, res.message)) }
            }
        }
    }

    private fun saveEdit(s: UiState) {
        val id = s.serverId ?: return
        val version = s.version ?: return
        _state.update { it.copy(saving = true, messageRes = null) }
        viewModelScope.launch {
            when (val meta = api.updateCommunityList(
                id,
                UpdateListRequest(s.title.trim(), s.description.trim(), s.category, s.visibility, version),
            )) {
                is AccountResult.Ok -> {
                    val next = meta.data.version ?: (version + 1)
                    _state.update { it.copy(version = next) }
                    when (val items = api.replaceCommunityListItems(id, ReplaceItemsRequest(s.items.map { it.toInput() }, next))) {
                        is AccountResult.Ok -> _state.update { it.copy(saving = false, savedDone = true) }
                        is AccountResult.Error -> _state.update { it.copy(saving = false, messageRes = picksSubmitErrorRes(items.code, items.message)) }
                    }
                }
                is AccountResult.Error -> _state.update { it.copy(saving = false, messageRes = picksSubmitErrorRes(meta.code, meta.message)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PicksEditorRoute(editSlug: String?, onBack: () -> Unit, onDone: (String?) -> Unit, onOpenPublished: (String) -> Unit) {
    val vm: PicksEditorViewModel = fuwaViewModel { c, _ ->
        PicksEditorViewModel(
            api = c.accountApiClient,
            authStore = c.accountAuthStore,
            collections = c.collectionListRepository,
            publishedStore = c.publishedListsStore,
            editSlug = editSlug,
        )
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val loggedIn by remember(context) {
        (context.applicationContext as com.fuwanime.FuwaApp).container.accountAuthStore.state
    }.collectAsStateWithLifecycle()
    val loggedInNow = loggedIn != null

    LaunchedEffect(state.publishedSlug) {
        state.publishedSlug?.let { slug ->
            Toast.makeText(context, context.getString(R.string.picks_published_toast), Toast.LENGTH_SHORT).show()
            vm.consumePublished()
            onDone(slug)
        }
    }
    LaunchedEffect(state.savedDone) {
        if (state.savedDone) {
            Toast.makeText(context, context.getString(R.string.picks_saved_toast), Toast.LENGTH_SHORT).show()
            vm.consumeSaved()
            onDone(null)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (state.editMode) R.string.picks_edit_title else R.string.picks_publish_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back))
                    }
                },
            )
        },
        snackbarHost = { FuwaSnackbarHost(remember { SnackbarHostState() }) },
    ) { padding ->
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.failedLoad -> Box(Modifier.fillMaxSize().padding(padding)) {
                MessageState(
                    icon = Icons.Rounded.Info,
                    title = stringResource(R.string.picks_edit_load_failed),
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = vm::reload,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            else -> Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!state.editMode) {
                    Text(stringResource(R.string.picks_pick_local), style = MaterialTheme.typography.titleSmall)
                    if (state.localLists.isEmpty()) {
                        Text(
                            stringResource(R.string.picks_local_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.localLists.forEach { option ->
                                FilterChip(
                                    selected = state.selectedLocalListId == option.id,
                                    onClick = { vm.selectLocalList(option.id) },
                                    enabled = !state.saving,
                                    label = {
                                        Text(
                                            (option.emoji?.takeIf { it.isNotBlank() }?.let { "$it " } ?: "") + option.name,
                                        )
                                    },
                                )
                            }
                        }
                    }
                    val published = state.selectedPublishedSlug
                    if (published != null) {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(stringResource(R.string.picks_already_published), style = MaterialTheme.typography.titleSmall)
                                Text(published, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                OutlinedButton(onClick = { onOpenPublished(published) }, enabled = !state.saving) {
                                    Text(stringResource(R.string.picks_open_published))
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = state.title,
                    onValueChange = vm::setTitle,
                    label = { Text(stringResource(R.string.picks_field_title)) },
                    singleLine = true,
                    enabled = !state.saving,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.description,
                    onValueChange = vm::setDescription,
                    label = { Text(stringResource(R.string.picks_field_description)) },
                    minLines = 3,
                    enabled = !state.saving,
                    modifier = Modifier.fillMaxWidth(),
                )
                PicksCategoryPicker(
                    category = state.category,
                    enabled = !state.saving,
                    onSelect = vm::setCategory,
                )
                Text(stringResource(R.string.picks_visibility_label), style = MaterialTheme.typography.titleSmall)
                PICKS_VISIBILITIES.forEach { visibility ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)),
                    ) {
                        RadioButton(
                            selected = state.visibility == visibility,
                            onClick = { vm.setVisibility(visibility) },
                            enabled = !state.saving,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(picksVisibilityLabel(visibility)), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                stringResource(picksVisibilityDesc(visibility)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (state.items.isNotEmpty()) {
                    Text(
                        stringResource(R.string.picks_items_count, state.items.size),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    state.items.forEachIndexed { index, item ->
                        EditorItemRow(
                            item = item,
                            index = index,
                            count = state.items.size,
                            enabled = !state.saving,
                            onUp = { vm.moveItem(index, true) },
                            onDown = { vm.moveItem(index, false) },
                            onRemove = { vm.removeItem(index) },
                        )
                    }
                }
                val blockedRes = when {
                    !loggedInNow -> R.string.picks_login_required
                    state.editMode -> null
                    state.localLists.isEmpty() -> R.string.picks_local_empty
                    state.selectedLocalListId == null -> R.string.picks_err_select_list
                    state.selectedPublishedSlug != null -> R.string.picks_err_already_published
                    else -> null
                }
                val reasonRes = state.messageRes ?: blockedRes
                val canSubmit = !state.saving && loggedInNow && (state.editMode || (state.selectedLocalListId != null && state.selectedPublishedSlug == null))
                Button(
                    onClick = vm::submit,
                    enabled = canSubmit,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    if (state.saving) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(if (state.editMode) R.string.picks_save_changes else R.string.picks_publish_action))
                    }
                }
                if (reasonRes != null) {
                    Text(
                        text = stringResource(reasonRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.messageRes != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun PicksCategoryPicker(category: String, enabled: Boolean, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                Text(
                    stringResource(R.string.picks_field_category),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(stringResource(picksCategoryLabel(category)))
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            PICKS_CATEGORIES.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(picksCategoryLabel(option))) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun EditorItemRow(
    item: PicksEditorViewModel.ItemDraft,
    index: Int,
    count: Int,
    enabled: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val poster = item.posterUrl
            if (poster != null) {
                NetImage(
                    url = poster,
                    modifier = Modifier.width(44.dp).height(62.dp).clip(RoundedCornerShape(6.dp)),
                )
            } else {
                Box(
                    Modifier.width(44.dp).height(62.dp).clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(picksMediaLabel(item.mediaType)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Row {
                    TextButton(onClick = onUp, enabled = enabled && index > 0) {
                        Text(stringResource(R.string.picks_move_up_cd), style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = onDown, enabled = enabled && index < count - 1) {
                        Text(stringResource(R.string.picks_move_down_cd), style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = onRemove, enabled = enabled && count > 1) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.picks_remove_cd))
                    }
                }
            }
        }
    }
}
