package com.fuwanime.ui.novel
import com.fuwanime.ui.components.FuwaLoading

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.fuwanime.FuwaApp
import com.fuwanime.R
import com.fuwanime.data.novel.Novel
import com.fuwanime.data.novel.NovelChapter

/** Novel detail: cover, synopsis, genres and the chapter list. Tapping a chapter opens the reader. */
@Composable
fun NovelDetailRoute(slug: String, onRead: (slug: String, number: Int) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = (context.applicationContext as FuwaApp).container.novelRepository
    var novel by remember { mutableStateOf<Novel?>(null) }
    var chapters by remember { mutableStateOf<List<NovelChapter>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    val loadFailed = stringResource(R.string.novel_load_failed)
    val progress by repo.progressFor(slug).collectAsState(initial = null)

    LaunchedEffect(slug) {
        runCatching { repo.detail(slug) to repo.chapters(slug) }
            .onSuccess { (n, c) -> novel = n; chapters = c }
            .onFailure { error = it.message ?: loadFailed }
    }

    Scaffold(topBar = {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, stringResource(R.string.novel_back)) }
            Text(stringResource(R.string.novel_detail_title), Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.titleMedium)
        }
    }) { pad ->
        val n = novel
        if (n == null) {
            Box(Modifier.fillMaxSize().padding(pad), Alignment.Center) {
                if (error != null) Text(error!!) else FuwaLoading()
            }
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp)) {
            item {
                Row {
                    AsyncImage(n.cover, n.title, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(110.dp, 150.dp).clip(RoundedCornerShape(12.dp)))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n.title, style = MaterialTheme.typography.titleLarge)
                        if (n.genres.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(n.genres.joinToString(" • "), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (n.status.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(n.status, style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (n.synopsis.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(n.synopsis, style = MaterialTheme.typography.bodyMedium)
                }
                val p = progress
                if (p != null) {
                    Spacer(Modifier.height(12.dp))
                    FilledTonalButton(onClick = { onRead(slug, p.chapterNumber) }) {
                        Text(stringResource(R.string.novel_continue_reading, p.chapterNumber))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.novel_chapter_count, chapters.size), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
            }
            if (chapters.isEmpty() && error == null) {
                item { Text(stringResource(R.string.novel_no_chapters), style = MaterialTheme.typography.bodyMedium) }
            }
            items(chapters, key = { it.number }) { ch ->
                ListItem(
                    headlineContent = { Text(ch.title.ifBlank { stringResource(R.string.novel_chapter_number, ch.number) }) },
                    supportingContent = if (ch.title.isNotBlank()) { { Text(stringResource(R.string.novel_chapter_number, ch.number)) } } else null,
                    modifier = Modifier.clickable { onRead(slug, ch.number) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
    }
}
