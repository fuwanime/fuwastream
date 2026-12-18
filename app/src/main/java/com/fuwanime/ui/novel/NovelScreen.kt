package com.fuwanime.ui.novel
import com.fuwanime.ui.components.FuwaLoading

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.fuwanime.FuwaApp
import com.fuwanime.R
import com.fuwanime.data.novel.Novel
import kotlinx.coroutines.launch
import java.io.IOException

/** Browse + search light novels. Tap opens the detail; "Lanjut baca" jumps back into a chapter. */
@Composable
fun NovelRoute(onNovel: (String) -> Unit, onBack: () -> Unit) = NovelCatalogue(onNovel, onBack)

/**
 * The novel list with its search field. [onBack] null hides the back arrow; [embedded] drops the status-bar and window insets
 * because the page already sits inside Explore, and [bottomPad] keeps the last card clear of the bottom bar and the Komik | Novel switch.
 */
@Composable
fun NovelCatalogue(
    onNovel: (String) -> Unit,
    onBack: (() -> Unit)?,
    embedded: Boolean = false,
    bottomPad: Dp = 0.dp,
) {
    val context = LocalContext.current
    val repo = (context.applicationContext as FuwaApp).container.novelRepository
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    val novels = remember { mutableStateListOf<Novel>() }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val loadFailed = stringResource(R.string.novel_load_failed)

    LaunchedEffect(Unit) {
        runCatching { repo.browse() }
            .onSuccess { novels.apply { clear(); addAll(it) }; error = null }
            .onFailure { error = it.message ?: loadFailed }
        loading = false
    }

    fun runSearch(q: String) {
        loading = true
        scope.launch {
            runCatching { if (q.isBlank()) repo.browse() else repo.search(q) }
                .onSuccess { novels.apply { clear(); addAll(it) }; error = null }
                .onFailure { error = it.message ?: loadFailed }
            loading = false
        }
    }

    Scaffold(
        contentWindowInsets = if (embedded) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            Row(
                Modifier.fillMaxWidth().then(if (embedded) Modifier else Modifier.statusBarsPadding())
                    .padding(start = if (onBack != null) 4.dp else 16.dp, end = 12.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, stringResource(R.string.novel_back)) }
                OutlinedTextField(
                    query,
                    { query = it },
                    placeholder = { Text(stringResource(R.string.novel_search_hint)) },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    modifier = Modifier.weight(1f),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onSearch = { runSearch(query) },
                    ),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                    ),
                )
            }
        },
    ) { pad ->
        when {
            loading -> Box(Modifier.fillMaxSize().padding(pad), Alignment.Center) { FuwaLoading() }
            novels.isEmpty() -> Box(Modifier.fillMaxSize().padding(pad).padding(24.dp), Alignment.Center) {
                Text(error ?: stringResource(R.string.novel_empty), style = MaterialTheme.typography.bodyLarge)
            }
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + bottomPad),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(novels, key = { it.slug }) { novel ->
                    NovelCard(novel) { onNovel(novel.slug) }
                }
            }
        }
    }
}

@Composable
private fun NovelCard(novel: Novel, onClick: () -> Unit) {
    Card(onClick = onClick, shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    )) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = novel.cover,
                contentDescription = novel.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(52.dp, 70.dp).clip(RoundedCornerShape(8.dp)),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(novel.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                if (novel.genres.isNotEmpty()) {
                    Text(novel.genres.take(3).joinToString(" • "), maxLines = 1,
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (novel.synopsis.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(novel.synopsis, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
