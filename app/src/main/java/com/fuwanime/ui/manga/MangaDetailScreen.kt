package com.fuwanime.ui.manga

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import com.fuwanime.ui.components.FuwaChip
import com.fuwanime.ui.components.ImageScrim
import com.fuwanime.ui.components.fadeToBackground
import com.fuwanime.ui.motion.sharedKey
import com.fuwanime.ui.motion.sharedPosterKey
import androidx.compose.ui.layout.ContentScale
import androidx.activity.compose.ReportDrawnWhen
import com.fuwanime.util.perfSpan
import com.fuwanime.ui.components.rememberDownloadGate
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.fuwanime.ui.components.FuwaSnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import com.fuwanime.data.local.MangaDownloadEntity
import com.fuwanime.data.local.MangaDownloadState
import com.fuwanime.data.comments.CommentKind
import com.fuwanime.data.comments.seriesCommentKey
import com.fuwanime.ui.comments.CommentsSheet
import com.fuwanime.data.manga.MangaDownloadRepository
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.semantics
import java.text.DateFormat
import com.fuwanime.data.manga.ChapterLang
import com.fuwanime.data.manga.availableLanguages
import com.fuwanime.data.manga.effectiveLanguage
import com.fuwanime.data.manga.mergeChapters
import com.fuwanime.data.manga.MANGA_SOURCE_IDS
import com.fuwanime.data.manga.sourceRank
import com.fuwanime.data.manga.numberKey
import com.fuwanime.data.manga.languageGroup
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Date
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.fuwanime.ui.theme.AnimeTheme
import com.fuwanime.ui.theme.rememberAnimeSeed
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fuwanime.R
import com.fuwanime.data.local.MangaHistoryEntity
import com.fuwanime.data.local.CollectionListEntity
import com.fuwanime.data.local.CollectionStatus
import com.fuwanime.data.local.ContentPreferenceEntity
import com.fuwanime.data.local.TitleNotifyMode
import com.fuwanime.data.notify.NotificationAccess
import com.fuwanime.data.notify.notificationAccess
import com.fuwanime.data.notify.openNotificationSettings
import com.fuwanime.data.manga.Manga
import com.fuwanime.data.CollectionListRepository
import com.fuwanime.data.manga.MangaChapter
import com.fuwanime.data.manga.MangaLibrary
import com.fuwanime.data.manga.MangaRepository
import com.fuwanime.data.manga.firstReadable
import com.fuwanime.ui.components.ErrorState
import com.fuwanime.ui.components.AddToListDialog
import com.fuwanime.ui.components.PersonalRatingNoteCard
import com.fuwanime.ui.components.MessageState
import com.fuwanime.ui.components.NetImage
import com.fuwanime.ui.components.SkeletonBox
import com.fuwanime.ui.components.TagChip
import com.fuwanime.ui.components.readableWidth
import com.fuwanime.util.UiText
import com.fuwanime.util.UiTextException
import com.fuwanime.util.friendlyText
import com.fuwanime.util.fuwaViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Chapter numbers read so far, whichever source the read copy came from. */
fun readKeys(history: List<MangaHistoryEntity>, all: List<MangaChapter>): Set<String> {
    val byId = all.associateBy { it.id }
    return history.mapNotNullTo(HashSet()) { e -> byId[e.chapterId]?.let(::numberKey) }
}

/** The language of the most recently read chapter that is still listed, or null. */
fun historyLanguage(history: List<MangaHistoryEntity>, all: List<MangaChapter>): ChapterLang? {
    val byId = all.associateBy { it.id }
    return history.sortedByDescending { it.updatedAt }.firstNotNullOfOrNull { byId[it.chapterId] }?.let { languageGroup(it.language) }
}

/**
 * The chapter "Lanjut"/"Mulai baca" opens: the last one read if it is still listed, or the listed chapter with the same
 * number (it may now come from a better source; [all] knows the old one's number), else the first readable.
 */
fun resumeTarget(chapters: List<MangaChapter>, history: List<MangaHistoryEntity>, all: List<MangaChapter> = chapters): MangaChapter? {
    val readable = chapters.filter { it.externalUrl == null && it.pages > 0 }
    val byId = readable.associateBy { it.id }
    val byNumber = readable.associateBy { numberKey(it) }
    val allById = all.associateBy { it.id }
    return history.sortedByDescending { it.updatedAt }.firstNotNullOfOrNull { e ->
        byId[e.chapterId] ?: allById[e.chapterId]?.let(::numberKey)?.let { byNumber[it] }
    } ?: firstReadable(chapters)
}

data class MangaDetailState(
    val manga: Manga? = null,
    val chapters: List<MangaChapter>? = null,
    val error: UiText? = null,
    val chaptersError: UiText? = null,
    val history: List<MangaHistoryEntity> = emptyList(),
    val favorite: Boolean = false,
    val collectionStatus: CollectionStatus? = null,
    val preference: ContentPreferenceEntity? = null,
)

class MangaDetailViewModel(
    private val id: String,
    private val repo: MangaRepository,
    private val library: MangaLibrary,
    private val downloadRepo: MangaDownloadRepository,
    private val collections: CollectionListRepository,
    /** Explore source chip the title was opened under ("sh", ...); only that source's chapters are listed. Blank = all sources merged. */
    private val source: String = "",
) : ViewModel() {
    /** Scoped to one source, and the opened title really belongs to it. */
    private val sourceOnly: Boolean get() = source.isNotBlank() && id.startsWith("$source:")

    val downloads: StateFlow<Map<String, MangaDownloadEntity>> =
        downloadRepo.forManga(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun download(chapters: List<MangaChapter>, label: (MangaChapter) -> String, onQueued: (Int) -> Unit) {
        val manga = state.value.manga ?: return
        viewModelScope.launch { onQueued(downloadRepo.enqueue(manga, chapters, label)) }
    }

    fun deleteDownload(chapterId: String) = viewModelScope.launch { downloadRepo.delete(chapterId) }

    private data class Remote(
        val manga: Manga? = null,
        val chapters: List<MangaChapter>? = null,
        val error: UiText? = null,
        val chaptersError: UiText? = null,
    )

    /** True when the maintainers switched this title's source off; downloaded and saved chapters still open. */
    val sourceDisabled: Boolean get() = !repo.isSourceEnabled(id)

    private val remote = MutableStateFlow(Remote())

    val state: StateFlow<MangaDetailState> =
        combine(remote, library.historyFor(id), library.isFavorite(id), library.collectionStatus(id), library.preference(id)) { r, h, f, status, pref ->
            MangaDetailState(r.manga, r.chapters, r.error, r.chaptersError, h, f, status, pref)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MangaDetailState())

    private var loadJob: Job? = null

    init { load(fresh = false) }

    /** [fresh] (retry) forgets what was found before; opening the page reuses it. */
    fun load(fresh: Boolean = true) {
        loadJob?.cancel() // a retry must not race the previous merge's late emissions
        remote.value = Remote()
        loadJob = viewModelScope.launch {
            if (fresh) repo.clearMerged(id) // must finish before the merge starts, or it reads the copy being forgotten
            val manga = try { perfSpan("detail.load") { repo.detail(id) } } catch (e: CancellationException) { throw e } catch (e: Exception) {
                val saved = runCatching { downloadRepo.offlineManga(id) }.getOrNull()
                remote.value = if (saved != null) Remote(manga = saved, chapters = runCatching { downloadRepo.offline(id) }.getOrDefault(emptyList()))
                else {
                    val error = when (e) { is UiTextException -> e.text; else -> e.friendlyText() }
                    Remote(error = error)
                }
                return@launch
            }
            if (sourceOnly) {
                // Opened under a source chip: this source's own chapters, nothing merged in from the others.
                remote.value = Remote(manga = manga)
                try {
                    val own = repo.chapters(id, fresh = fresh)
                    remote.value = remote.value.copy(chapters = own)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val offline = downloadRepo.offline(id)
                    remote.value = if (offline.isNotEmpty()) remote.value.copy(chapters = offline) else remote.value.copy(chaptersError = e.friendlyText())
                }
                return@launch
            }
            remote.value = Remote(manga = manga, chapters = repo.cachedMerged(id))
            if (remote.value.chapters != null) return@launch
            try {
                // Every source's chapters, every language; chapters appear as each source answers.
                perfSpan("detail.mergeComplete") {
                    repo.mergedChaptersFlow(manga).collect { p ->
                        // The stored list shows first; a live partial smaller than it must not make the screen shrink.
                        val shown = remote.value.chapters?.size ?: 0
                        if (p.complete || (p.chapters.isNotEmpty() && p.chapters.size >= shown)) remote.value = remote.value.copy(chapters = p.chapters)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The merge failed, but some chapters may already be on screen; keep them.
                if (!remote.value.chapters.isNullOrEmpty()) return@launch
                val offline = downloadRepo.offline(id)
                remote.value = if (offline.isNotEmpty()) remote.value.copy(chapters = offline) else remote.value.copy(chaptersError = e.friendlyText())
            }
        }
    }

    fun toggleFavorite() {
        val manga = state.value.manga ?: return
        viewModelScope.launch { library.setFavorite(manga, !state.value.favorite) }
    }

    fun setCollectionStatus(status: CollectionStatus?) {
        val manga = state.value.manga ?: return
        viewModelScope.launch { library.setCollectionStatus(manga, status) }
    }

    fun setHiddenFromContinue(hidden: Boolean) = viewModelScope.launch {
        library.updatePreference(id) { it.copy(hiddenFromContinue = hidden) }
    }

    fun setNotificationMode(mode: TitleNotifyMode) = viewModelScope.launch {
        library.updatePreference(id) { it.copy(notifyMode = mode.name) }
    }

    fun setAutoDownload(enabled: Boolean) = viewModelScope.launch {
        library.updatePreference(id) { it.copy(autoDownload = enabled) }
    }

    /** Custom lists this manga belongs to, plus the picker's list catalogue. */
    val lists: StateFlow<List<CollectionListEntity>> =
        collections.lists.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val listMemberships: StateFlow<Set<Long>> =
        collections.memberships("MANGA", id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun toggleList(listId: Long, add: Boolean) {
        val manga = state.value.manga ?: return
        viewModelScope.launch {
            if (add) collections.addItem(listId, "MANGA", id, manga.title, manga.coverUrl.orEmpty())
            else collections.removeItem(listId, "MANGA", id)
        }
    }

    fun createListAndAdd(name: String, emoji: String?) {
        val manga = state.value.manga ?: return
        viewModelScope.launch {
            val listId = collections.createList(name, emoji)
            if (listId > 0) collections.addItem(listId, "MANGA", id, manga.title, manga.coverUrl.orEmpty())
        }
    }

    fun setPersonal(rating: Int, note: String) = viewModelScope.launch {
        library.setPersonal(id, rating, note)
    }

    fun markChapter(chapter: MangaChapter, label: String, read: Boolean) {
        val manga = state.value.manga ?: return
        viewModelScope.launch { library.markChapter(manga, chapter, label, read) }
    }

    fun markBefore(chapter: MangaChapter, chapters: List<MangaChapter>, label: (MangaChapter) -> String) {
        val manga = state.value.manga ?: return
        val target = numberKey(chapter)?.toDoubleOrNull() ?: return
        val before = chapters.filter { c -> numberKey(c)?.toDoubleOrNull()?.let { it < target } == true }
        viewModelScope.launch { library.markChapters(manga, before, label, true) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MangaDetailRoute(mangaId: String, origin: String?, source: String = "", onBack: () -> Unit, onRead: (mangaId: String, chapterId: String) -> Unit, onGenre: (String) -> Unit) {
    // The source is part of the key: the same title opened under a chip and under "Semua" lists different chapters.
    val vm: MangaDetailViewModel = fuwaViewModel(key = "manga-$mangaId-$source") { c, _ -> MangaDetailViewModel(mangaId, c.mangaRepository, c.mangaLibrary, c.mangaDownloads, c.collectionListRepository, source) }
    val state by vm.state.collectAsStateWithLifecycle()
    ReportDrawnWhen { state.chapters != null }
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val lists by vm.lists.collectAsStateWithLifecycle()
    val listMemberships by vm.listMemberships.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    // Plain-context label: the download queue stores it for Library and the notification.
    val labelOf: (MangaChapter) -> String = { c ->
        c.number?.let { ctx.getString(R.string.manga_chapter_number, it) } ?: c.title?.takeIf { it.isNotBlank() } ?: ctx.getString(R.string.manga_chapter_oneshot)
    }
    val gate = rememberDownloadGate()
    val queue: (List<MangaChapter>) -> Unit = { list ->
        gate {
            vm.download(list, labelOf) { n ->
                if (n > 0) scope.launch { snackbar.showSnackbar(ctx.resources.getQuantityString(R.plurals.manga_download_queued, n, n)) }
            }
        }
    }
    var collectionOpen by rememberSaveable { mutableStateOf(false) }
    var notificationOpen by rememberSaveable { mutableStateOf(false) }
    var addToListOpen by rememberSaveable { mutableStateOf(false) }
    var commentsOpen by rememberSaveable { mutableStateOf(false) }

    val mangaSeed by rememberAnimeSeed(state.manga?.coverUrl)
    AnimeTheme(mangaSeed) {
    Box(Modifier.fillMaxSize()) {
        val manga = state.manga
        when {
            state.error != null -> Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.Center) { ErrorState(state.error!!, vm::load) }
            manga == null -> MangaDetailSkeleton()
            else -> {
                // History stays under the opened title, whichever source a chapter comes from.
                val readId = mangaId
                val readIds = state.history.mapTo(HashSet()) { it.chapterId }
                val available = remember(state.chapters) { state.chapters?.let(::availableLanguages).orEmpty() }
                var chosen by rememberSaveable(mangaId) { mutableStateOf<ChapterLang?>(null) }
                val appLang = LocalConfiguration.current.locales[0].language
                // Until a chip is tapped, follow the language last read (else the app language).
                val lang = effectiveLanguage(chosen ?: historyLanguage(state.history, state.chapters.orEmpty()), available, appLang)
                // Everything is read in the app: chapters that only exist on an external site (or have no pages) are left out.
                val inApp = remember(state.chapters, lang) {
                    state.chapters?.let { all -> lang?.let { mergeChapters(all, it) }.orEmpty().filter { it.externalUrl == null && it.pages > 0 } }
                }
                val target = inApp?.let { resumeTarget(it, state.history, state.chapters.orEmpty()) }
                // Read marks also cover the same chapter number read from another source.
                val readNumbers = remember(state.history, state.chapters) { readKeys(state.history, state.chapters.orEmpty()) }
                fun isRead(c: MangaChapter) = c.id in readIds || numberKey(c) in readNumbers
                val resumed = target != null && isRead(target)
                val sources = remember(state.chapters) {
                    state.chapters.orEmpty().map { sourceRank(it.id) }.distinct().sorted()
                        .map { rank -> sourceLabel(MANGA_SOURCE_IDS.getOrElse(rank) { "mp" } + ":") }
                }
                val ranges = remember(inApp) { inApp?.let { chapterRanges(it) }.orEmpty() }
                var picked by rememberSaveable(mangaId) { mutableIntStateOf(-1) }
                // Until the user picks a range, open the one holding the chapter "Lanjut" would read.
                val rangeIndex = if (picked in ranges.indices) picked else {
                    val at = inApp?.indexOfFirst { it.id == target?.id } ?: -1
                    ranges.indexOfFirst { at in it }.coerceAtLeast(0)
                }
                var detailTab by rememberSaveable(mangaId) { mutableIntStateOf(0) }
                LazyColumn(
                    Modifier.fillMaxSize().readableWidth(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    item(key = "header") {
                        Header(manga = manga, origin = origin)
                    }
                    if (vm.sourceDisabled) item(key = "disabled") {
                        MangaSourceNotice(null, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), R.string.manga_source_disabled)
                    }
                    item(key = "read") {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = { target?.let { onRead(readId, it.id) } },
                                enabled = target != null,
                                shape = CircleShape,
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    when {
                                        target == null -> stringResource(R.string.manga_detail_start)
                                        resumed -> stringResource(R.string.manga_detail_resume, chapterLabel(target))
                                        else -> stringResource(R.string.manga_detail_start)
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            FilledTonalIconButton(
                                onClick = { collectionOpen = true },
                                modifier = Modifier.size(48.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(
                                    if (state.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    stringResource(R.string.ux_collection_change),
                                    tint = if (state.favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            FilledTonalIconButton(
                                onClick = { notificationOpen = true },
                                modifier = Modifier.size(48.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.Notifications, stringResource(R.string.ux_notification_title))
                            }
                            Spacer(Modifier.width(6.dp))
                            FilledTonalIconButton(
                                onClick = { addToListOpen = true },
                                modifier = Modifier.size(48.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.PlaylistAdd,
                                    stringResource(R.string.ux_add_to_list),
                                    tint = if (listMemberships.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (manga.tags.isNotEmpty()) {
                        item(key = "tags") {
                            var tagsExpanded by rememberSaveable(mangaId) { mutableStateOf(false) }
                            val shownTags = if (tagsExpanded || manga.tags.size <= 5) manga.tags else manga.tags.take(5)
                            val extra = manga.tags.size - shownTags.size
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(shownTags) { FuwaChip(it, selected = false, onClick = { onGenre(it) }) }
                                if (extra > 0) {
                                    item(key = "tags-more") {
                                        FuwaChip("+$extra", selected = false, onClick = { tagsExpanded = true })
                                    }
                                }
                            }
                        }
                    }
                    item(key = "detailTabs") {
                        androidx.compose.material3.PrimaryTabRow(
                            selectedTabIndex = detailTab,
                            containerColor = MaterialTheme.colorScheme.background,
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            androidx.compose.material3.Tab(
                                selected = detailTab == 0,
                                onClick = { detailTab = 0 },
                                text = {
                                    Text(
                                        inApp?.size?.let { pluralStringResource(R.plurals.manga_detail_chapters_count, it, it) }
                                            ?: stringResource(R.string.manga_detail_chapters),
                                        fontWeight = if (detailTab == 0) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                            androidx.compose.material3.Tab(
                                selected = detailTab == 1,
                                onClick = { detailTab = 1 },
                                text = { Text(stringResource(R.string.mine_group_about), fontWeight = if (detailTab == 1) FontWeight.Bold else FontWeight.Medium) },
                            )
                        }
                    }
                    if (detailTab == 0) {
                        val chapters = inApp
                        when {
                            state.chaptersError != null -> item(key = "chErr") { ErrorState(state.chaptersError!!, vm::load) }
                            // Searching the other sources and loading their chapter lists can take a few seconds.
                            chapters == null -> item(key = "chLoading") {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp).semantics(mergeDescendants = true) {},
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Text(stringResource(R.string.manga_detail_finding_sources), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            chapters.isEmpty() -> item(key = "chEmpty") {
                                MessageState(Icons.AutoMirrored.Rounded.MenuBook, stringResource(R.string.manga_detail_no_chapters))
                            }
                            else -> {
                                if (available.size >= 2) {
                                    item(key = "chLangs") {
                                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(available) { l ->
                                                FuwaChip(stringResource(LANG_LABELS.getValue(l)), selected = l == lang, onClick = { chosen = l; picked = -1 })
                                            }
                                        }
                                    }
                                }
                                if (ranges.isNotEmpty()) {
                                    item(key = "chRanges") {
                                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            itemsIndexed(ranges) { i, r -> FuwaChip(rangeLabel(chapters, r), selected = i == rangeIndex, onClick = { picked = i }) }
                                        }
                                    }
                                }
                                val shown = (ranges.getOrNull(rangeIndex)?.let { chapters.slice(it) } ?: chapters).distinctBy { it.id }
                                item(key = "chDownload") {
                                    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp), contentAlignment = Alignment.CenterEnd) {
                                        TextButton(onClick = { queue(shown) }) {
                                            Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                ranges.getOrNull(rangeIndex)?.let { stringResource(R.string.manga_download_range, rangeLabel(chapters, it)) }
                                                    ?: stringResource(R.string.manga_download_all),
                                            )
                                        }
                                    }
                                }
                                // Full-width single-column chapter rows so chapter titles, dates, and download icons never crush on 360dp phones.
                                items(shown, key = { it.id }) { c ->
                                    ChapterRow(
                                        c = c,
                                        read = isRead(c),
                                        current = resumed && c.id == target?.id,
                                        download = downloads[c.id],
                                        onDownload = { queue(listOf(c)) },
                                        onDelete = { vm.deleteDownload(c.id) },
                                        onMark = { read -> vm.markChapter(c, labelOf(c), read) },
                                        onMarkBefore = { vm.markBefore(c, chapters, labelOf) },
                                        onClick = { onRead(readId, c.id) },
                                    )
                                }
                            }
                        }
                    } else {
                        item(key = "synopsis") { Synopsis(manga) }
                        item(key = "info") {
                            val own = sourceLabel(mangaId)
                            InfoTable(manga, sources.ifEmpty { listOf(own) }.joinToString(" + "), inApp?.maxOfOrNull { it.publishAt }?.takeIf { it > 0 })
                        }
                        item(key = "personal") {
                            PersonalRatingNoteCard(
                                rating = state.preference?.personalRating ?: 0,
                                note = state.preference?.personalNote.orEmpty(),
                                onSave = vm::setPersonal,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        item(key = "credit") {
                            Text(
                                if (sources.size > 1) {
                                    stringResource(R.string.manga_credit_merged, sources.joinToString(" + "))
                                } else {
                                    stringResource(creditRes(mangaId))
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp).navigationBarsPadding(),
                            )
                        }
                    }
                }
            }
        }
        FuwaSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .statusBarsPadding()
                .padding(8.dp)
                .size(40.dp)
                .clip(CircleShape)
                .background(ImageScrim.copy(alpha = 0.58f)),
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back), tint = Color.White)
        }
        if (state.manga != null) {
            IconButton(
                onClick = { commentsOpen = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(8.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(ImageScrim.copy(alpha = 0.58f)),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Chat, stringResource(R.string.comments_title), tint = Color.White)
            }
        }
    }
    if (collectionOpen) {
        MangaCollectionDialog(
            selected = state.collectionStatus,
            hiddenFromContinue = state.preference?.hiddenFromContinue == true,
            onSelect = { vm.setCollectionStatus(it); collectionOpen = false },
            onHidden = vm::setHiddenFromContinue,
            onDismiss = { collectionOpen = false },
        )
    }
    if (notificationOpen) {
        MangaNotificationDialog(
            selected = state.preference?.notifyMode?.let { raw -> TitleNotifyMode.entries.firstOrNull { it.name == raw } } ?: TitleNotifyMode.DEFAULT,
            autoDownload = state.preference?.autoDownload == true,
            onMode = vm::setNotificationMode,
            onAutoDownload = vm::setAutoDownload,
            onDismiss = { notificationOpen = false },
        )
    }
    if (addToListOpen) {
        AddToListDialog(
            lists = lists,
            checkedIds = listMemberships,
            onToggle = vm::toggleList,
            onCreate = vm::createListAndAdd,
            onDismiss = { addToListOpen = false },
        )
    }
    if (commentsOpen && state.manga != null) {
        CommentsSheet(CommentKind.MANGA_SERIES, seriesCommentKey(state.manga!!.title)) { commentsOpen = false }
    }
    }
}

@Composable
private fun MangaDetailSkeleton() {
    LazyColumn(Modifier.fillMaxSize().readableWidth(), contentPadding = PaddingValues(bottom = 24.dp), userScrollEnabled = false) {
        item {
            Row(Modifier.statusBarsPadding().padding(start = 20.dp, end = 12.dp, top = 52.dp), verticalAlignment = Alignment.Bottom) {
                SkeletonBox(Modifier.width(120.dp).aspectRatio(0.7f), shape = RoundedCornerShape(12.dp))
                Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBox(Modifier.fillMaxWidth(0.9f).height(22.dp), shape = RoundedCornerShape(6.dp))
                    SkeletonBox(Modifier.fillMaxWidth(0.6f).height(16.dp), shape = RoundedCornerShape(6.dp))
                    SkeletonBox(Modifier.fillMaxWidth(0.35f).height(14.dp), shape = RoundedCornerShape(6.dp))
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) { SkeletonBox(Modifier.fillMaxWidth().height(40.dp), shape = RoundedCornerShape(12.dp)) }
            }
        }
        item { SkeletonBox(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).height(48.dp), shape = RoundedCornerShape(24.dp)) }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonBox(Modifier.fillMaxWidth().height(14.dp), shape = RoundedCornerShape(4.dp))
                SkeletonBox(Modifier.fillMaxWidth().height(14.dp), shape = RoundedCornerShape(4.dp))
                SkeletonBox(Modifier.fillMaxWidth(0.7f).height(14.dp), shape = RoundedCornerShape(4.dp))
            }
        }
        item { SkeletonBox(Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp).width(140.dp).height(20.dp), shape = RoundedCornerShape(6.dp)) }
        items(6) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { SkeletonBox(Modifier.weight(1f).height(54.dp), shape = RoundedCornerShape(12.dp)) }
            }
        }
    }
}

private val LANG_LABELS = mapOf(ChapterLang.ID to R.string.manga_lang_id, ChapterLang.EN to R.string.manga_lang_en, ChapterLang.RAW to R.string.manga_lang_raw)

/** "Ch. 12", or the chapter title for a oneshot without a number. */
@Composable
internal fun chapterLabel(c: MangaChapter): String =
    c.number?.let { stringResource(R.string.manga_chapter_number, it) } ?: c.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.manga_chapter_oneshot)

@Composable
private fun Header(manga: Manga, origin: String?) {
    val bg = MaterialTheme.colorScheme.background
    Box {
        NetImage(
            manga.coverUrl.orEmpty(),
            Modifier.fillMaxWidth().height(220.dp).fadeToBackground(bg),
            contentDescription = null,
            contentScale = ContentScale.Crop,
        )
        Row(
            Modifier.statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 72.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            NetImage(
                manga.coverUrl.orEmpty(),
                Modifier
                    .width(104.dp)
                    .aspectRatio(2f / 3f)
                    .sharedKey(origin?.let { sharedPosterKey(manga.id, it) })
                    .clip(MaterialTheme.shapes.medium),
                contentDescription = manga.title,
                contentScale = ContentScale.Crop,
            )
            Column(Modifier.weight(1f).padding(start = 16.dp, bottom = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    manga.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                manga.author?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                val meta = listOfNotNull(manga.type, manga.year?.toString(), mangaStatusLabel()(manga.status)).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(meta, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun Synopsis(manga: Manga) {
    if (manga.description.isBlank()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).clickable { expanded = !expanded }) {
        Text(
            manga.description,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            stringResource(if (expanded) R.string.manga_detail_less else R.string.manga_detail_more),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Status, type, year, author, source and last update in a framed two-column table. */
@Composable
private fun InfoTable(manga: Manga, source: String, updated: Long?) {
    val dates = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val rows = listOfNotNull(
        mangaStatusLabel()(manga.status)?.let { R.string.manga_info_status to it },
        manga.type?.let { R.string.manga_info_type to it },
        manga.year?.let { R.string.manga_info_year to it.toString() },
        manga.author?.let { R.string.manga_info_author to it },
        R.string.manga_info_source to source,
        updated?.let { R.string.manga_info_updated to dates.format(Date(it)) },
    )
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp)).border(1.dp, colors.outlineVariant, RoundedCornerShape(12.dp)),
    ) {
        rows.forEachIndexed { i, (label, value) ->
            if (i > 0) HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.width(110.dp))
                Text(value, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
/** Full-width single-column chapter row: clear title, date/language metadata, read mark, and direct download button. */
@Composable
private fun ChapterRow(
    c: MangaChapter,
    read: Boolean,
    current: Boolean,
    download: MangaDownloadEntity?,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    onMark: (Boolean) -> Unit,
    onMarkBefore: () -> Unit,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val dates = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    var menuOpen by remember { mutableStateOf(false) }
    val canDownload = download == null || download.state == MangaDownloadState.FAILED.name
    val actionLabel = stringResource(if (canDownload) R.string.manga_download else R.string.manga_download_delete)
    val act = { if (canDownload) onDownload() else onDelete() }
    val titleSuffix = c.title?.takeIf { it.isNotBlank() && c.number != null && !it.equals(c.number, ignoreCase = true) }
    val subtitle = listOfNotNull(
        c.publishAt.takeIf { it > 0 }?.let { dates.format(Date(it)) },
        c.language.takeIf { it.isNotBlank() }?.uppercase(),
        c.group?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")

    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .clip(MaterialTheme.shapes.small)
                .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true })
                .semantics { customActions = listOf(CustomAccessibilityAction(actionLabel) { act(); true }) },
            shape = MaterialTheme.shapes.small,
            color = if (current) colors.primaryContainer.copy(alpha = 0.45f) else colors.surfaceContainerLow,
            border = BorderStroke(if (current) 1.5.dp else 0.5.dp, if (current) colors.primary else colors.outlineVariant.copy(alpha = 0.35f)),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (titleSuffix != null) "${chapterLabel(c)} — $titleSuffix" else chapterLabel(c),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (read && !current) colors.onSurfaceVariant else colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (read) {
                            Icon(Icons.Rounded.CheckCircle, stringResource(R.string.manga_chapter_read), Modifier.size(15.dp), tint = colors.primary)
                        }
                    }
                    if (subtitle.isNotBlank()) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                IconButton(onClick = act) {
                    if (download != null) {
                        DownloadMark(download)
                    } else {
                        Icon(Icons.Rounded.Download, actionLabel, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                    }
                }
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(if (read) R.string.ux_mark_unread else R.string.ux_mark_read)) },
                onClick = { menuOpen = false; onMark(!read) },
            )
            DropdownMenuItem(text = { Text(stringResource(R.string.ux_mark_before_read)) }, onClick = { menuOpen = false; onMarkBefore() })
            DropdownMenuItem(text = { Text(actionLabel) }, onClick = { menuOpen = false; act() })
        }
    }
}

@Composable
private fun MangaCollectionDialog(
    selected: CollectionStatus?,
    hiddenFromContinue: Boolean,
    onSelect: (CollectionStatus?) -> Unit,
    onHidden: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ux_collection)) },
        text = { Column {
            CollectionStatus.entries.forEach { status ->
                val label = when (status) {
                    CollectionStatus.PLANNED -> R.string.ux_status_planned
                    CollectionStatus.IN_PROGRESS -> R.string.ux_status_in_progress
                    CollectionStatus.WAITING -> R.string.ux_status_waiting
                    CollectionStatus.PAUSED -> R.string.ux_status_paused
                    CollectionStatus.COMPLETED -> R.string.ux_status_completed
                    CollectionStatus.DROPPED -> R.string.ux_status_dropped
                }
                Row(Modifier.fillMaxWidth().clickable { onSelect(status) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected == status, onClick = { onSelect(status) })
                    Text(stringResource(label))
                }
            }
            if (selected != null) {
                Row(Modifier.fillMaxWidth().clickable { onHidden(!hiddenFromContinue) }.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(hiddenFromContinue, onCheckedChange = onHidden)
                    Text(stringResource(R.string.ux_hide_continue))
                }
            }
        } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ux_done)) } },
        dismissButton = { if (selected != null) TextButton(onClick = { onSelect(null) }) { Text(stringResource(R.string.ux_collection_remove)) } },
    )
}

@Composable
private fun MangaNotificationDialog(
    selected: TitleNotifyMode,
    autoDownload: Boolean,
    onMode: (TitleNotifyMode) -> Unit,
    onAutoDownload: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val blocked = notificationAccess(context) != NotificationAccess.GRANTED
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ux_notification_title)) },
        text = { Column {
            // The release feed only carries ongoing manga, so a "final chapter" mode could never fire.
            TitleNotifyMode.entries.filter { it != TitleNotifyMode.FINAL_ONLY }.forEach { mode ->
                val label = when (mode) {
                    TitleNotifyMode.DEFAULT -> R.string.ux_notify_default
                    TitleNotifyMode.ALL -> R.string.ux_notify_all
                    TitleNotifyMode.FINAL_ONLY -> R.string.ux_notify_final
                    TitleNotifyMode.OFF -> R.string.ux_notify_off
                }
                Row(Modifier.fillMaxWidth().clickable { onMode(mode) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected == mode, onClick = { onMode(mode) })
                    Text(stringResource(label))
                }
            }
            Row(Modifier.fillMaxWidth().clickable { onAutoDownload(!autoDownload) }.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Checkbox(autoDownload, onCheckedChange = onAutoDownload)
                Text(stringResource(R.string.ux_auto_download))
            }
            if (blocked) {
                Text(
                    stringResource(R.string.ux_notify_blocked),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
                TextButton(onClick = { openNotificationSettings(context) }) {
                    Text(stringResource(R.string.mine_notify_open_settings))
                }
            }
        } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ux_done)) } },
    )
}

/** Small download state mark in a chapter cell. */
@Composable
private fun DownloadMark(d: MangaDownloadEntity) {
    val tint = MaterialTheme.colorScheme.primary
    val m = Modifier.size(14.dp)
    when (d.state) {
        MangaDownloadState.RUNNING.name -> {
            val running = stringResource(R.string.manga_download_state_running)
            CircularProgressIndicator(
                progress = { if (d.pageCount > 0) d.pagesDone.toFloat() / d.pageCount else 0f },
                modifier = m.semantics { contentDescription = running },
                strokeWidth = 2.dp,
            )
        }
        MangaDownloadState.DONE.name -> Icon(Icons.Rounded.DownloadDone, stringResource(R.string.manga_download_state_done), m, tint = tint)
        MangaDownloadState.FAILED.name -> Icon(Icons.Rounded.ErrorOutline, stringResource(R.string.manga_download_state_failed), m, tint = MaterialTheme.colorScheme.error)
        else -> Icon(Icons.Rounded.Download, stringResource(R.string.manga_download_state_queued), m, tint = tint)
    }
}

/** Index ranges of [size] chapters for the range chips; empty when everything fits on one page. */
fun chapterRanges(chapters: List<MangaChapter>, size: Int = 100): List<IntRange> =
    if (chapters.size <= size) emptyList() else chapters.indices.chunked(size).map { it.first()..it.last() }

/** "1–100" from the chapter numbers at both ends of [range] (oneshots without a number fall back to their position). */
fun rangeLabel(chapters: List<MangaChapter>, range: IntRange): String {
    fun n(i: Int) = chapters[i].number ?: (i + 1).toString()
    return "${n(range.first)}–${n(range.last)}"
}
