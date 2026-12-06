package com.fuwanime.ui.novel
import com.fuwanime.ui.components.FuwaLoading

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.TextDecrease
import androidx.compose.material.icons.rounded.TextIncrease
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuwanime.FuwaApp
import com.fuwanime.R
import com.fuwanime.data.novel.NovelChapter

/** Scrollable prose reader with font sizing and prev/next; records progress as chapters load. */
@Composable
fun NovelReaderRoute(slug: String, number: Int, onNavigate: (Int) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = (context.applicationContext as FuwaApp).container.novelRepository
    val chapterLabel = stringResource(R.string.novel_chapter_number, number)
    val chapterLoadFailed = stringResource(R.string.novel_chapter_load_failed)
    var text by remember { mutableStateOf("") }
    var title by remember { mutableStateOf(chapterLabel) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var fontSize by rememberSaveable(number) { mutableFloatStateOf(17f) }
    var hasPrev by remember { mutableStateOf(false) }
    var hasNext by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()

    LaunchedEffect(slug, number) {
        loading = true; error = null; text = ""
        runCatching {
            val novel = repo.detail(slug)
            val chapters = repo.chapters(slug)
            hasPrev = chapters.any { it.number < number }
            hasNext = chapters.any { it.number > number }
            val body = repo.chapterText(slug, number)
            title = novel.title
            runCatching { repo.saveProgress(novel, NovelChapter(number)) }
            body
        }.onSuccess { text = it; scroll.scrollTo(0) }
            .onFailure { error = it.message ?: chapterLoadFailed }
        loading = false
    }

    Scaffold(topBar = {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, stringResource(R.string.novel_back)) }
            Text(title, Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.titleSmall)
            IconButton(onClick = { if (fontSize > 12f) fontSize -= 1f }) { Icon(Icons.Rounded.TextDecrease, stringResource(R.string.novel_font_smaller)) }
            IconButton(onClick = { if (fontSize < 30f) fontSize += 1f }) { Icon(Icons.Rounded.TextIncrease, stringResource(R.string.novel_font_larger)) }
        }
    }) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when {
                loading -> FuwaLoading(Modifier.align(Alignment.Center))
                error != null -> Text(error!!, Modifier.padding(24.dp).align(Alignment.Center))
                text.isBlank() -> Text(stringResource(R.string.novel_chapter_empty), Modifier.padding(24.dp).align(Alignment.Center))
                else -> Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 20.dp)) {
                    Text(chapterLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Text(text, fontSize = fontSize.sp, lineHeight = (fontSize * 1.55f).sp)
                    Spacer(Modifier.height(24.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = { onNavigate(number - 1) }, enabled = hasPrev, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.novel_prev_chapter, number - 1))
                        }
                        OutlinedButton(onClick = { onNavigate(number + 1) }, enabled = hasNext, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.novel_next_chapter, number + 1))
                        }
                    }
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }
}
