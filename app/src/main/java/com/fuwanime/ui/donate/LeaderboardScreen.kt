package com.fuwanime.ui.donate

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fuwanime.R
import com.fuwanime.data.account.AccountResult
import com.fuwanime.data.donate.LeaderboardApi
import com.fuwanime.data.donate.LeaderboardDonor
import com.fuwanime.data.donate.LeaderboardGoal
import com.fuwanime.data.donate.LeaderboardResponse
import com.fuwanime.data.donate.LeaderboardTotal
import com.fuwanime.ui.components.FuwaLinearProgress
import com.fuwanime.ui.components.MessageState
import com.fuwanime.ui.components.readableWidth
import com.fuwanime.ui.legal.TRAKTEER_URL
import com.fuwanime.util.fuwaViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LeaderboardViewModel(private val api: LeaderboardApi) : ViewModel() {
    data class UiState(
        val period: String = PERIOD_ALL,
        val loading: Boolean = true,
        val refreshing: Boolean = false,
        val data: LeaderboardResponse? = null,
        val failed: Boolean = false,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()
    private var ticket = 0

    init {
        load(PERIOD_ALL)
    }

    fun selectPeriod(period: String) {
        if (period == _state.value.period) return
        load(period)
    }

    fun retry() = load(_state.value.period)

    fun refresh() = load(_state.value.period, refresh = true)

    private fun load(period: String, refresh: Boolean = false) {
        val mine = ++ticket
        _state.update { s ->
            val samePeriod = s.period == period
            s.copy(
                period = period,
                loading = !samePeriod || (!refresh && s.data == null),
                refreshing = samePeriod && refresh && s.data != null,
                failed = false,
                data = if (samePeriod) s.data else null,
            )
        }
        viewModelScope.launch {
            val result = api.fetch(period)
            if (mine != ticket) return@launch
            _state.update { s ->
                when (result) {
                    is AccountResult.Ok -> s.copy(loading = false, refreshing = false, failed = false, data = result.data)
                    is AccountResult.Error -> s.copy(loading = false, refreshing = false, failed = true)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeaderboardRoute(onBack: () -> Unit) {
    val vm: LeaderboardViewModel = fuwaViewModel { c, _ -> LeaderboardViewModel(c.leaderboardApi) }
    val state by vm.state.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val context = LocalContext.current
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.leaderboard_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back)) }
                },
                actions = {
                    IconButton(onClick = vm::refresh, enabled = !state.loading && !state.refreshing) {
                        Icon(Icons.Rounded.Refresh, stringResource(R.string.leaderboard_refresh))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        val data = state.data
        when {
            data != null -> LeaderboardContent(
                data = data,
                period = state.period,
                topPadding = padding.calculateTopPadding(),
                onPeriod = vm::selectPeriod,
                onSupport = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TRAKTEER_URL))) }
                },
            )
            state.failed -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                MessageState(
                    icon = Icons.Rounded.EmojiEvents,
                    title = stringResource(R.string.leaderboard_failed_title),
                    actionLabel = stringResource(R.string.leaderboard_retry),
                    onAction = vm::retry,
                )
            }
            else -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun LeaderboardContent(
    data: LeaderboardResponse,
    period: String,
    topPadding: androidx.compose.ui.unit.Dp,
    onPeriod: (String) -> Unit,
    onSupport: () -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize().readableWidth(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topPadding + 8.dp,
            bottom = 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        data.goal?.let { goal -> item(key = "goal") { GoalCard(goal) } }
        item(key = "summary") { SummaryCard(data.total) }
        item(key = "period") { PeriodRow(period, onPeriod) }
        if (data.donors.isEmpty()) {
            item(key = "empty") {
                MessageState(
                    icon = Icons.Rounded.Favorite,
                    title = stringResource(R.string.leaderboard_empty_title),
                    message = stringResource(R.string.leaderboard_empty_desc),
                )
            }
        } else {
            items(data.donors, key = { it.rank }) { donor -> DonorRow(donor, data.unit.name) }
        }
        item(key = "cta") {
            FilledTonalButton(onClick = onSupport, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Icon(Icons.Rounded.Favorite, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.leaderboard_support_cta))
            }
        }
    }
}

@Composable
private fun GoalCard(goal: LeaderboardGoal) {
    val locale = LocalConfiguration.current.locales[0]
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                goal.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(10.dp))
            FuwaLinearProgress(
                progress = { goalProgress(goal.collected, goal.target) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(
                    R.string.leaderboard_goal_progress,
                    formatRupiah(goal.collected, locale),
                    formatRupiah(goal.target, locale),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun SummaryCard(total: LeaderboardTotal) {
    val locale = LocalConfiguration.current.locales[0]
    Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
        Text(
            stringResource(R.string.leaderboard_total_amount, formatRupiah(total.amount, locale)),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            stringResource(R.string.leaderboard_total_supporters, total.supporters, total.supports),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PeriodRow(selected: String, onSelect: (String) -> Unit) {
    val options = listOf(
        PERIOD_ALL to R.string.leaderboard_period_all,
        PERIOD_MONTH to R.string.leaderboard_period_month,
        PERIOD_WEEK to R.string.leaderboard_period_week,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (id, label) ->
            FilterChip(
                selected = id == selected,
                onClick = { onSelect(id) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}

@Composable
private fun DonorRow(donor: LeaderboardDonor, unitName: String) {
    val locale = LocalConfiguration.current.locales[0]
    ListItem(
        leadingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "#${donor.rank}",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (donor.rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(34.dp),
                )
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        donorInitials(donor.name),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        },
        headlineContent = { Text(donor.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(stringResource(R.string.leaderboard_donor_line, donor.quantity, unitName)) },
        trailingContent = {
            Text(
                formatRupiah(donor.amount, locale),
                style = MaterialTheme.typography.titleSmall,
            )
        },
    )
}
