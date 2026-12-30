package com.fuwanime.ui.leaderboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuwanime.ui.components.NetImage
import com.fuwanime.R
import com.fuwanime.data.comments.resolveAvatarUrl
import com.fuwanime.data.leaderboard.WatchBoard
import com.fuwanime.data.leaderboard.WatchLeaderboardEntry
import com.fuwanime.util.fuwaViewModel
import com.fuwanime.ui.components.FuwaLoading
import com.fuwanime.ui.stats.watchTimeLabel

/**
 * Community leaderboards: who has watched the most, and who has the longest streak.
 *
 * The streak board is the retention lever — a visible rank is the reason not to let a streak die —
 * so both boards show the caller's own standing even when they are far outside the top list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchLeaderboardRoute(onBack: () -> Unit, onOpenProfile: (String) -> Unit = {}) {
    val vm: WatchLeaderboardViewModel = fuwaViewModel { c, _ -> WatchLeaderboardViewModel(c.accountApiClient) }
    val state by vm.state.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.leaderboard_watch_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back)) }
                },
                actions = {
                    IconButton(onClick = vm::refresh, enabled = !state.refreshing) {
                        Icon(Icons.Rounded.Refresh, stringResource(R.string.leaderboard_refresh))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            BoardTabs(state.board, vm::selectBoard)
            when {
                state.loading && state.entries.isEmpty() ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { FuwaLoading() }
                state.failed && state.entries.isEmpty() -> EmptyBoard(onRetry = vm::retry)
                state.entries.isEmpty() -> EmptyBoard(onRetry = vm::retry)
                else -> BoardList(
                    entries = state.entries,
                    board = state.board,
                    onOpenProfile = onOpenProfile,
                )
            }
            // Own standing + opt-out live below the list so they never push the ranking off screen.
            state.standing?.let { standing ->
                OwnStanding(board = state.board, rank = standing.rank, value = standing.value)
            }
            state.optOut?.let { hidden ->
                OptOutRow(hidden = hidden, busy = state.optOutBusy, onToggle = vm::setOptOut)
            }
        }
    }
}

@Composable
private fun BoardTabs(selected: WatchBoard, onSelect: (WatchBoard) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = selected == WatchBoard.Time,
            onClick = { onSelect(WatchBoard.Time) },
            label = { Text(stringResource(R.string.leaderboard_watch_time_tab)) },
            leadingIcon = { Icon(Icons.Rounded.Schedule, null, Modifier.size(18.dp)) },
        )
        FilterChip(
            selected = selected == WatchBoard.Streak,
            onClick = { onSelect(WatchBoard.Streak) },
            label = { Text(stringResource(R.string.leaderboard_watch_streak_tab)) },
            leadingIcon = { Icon(Icons.Rounded.LocalFireDepartment, null, Modifier.size(18.dp)) },
        )
    }
}

@Composable
private fun BoardList(
    entries: List<WatchLeaderboardEntry>,
    board: WatchBoard,
    onOpenProfile: (String) -> Unit,
) {
    val res = LocalContext.current.resources
    LazyColumn(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(entries, key = { it.username }) { entry ->
            BoardRow(
                entry = entry,
                board = board,
                valueLabel = when (board) {
                    WatchBoard.Time -> watchTimeLabel(res, entry.totalWatchMs ?: 0L)
                    WatchBoard.Streak -> stringResource(R.string.leaderboard_streak_days, entry.bestStreak ?: 0)
                },
                onClick = { onOpenProfile(entry.username) },
            )
        }
    }
}

@Composable
private fun BoardRow(
    entry: WatchLeaderboardEntry,
    board: WatchBoard,
    valueLabel: String,
    onClick: () -> Unit,
) {
    val highlight = if (entry.isSelf) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = highlight),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Rank: a medal icon for the podium, the number after that.
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                if (entry.rank <= 3) {
                    Icon(
                        Icons.Rounded.EmojiEvents,
                        null,
                        tint = when (entry.rank) {
                            1 -> MaterialTheme.colorScheme.primary
                            2 -> MaterialTheme.colorScheme.secondary
                            else -> MaterialTheme.colorScheme.tertiary
                        },
                    )
                } else {
                    Text(entry.rank.toString(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }
            Avatar(entry)
            Column(Modifier.weight(1f)) {
                Text(
                    entry.displayName?.takeIf { it.isNotBlank() } ?: entry.username,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.displayName?.isNotBlank() == true) {
                    Text(
                        "@${entry.username}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            Text(
                valueLabel,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun Avatar(entry: WatchLeaderboardEntry) {
    val context = LocalContext.current
    val base = remember(context) { (context.applicationContext as com.fuwanime.FuwaApp).container.accountApiClient.serverBaseUrl() }
    val url = resolveAvatarUrl(base, entry.avatarUrl)
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            (entry.displayName?.takeIf { it.isNotBlank() } ?: entry.username).take(2).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        if (url != null) {
            NetImage(url, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun OwnStanding(board: WatchBoard, rank: Int?, value: Long) {
    val res = LocalContext.current.resources
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    stringResource(R.string.leaderboard_your_rank),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (rank != null) "#$rank" else stringResource(R.string.leaderboard_unranked),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Text(
                when (board) {
                    WatchBoard.Time -> watchTimeLabel(res, value)
                    WatchBoard.Streak -> stringResource(R.string.leaderboard_streak_days, value.toInt())
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun OptOutRow(hidden: Boolean, busy: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.leaderboard_hide_me), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.leaderboard_hide_me_desc),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = hidden, onCheckedChange = onToggle, enabled = !busy)
    }
}

@Composable
private fun EmptyBoard(onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            stringResource(R.string.leaderboard_watch_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        androidx.compose.material3.FilledTonalButton(onClick = onRetry) {
            Text(stringResource(R.string.leaderboard_refresh))
        }
    }
}
