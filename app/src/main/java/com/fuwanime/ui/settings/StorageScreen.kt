package com.fuwanime.ui.settings

import android.content.Context
import android.os.Environment
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.SingletonImageLoader
import com.fuwanime.AppContainer
import com.fuwanime.R
import com.fuwanime.data.TRANSLATED_CACHE_DIRS
import com.fuwanime.data.clearImageCaches
import com.fuwanime.data.clearTranslatedPages
import com.fuwanime.data.dirSize
import com.fuwanime.ui.components.readableWidth
import com.fuwanime.util.fuwaViewModel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class StorageKind(val title: Int) {
    DOWNLOADS(R.string.storage_downloads), IMAGES(R.string.storage_images),
    TRANSLATED(R.string.storage_translated), API(R.string.storage_api_cache),
}

class StorageViewModel(private val context: Context, private val c: AppContainer) : ViewModel() {
    var sizes by mutableStateOf<Map<StorageKind, Long>?>(null)
        private set
    /** A picked download folder is neither measured nor cleared; the screen only says so. */
    var hasPickedFolder by mutableStateOf(false)
        private set

    init { refresh() }

    private fun refresh() {
        viewModelScope.launch {
            hasPickedFolder = c.settingsStore.settings.first().downloadFolder != null
            sizes = withContext(Dispatchers.IO) {
                mapOf(
                    StorageKind.DOWNLOADS to downloadDirs().sumOf(::dirSize),
                    StorageKind.IMAGES to ((SingletonImageLoader.get(context).diskCache?.size ?: 0L) + (c.readerImageLoader.diskCache?.size ?: 0L)),
                    StorageKind.TRANSLATED to TRANSLATED_CACHE_DIRS.sumOf { dirSize(File(context.cacheDir, it)) },
                    StorageKind.API to c.apiCacheBytes(),
                )
            }
        }
    }

    private fun downloadDirs() = listOfNotNull(
        context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)?.let { File(it, "fuwanime") },
        context.getExternalFilesDir(null)?.let { File(it, "manga") },
        File(context.filesDir, "manga"),
    )

    fun clear(kind: StorageKind, onDone: () -> Unit) {
        viewModelScope.launch {
            when (kind) {
                StorageKind.DOWNLOADS -> { c.downloadRepository.clearAppFolder(); c.mangaDownloads.clearAppFolder() }
                StorageKind.IMAGES -> withContext(Dispatchers.IO) {
                    clearImageCaches(SingletonImageLoader.get(context)); clearImageCaches(c.readerImageLoader)
                }
                StorageKind.TRANSLATED -> withContext(Dispatchers.IO) { clearTranslatedPages(context.cacheDir) }
                StorageKind.API -> withContext(Dispatchers.IO) { c.clearApiCaches() }
            }
            refresh()
            onDone()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: StorageViewModel = fuwaViewModel { c, _ -> StorageViewModel(context.applicationContext, c) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<StorageKind?>(null) }
    val sizes = vm.sizes
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.storage_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back)) } },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxHeight().readableWidth(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (sizes != null) item {
                Text(
                    stringResource(R.string.storage_total, Formatter.formatFileSize(context, sizes.values.sum())),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
            if (sizes != null) items(StorageKind.entries.toList()) { kind ->
                ListItem(
                    headlineContent = { Text(stringResource(kind.title)) },
                    supportingContent = {
                        val size = Formatter.formatFileSize(context, sizes[kind] ?: 0L)
                        Text(if (kind == StorageKind.DOWNLOADS && vm.hasPickedFolder) size + "\n" + stringResource(R.string.storage_downloads_folder) else size)
                    },
                    trailingContent = { TextButton(onClick = { confirm = kind }) { Text(stringResource(R.string.storage_clear)) } },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
    confirm?.let { kind ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.storage_clear_confirm_title, stringResource(kind.title))) },
            text = { Text(stringResource(if (kind == StorageKind.DOWNLOADS) R.string.storage_clear_downloads_confirm else R.string.storage_clear_cache_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    vm.clear(kind) { scope.launch { snackbar.showSnackbar(context.getString(R.string.storage_cleared)) } }
                }) { Text(stringResource(R.string.storage_clear)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.mine_cancel)) } },
        )
    }
}
