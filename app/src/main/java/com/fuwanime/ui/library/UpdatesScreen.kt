package com.fuwanime.ui.library

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fuwanime.R
import com.fuwanime.data.LibraryRepository
import com.fuwanime.data.local.LibraryUpdateEntity
import com.fuwanime.data.local.groupUpdatesByDay
import com.fuwanime.ui.components.IconWithTooltip
import com.fuwanime.ui.components.NetImage
import com.fuwanime.ui.components.readableWidth
import com.fuwanime.util.fuwaViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class UpdatesViewModel(private val library: LibraryRepository) : ViewModel() {
    /** Null until the first read, so the empty state does not flash before the rows arrive. */
    val rows: StateFlow<List<LibraryUpdateEntity>?> =
        library.updates.map<List<LibraryUpdateEntity>, List<LibraryUpdateEntity>?> { it }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun markAllSeen() = viewModelScope.launch { library.markUpdatesSeen() }

    fun clear() = viewModelScope.launch { library.clearUpdates() }
}

/** New episodes and chapters found by the update workers, grouped by day. A row opens the title (anime) or the chapter (manga). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatesRoute(onBack: () -> Unit, onAnime: (String) -> Unit, onChapter: (mangaId: String, chapterId: String) -> Unit) {
    val vm: UpdatesViewModel = fuwaViewModel { c, _ -> UpdatesViewModel(c.libraryRepository) }
    val rows by vm.rows.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.updates_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back)) }
                },
                actions = {
                    if (!rows.isNullOrEmpty()) {
                        IconWithTooltip(stringResource(R.string.updates_mark_seen), Icons.Rounded.DoneAll, vm::markAllSeen)
                        IconWithTooltip(stringResource(R.string.updates_clear), Icons.Rounded.DeleteSweep, vm::clear)
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        val list = rows
        if (list != null && list.isEmpty()) {
            Box(Modifier.fillMaxHeight().fillMaxWidth().padding(padding), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.updates_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(32.dp),
                )
            }
        } else {
            val now = System.currentTimeMillis()
            LazyColumn(
                Modifier.fillMaxHeight().readableWidth(),
                contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                groupUpdatesByDay(list.orEmpty()).forEach { (day, group) ->
                    item(key = "day$day") {
                        Text(
                            DateUtils.getRelativeTimeSpanString(group.first().foundAt, now, DateUtils.DAY_IN_MILLIS).toString(),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                        )
                    }
                    items(group, key = { it.id }) { UpdateRow(it, onAnime, onChapter) }
                }
            }
        }
    }
}

@Composable
private fun UpdateRow(row: LibraryUpdateEntity, onAnime: (String) -> Unit, onChapter: (String, String) -> Unit) {
    val anime = row.mediaType == "ANIME"
    ListItem(
        leadingContent = {
            // 2:3 box with Fit keeps the whole poster visible.
            NetImage(
                row.poster,
                Modifier.width(48.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(6.dp)),
                contentDescription = row.title,
                contentScale = ContentScale.Fit,
            )
        },
        headlineContent = { Text(row.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(stringResource(if (anime) R.string.system_new_episode_text else R.string.system_new_chapter_text, row.label))
        },
        trailingContent = {
            if (!row.seen) Box(Modifier.size(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { if (anime) onAnime(row.contentId) else onChapter(row.contentId, row.id.removePrefix("MANGA:")) },
    )
}
