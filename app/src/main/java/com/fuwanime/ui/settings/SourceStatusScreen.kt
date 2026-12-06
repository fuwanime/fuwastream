package com.fuwanime.ui.settings

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fuwanime.R
import com.fuwanime.data.LibraryRepository
import com.fuwanime.data.local.SettingsStore
import com.fuwanime.data.manga.MangaSources
import com.fuwanime.data.manga.SourceState
import com.fuwanime.data.manga.SourceStatusRow
import com.fuwanime.data.manga.sourceStatusRows
import com.fuwanime.ui.components.readableWidth
import com.fuwanime.util.fuwaViewModel
import kotlinx.coroutines.launch

/** Reads the local source_stats table once; nothing here touches the network. */
class SourceStatusViewModel(private val library: LibraryRepository, private val settings: SettingsStore, private val sources: MangaSources) : ViewModel() {
    private val ids = sources.all.map { it.id }

    /** Registry rows at once (as "not used yet"), replaced by the real ones when the reads finish; see [loading]. */
    var rows by mutableStateOf(sourceStatusRows(ids, emptyList(), emptyMap(), 0, sources::isEnabled))
        private set
    var loading by mutableStateOf(true)
        private set

    init {
        viewModelScope.launch {
            rows = sourceStatusRows(ids, library.sourceStats(), settings.sourceLastOutcomes(), System.currentTimeMillis(), sources::isEnabled)
            loading = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceStatusRoute(onBack: () -> Unit) {
    val vm: SourceStatusViewModel = fuwaViewModel { c, _ -> SourceStatusViewModel(c.libraryRepository, c.settingsStore, c.mangaSources) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.source_status_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back)) }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxHeight().readableWidth(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(vm.rows, key = { it.id }) { SourceRow(it, vm.loading) }
            item {
                Text(
                    stringResource(R.string.source_status_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun SourceRow(row: SourceStatusRow, loading: Boolean) {
    val (label, bg, fg) = when (row.state) {
        SourceState.OK -> Triple(R.string.source_status_ok, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        SourceState.FAILED -> Triple(R.string.source_status_failed, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
        SourceState.DISABLED -> Triple(R.string.source_status_disabled, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
        SourceState.UNUSED -> Triple(R.string.source_status_unused, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
    }
    ListItem(
        headlineContent = { Text(row.name) },
        supportingContent = if (row.successes + row.failures > 0) {
            {
                Text(
                    stringResource(R.string.source_status_counts, row.successes, row.failures) + "\n" +
                        stringResource(R.string.source_status_last, DateUtils.getRelativeTimeSpanString(row.lastAttemptAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)),
                )
            }
        } else null,
        trailingContent = {
            Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(50)) {
                Text(if (loading) "…" else stringResource(label), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.padding(horizontal = 8.dp),
    )
}
