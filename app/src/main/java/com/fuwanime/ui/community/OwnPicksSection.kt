package com.fuwanime.ui.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuwanime.R
import com.fuwanime.data.account.AccountApiClient
import com.fuwanime.data.account.AccountAuthStore
import com.fuwanime.data.account.AccountResult
import com.fuwanime.data.community.CommunityList
import kotlinx.coroutines.launch

/**
 * "Fuwa Picks" block for the signed-in user's profile: shows every owned list
 * (public, unlisted, private) with direct edit and delete actions, not just public ones.
 */
@Composable
fun OwnPicksSection(
    api: AccountApiClient,
    authStore: AccountAuthStore,
    onOpenList: (String) -> Unit,
    onEditList: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenAll: (() -> Unit)? = null,
) {
    val account by authStore.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var lists by remember { mutableStateOf<List<CommunityList>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<CommunityList?>(null) }
    var errorRes by remember { mutableStateOf<Int?>(null) }

    LifecycleResumeEffect(account?.user?.id) {
        if (!loading) refreshKey += 1
        onPauseOrDispose { }
    }

    LaunchedEffect(account?.user?.id, refreshKey) {
        if (account == null) {
            lists = emptyList()
            loading = false
            failed = false
            return@LaunchedEffect
        }
        loading = true
        failed = false
        errorRes = null
        when (val res = api.communityMyLists(limit = 50)) {
            is AccountResult.Ok -> {
                lists = res.data.items
                loading = false
            }
            is AccountResult.Error -> {
                loading = false
                failed = true
            }
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.picks_title), style = MaterialTheme.typography.titleMedium)
            if (onOpenAll != null) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onOpenAll) { Text(stringResource(R.string.picks_view_all)) }
            }
        }
        when {
            account == null -> Text(
                stringResource(R.string.picks_profile_login_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            loading -> Text(
                stringResource(R.string.picks_loading),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.picks_error),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = { refreshKey += 1 }) { Text(stringResource(R.string.common_retry)) }
            }
            lists.isEmpty() -> Text(
                stringResource(R.string.picks_empty_mine),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                errorRes?.let { res ->
                    Text(
                        stringResource(res),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                lists.forEach { list ->
                    OwnPickRow(
                        list = list,
                        busy = busyId != null,
                        onOpen = { onOpenList(list.slug) },
                        onEdit = { onEditList(list.slug) },
                        onDelete = { deleteTarget = list },
                    )
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { if (busyId == null) deleteTarget = null },
            title = { Text(stringResource(R.string.picks_delete_confirm_title)) },
            text = { Text(stringResource(R.string.picks_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    enabled = busyId == null,
                    onClick = {
                        deleteTarget = null
                        busyId = target.id
                        errorRes = null
                        scope.launch {
                            when (val res = api.deleteCommunityList(target.id)) {
                                is AccountResult.Ok -> lists = lists.filterNot { it.id == target.id }
                                is AccountResult.Error -> errorRes = picksErrorRes(res.code)
                            }
                            busyId = null
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.picks_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }, enabled = busyId == null) {
                    Text(stringResource(R.string.picks_cancel))
                }
            },
        )
    }
}

@Composable
private fun OwnPickRow(
    list: CommunityList,
    busy: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f).clickable(onClick = onOpen),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    list.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(picksStatusLabel(list)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        stringResource(R.string.picks_items_count, list.itemCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "♥ ${list.likeCount}  ★ ${list.saveCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            TextButton(
                onClick = onEdit,
                enabled = !busy,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            ) { Text(stringResource(R.string.picks_edit)) }
            TextButton(
                onClick = onDelete,
                enabled = !busy,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            ) { Text(stringResource(R.string.picks_delete), color = MaterialTheme.colorScheme.error) }
        }
    }
}
