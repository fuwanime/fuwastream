package com.fuwanime.ui.novel

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fuwanime.FuwaApp
import com.fuwanime.R
import com.fuwanime.data.novel.Novel
import com.fuwanime.data.novel.NovelChapter
import com.fuwanime.ui.components.ErrorState
import com.fuwanime.ui.components.FuwaChip
import com.fuwanime.ui.components.FuwaLoading
import com.fuwanime.ui.components.ImageScrim
import com.fuwanime.ui.components.NetImage
import com.fuwanime.ui.components.fadeToBackground
import com.fuwanime.ui.theme.AnimeTheme
import com.fuwanime.ui.theme.rememberAnimeSeed
import com.fuwanime.util.UiText

/** Novel detail: ambient header, primary read CTA, collapsible synopsis, and chapter list. */
@Composable
fun NovelDetailRoute(slug: String, onRead: (slug: String, number: Int) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = (context.applicationContext as FuwaApp).container.novelRepository
    var novel by remember { mutableStateOf<Novel?>(null) }
    var chapters by remember { mutableStateOf<List<NovelChapter>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryKey by remember { mutableIntStateOf(0) }
    val loadFailed = stringResource(R.string.novel_load_failed)
    val progress by repo.progressFor(slug).collectAsState(initial = null)

    LaunchedEffect(slug, retryKey) {
        error = null
        runCatching { repo.detail(slug) to repo.chapters(slug) }
            .onSuccess { (n, c) -> novel = n; chapters = c }
            .onFailure { error = it.message ?: loadFailed }
    }

    val seed by rememberAnimeSeed(novel?.cover)
    AnimeTheme(seed) {
        val bg = MaterialTheme.colorScheme.background
        Box(Modifier.fillMaxSize().background(bg)) {
            val n = novel
            if (n == null) {
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    if (error != null) ErrorState(UiText.raw(error!!), onRetry = { retryKey++ }) else FuwaLoading()
                }
            } else {
                var synopsisExpanded by rememberSaveable(slug) { mutableStateOf(false) }
                val firstChapter = chapters.firstOrNull()?.number
                val targetChapter = progress?.chapterNumber ?: firstChapter
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item(key = "header") {
                        Box {
                            NetImage(n.cover, Modifier.fillMaxWidth().height(200.dp).fadeToBackground(bg), contentScale = ContentScale.Crop)
                            Row(
                                Modifier.statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 68.dp),
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                NetImage(
                                    n.cover,
                                    Modifier.width(104.dp).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.medium),
                                    contentDescription = n.title,
                                    contentScale = ContentScale.Crop,
                                )
                                Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f).padding(bottom = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(n.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    if (n.status.isNotBlank()) {
                                        Text(n.status, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                    item(key = "cta") {
                        Button(
                            onClick = { targetChapter?.let { onRead(slug, it) } },
                            enabled = targetChapter != null,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                progress?.let { stringResource(R.string.novel_continue_reading, it.chapterNumber) }
                                    ?: stringResource(R.string.manga_detail_start),
                            )
                        }
                    }
                    if (n.genres.isNotEmpty()) {
                        item(key = "genres") {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(n.genres.take(5)) { g -> FuwaChip(label = g, selected = false, onClick = {}) }
                            }
                        }
                    }
                    if (n.synopsis.isNotBlank()) {
                        item(key = "synopsis") {
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).clickable { synopsisExpanded = !synopsisExpanded }) {
                                Text(
                                    n.synopsis,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = if (synopsisExpanded) Int.MAX_VALUE else 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    stringResource(if (synopsisExpanded) R.string.manga_detail_less else R.string.manga_detail_more),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                    item(key = "chaptersTitle") {
                        Text(
                            stringResource(R.string.novel_chapter_count, chapters.size),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
                        )
                    }
                    if (chapters.isEmpty() && error == null) {
                        item {
                            Text(
                                stringResource(R.string.novel_no_chapters),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                    items(chapters, key = { it.number }) { ch ->
                        ListItem(
                            headlineContent = { Text(ch.title.ifBlank { stringResource(R.string.novel_chapter_number, ch.number) }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = if (ch.title.isNotBlank()) { { Text(stringResource(R.string.novel_chapter_number, ch.number)) } } else null,
                            modifier = Modifier.clickable { onRead(slug, ch.number) },
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(8.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(ImageScrim.copy(alpha = 0.58f)),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.novel_back), tint = Color.White)
            }
        }
    }
}
