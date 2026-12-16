package com.fuwanime.ui.novel

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuwanime.FuwaApp
import com.fuwanime.R
import com.fuwanime.data.novel.NovelChapter
import com.fuwanime.ui.components.ErrorState
import com.fuwanime.ui.components.FuwaLoading
import com.fuwanime.util.UiText

/** Scrollable prose reader with persistent font size and in-place prev/next chapter stepping (no back-stack piling). */
@Composable
fun NovelReaderRoute(slug: String, number: Int, onNavigate: (Int) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val repo = (context.applicationContext as FuwaApp).container.novelRepository
    var currentNumber by rememberSaveable(slug, number) { mutableIntStateOf(number) }
    val chapterLabel = stringResource(R.string.novel_chapter_number, currentNumber)
    val chapterLoadFailed = stringResource(R.string.novel_chapter_load_failed)
    var text by remember { mutableStateOf("") }
    var title by remember { mutableStateOf(chapterLabel) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var retryKey by remember { mutableIntStateOf(0) }
    // Keep chosen font size across chapter changes in the same novel.
    var fontSize by rememberSaveable(slug) { mutableFloatStateOf(17f) }
    var prevNumber by remember { mutableStateOf<Int?>(null) }
    var nextNumber by remember { mutableStateOf<Int?>(null) }
    val scroll = rememberScrollState()

    LaunchedEffect(slug, currentNumber, retryKey) {
        loading = true; error = null; text = ""
        runCatching {
            val novel = repo.detail(slug)
            val chapters = repo.chapters(slug).sortedBy { it.number }
            val idx = chapters.indexOfFirst { it.number == currentNumber }
            prevNumber = if (idx > 0) chapters[idx - 1].number else chapters.lastOrNull { it.number < currentNumber }?.number
            nextNumber = if (idx in 0 until chapters.lastIndex) chapters[idx + 1].number else chapters.firstOrNull { it.number > currentNumber }?.number
            val body = repo.chapterText(slug, currentNumber)
            title = novel.title
            runCatching { repo.saveProgress(novel, NovelChapter(currentNumber)) }
            body
        }.onSuccess { text = it; scroll.scrollTo(0) }
            .onFailure { error = it.message ?: chapterLoadFailed }
        loading = false
    }

    Scaffold(topBar = {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.novel_back)) }
            Text(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            IconButton(onClick = { if (fontSize > 12f) fontSize -= 1f }) { Icon(Icons.Rounded.TextDecrease, stringResource(R.string.novel_font_smaller)) }
            IconButton(onClick = { if (fontSize < 30f) fontSize += 1f }) { Icon(Icons.Rounded.TextIncrease, stringResource(R.string.novel_font_larger)) }
        }
    }) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when {
                loading -> FuwaLoading(Modifier.align(Alignment.Center))
                error != null -> ErrorState(UiText.raw(error!!), onRetry = { retryKey++ })
                text.isBlank() -> Text(stringResource(R.string.novel_chapter_empty), Modifier.padding(24.dp).align(Alignment.Center))
                else -> Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 20.dp)) {
                    Text(chapterLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Text(text, fontSize = fontSize.sp, lineHeight = (fontSize * 1.6f).sp)
                    Spacer(Modifier.height(24.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val prev = prevNumber
                        val next = nextNumber
                        OutlinedButton(onClick = { prev?.let { currentNumber = it } }, enabled = prev != null, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.novel_prev_chapter, prev ?: (currentNumber - 1)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(onClick = { next?.let { currentNumber = it } }, enabled = next != null, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.novel_next_chapter, next ?: (currentNumber + 1)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }
}
