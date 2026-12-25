package com.fuwanime.ui.manga
import com.fuwanime.ui.components.FuwaLinearProgress

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.PowerManager
import android.content.ContextWrapper
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import android.view.WindowManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fuwanime.FuwaApp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.fuwanime.util.runSuspendCatching
import com.fuwanime.R
import com.fuwanime.data.local.MangaDownloadState
import com.fuwanime.data.local.ReaderMode
import com.fuwanime.data.ProfileRepository
import com.fuwanime.data.ProfileRules
import com.fuwanime.data.local.SettingsStore
import com.fuwanime.data.manga.ChapterTranslationState
import com.fuwanime.util.perf
import com.fuwanime.util.perfSpan
import com.fuwanime.util.traceSection
import com.fuwanime.data.manga.MangaChapterTranslator
import com.fuwanime.data.manga.MangaTranslateWorker
import com.fuwanime.data.manga.TranslatorBusyException
import com.fuwanime.data.manga.Manga
import com.fuwanime.data.manga.MangaChapter
import com.fuwanime.data.manga.MangaDownloadRepository
import com.fuwanime.data.manga.MangaLibrary
import com.fuwanime.data.manga.MangaRepository
import com.fuwanime.data.manga.MangaStatus
import com.fuwanime.data.manga.mangaPageCandidates
import com.fuwanime.data.manga.isKomikuId
import com.fuwanime.data.manga.isShinigamiId
import com.fuwanime.data.manga.mangaPageCandidates
import com.fuwanime.data.manga.mergeChapters
import com.fuwanime.data.manga.nextChapter
import com.fuwanime.data.manga.previousChapter
import com.fuwanime.data.manga.readerLanguage
import com.fuwanime.data.manga.withChapter
import com.fuwanime.ui.components.ErrorState
import com.fuwanime.ui.components.SkeletonBox
import com.fuwanime.util.UiText
import com.fuwanime.util.UiTextException
import com.fuwanime.util.friendlyText
import com.fuwanime.util.text
import com.fuwanime.util.fuwaViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive

fun readerChapter(chapters: List<MangaChapter>, chapterId: String, savedLabel: String?): MangaChapter =
    chapters.firstOrNull { it.id == chapterId }
        ?: MangaChapter(chapterId, number = null, title = savedLabel, language = "", group = null, pages = 0, externalUrl = null, publishAt = 0)

fun readerStartIndex(savedPage: Int?, pageCount: Int): Int =
    if (pageCount <= 0) 0 else (savedPage ?: 0).coerceIn(0, pageCount - 1)

fun shouldAdvanceReaderOnTap(currentPage: Int, pageCount: Int, hasNext: Boolean): Boolean =
    hasNext && pageCount > 0 && currentPage >= pageCount - 1

internal data class ProgressiveTranslationSnapshot(
    val pages: List<String>,
    val translatedCount: Int,
)

/** Keeps page positions stable while replacing only translations that are already cached. */
internal fun progressiveTranslationSnapshot(
    originalPages: List<String>,
    cachedPages: List<String?>,
): ProgressiveTranslationSnapshot {
    var translatedCount = 0
    val pages = originalPages.mapIndexed { index, original ->
        cachedPages.getOrNull(index)?.also { translatedCount++ } ?: original
    }
    return ProgressiveTranslationSnapshot(pages, translatedCount)
}

data class ReaderState(
    val manga: Manga? = null,
    val chapters: List<MangaChapter> = emptyList(),
    val chapter: MangaChapter? = null,
    val pages: List<String>? = null,
    val startPage: Int = 0,
    val error: UiText? = null,
    val requestedId: String = "",
    val generation: Int = 0,
)

private const val PREFETCH_TTL_MS = 5 * 60_000L

class MangaReaderViewModel(
    private val mangaId: String,
    firstChapterId: String,
    private val repo: MangaRepository,
    private val library: MangaLibrary,
    private val settings: SettingsStore,
    private val downloads: MangaDownloadRepository,
    private val translator: MangaChapterTranslator,
    private val appScope: kotlinx.coroutines.CoroutineScope,
    private val cacheDir: java.io.File,
    private val profile: ProfileRepository? = null,
    /** Updates the launcher widget and shortcut after progress is stored (saves are debounced to about one a second). */
    private val refreshHomeSurfaces: () -> Unit = {},
    private val appContext: Context,
    /** Explore source chip the title was opened under; chapters and page fallbacks stay in that source. Blank = all sources. */
    private val source: String = "",
) : ViewModel() {
    private val sourceOnly: Boolean get() = source.isNotBlank() && mangaId.startsWith("$source:")
    private val _state = MutableStateFlow(ReaderState())
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    private val _translation = MutableStateFlow(ChapterTranslationState())
    val translation: StateFlow<ChapterTranslationState> = _translation.asStateFlow()

    private var translationWorkJob: kotlinx.coroutines.Job? = null
    private var openJob: kotlinx.coroutines.Job? = null

    val translationEnabled: StateFlow<Boolean> = settings.mangaTranslate
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val autoScrollEnabled: StateFlow<Boolean> = settings.mangaAutoScroll
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val keepScreenOn: StateFlow<Boolean> = settings.mangaKeepScreenOn
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setKeepScreenOn(enabled: Boolean) = viewModelScope.launch { settings.setMangaKeepScreenOn(enabled) }

    val tapLayout: StateFlow<TapLayout> = settings.mangaTapZones
        .map { raw -> TapLayout.entries.firstOrNull { it.name == raw } ?: TapLayout.OFF }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TapLayout.OFF)
    val readerFilter: StateFlow<ReaderFilter> = settings.mangaFilter
        .map { raw -> ReaderFilter.entries.firstOrNull { it.name == raw } ?: ReaderFilter.NONE }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReaderFilter.NONE)
    val volumeKeys: StateFlow<Boolean> = settings.mangaVolumeKeys
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val brightness: StateFlow<Int> = settings.mangaBrightness
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun setTapLayout(v: TapLayout) = viewModelScope.launch { settings.setMangaTapZones(v.name) }
    fun setReaderFilter(v: ReaderFilter) = viewModelScope.launch { settings.setMangaFilter(v.name) }
    fun setVolumeKeys(v: Boolean) = viewModelScope.launch { settings.setMangaVolumeKeys(v) }
    val dualCoverAlone: StateFlow<Boolean> = settings.mangaDualCover
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
    fun setDualCoverAlone(v: Boolean) = viewModelScope.launch { settings.setMangaDualCover(v) }
    fun setBrightness(percent: Int) = viewModelScope.launch { settings.setMangaBrightness(percent.coerceIn(0, 100)) }

    val readerMode: StateFlow<ReaderMode> = library.preference(mangaId).map { pref ->
        pref?.readerMode?.let { raw -> ReaderMode.entries.firstOrNull { it.name == raw } } ?: ReaderMode.WEBTOON
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReaderMode.WEBTOON)

    init { open(firstChapterId) }

    private fun errorText(e: Throwable): UiText = when {
        e is UiTextException -> e.text
        else -> e.friendlyText()
    }

    /** Translation failures are localised; raw translator/internal exception text must never reach the reader. */
    private fun translationErrorText(e: Throwable): UiText {
        if (e is UiTextException) return e.text
        if (e is TranslatorBusyException) return UiText(R.string.manga_reader_translate_busy)
        val msg = e.message.orEmpty()
        return when {
            msg.contains("HTTP 4", ignoreCase = true) ||
                msg.contains("Gagal mengunduh halaman", ignoreCase = true) ||
                msg.contains("Halaman kosong", ignoreCase = true) ->
                UiText(R.string.manga_reader_translate_image_failed)
            msg.contains("tidak dapat dibaca", ignoreCase = true) ||
                msg.contains("decode", ignoreCase = true) ||
                msg.contains("dimensi gambar", ignoreCase = true) ->
                UiText(R.string.manga_reader_translate_decode_failed)
            msg.contains("sibuk", ignoreCase = true) ||
                msg.contains("menolak permintaan", ignoreCase = true) ||
                msg.contains("jawaban kosong", ignoreCase = true) ->
                UiText(R.string.manga_reader_translate_busy)
            else -> UiText(R.string.manga_reader_translate_failed)
        }
    }

    private fun progressivePages(chapterId: String, originalPages: List<String>): ProgressiveTranslationSnapshot =
        progressiveTranslationSnapshot(
            originalPages = originalPages,
            cachedPages = translator.cachedChapterPageSlots(cacheDir, chapterId, originalPages.size),
        )

    fun open(chapterId: String) {
        if (_state.value.requestedId != chapterId) {
            translationWorkJob?.cancel()
            _translation.value = ChapterTranslationState()
        }
        _state.value = _state.value.copy(chapter = null, pages = null, error = null, requestedId = chapterId)
        prefetchingId = null
        perf.start("reader.firstPage")
        openJob?.cancel()
        openJob = viewModelScope.launch {
            val start = _state.value
            readerLoad(
                chapterId = chapterId,
                knownManga = start.manga,
                knownChapters = start.chapters,
                saved = {
                    library.historyFor(mangaId).first().let { rows ->
                        val row = rows.firstOrNull { it.chapterId == chapterId }
                        val any = row ?: rows.firstOrNull()
                        ReaderSaved(
                            row?.chapterLabel, row?.page,
                            any?.let { Manga(mangaId, it.mangaTitle, it.coverUrl, "", emptyList(), MangaStatus.UNKNOWN, null, null) },
                        )
                    }
                },
                loadPages = { perfSpan("reader.pages") { downloads.localPages(chapterId) ?: freshPrefetched(chapterId) ?: repo.pagesWithFallback(mangaId, chapterId, start.chapters, sourceOnly) } },
                loadDetails = {
                    val manga = start.manga ?: repo.detail(mangaId)
                    manga to start.chapters.ifEmpty {
                        val all = if (sourceOnly) repo.chapters(mangaId) else repo.mergedChapters(manga)
                        val merged = traceSection("reader.mergeChapters") { readerLanguage(all, chapterId, repo.language())?.let { mergeChapters(all, it) } ?: all }
                        all.firstOrNull { it.id == chapterId }?.let { withChapter(merged, it) } ?: merged
                    }
                },
                offline = {
                    downloads.row(chapterId)?.takeIf { it.state == MangaDownloadState.DONE.name }?.let { row ->
                        (start.manga ?: Manga(row.mangaId, row.mangaTitle, row.coverUrl, "", emptyList(), MangaStatus.UNKNOWN, null, null)) to
                            downloads.offline(mangaId)
                    }
                },
            ).collect { load ->
                if (!_state.value.acceptFor(chapterId)) return@collect
                when (load) {
                    is ReaderLoad.PagesReady -> _state.value = ReaderState(
                        load.manga, load.chapters, load.chapter, load.pages, load.startPage,
                        requestedId = chapterId, generation = _state.value.generation,
                    )
                    is ReaderLoad.DetailsReady -> _state.update { it.copy(manga = load.manga, chapters = load.chapters, chapter = load.chapter) }
                    is ReaderLoad.Failed -> _state.value = _state.value.copy(error = errorText(load.error))
                }
            }
        }
    }

    private var prefetchingId: String? = null
    private var prefetched: Triple<String, List<String>, Long>? = null

    /** The prefetched list is used once, and only while its (possibly signed) URLs are still fresh. */
    private fun freshPrefetched(chapterId: String): List<String>? =
        prefetched?.takeIf { it.first == chapterId && System.currentTimeMillis() - it.third < PREFETCH_TTL_MS }?.second
            .also { prefetched = null }

    /** Fetches the next chapter's page list and keeps it for [open]. Null if already done/running or failed; a cancelled or failed fetch can retry. */
    suspend fun prefetchNext(next: MangaChapter): List<String>? {
        if (prefetchingId == next.id) return null
        prefetchingId = next.id
        var ok = false
        try {
            return repo.pages(next.id).also { prefetched = Triple(next.id, it, System.currentTimeMillis()); ok = true }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        } finally {
            if (!ok) prefetchingId = null
        }
    }

    fun refreshPages() {
        val chapter = _state.value.chapter ?: return
        _translation.value = ChapterTranslationState()
        viewModelScope.launch {
            try {
                val pages = repo.pages(chapter.id)
                _state.value = _state.value.copy(pages = pages, generation = _state.value.generation + 1)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = errorText(e))
            }
        }
    }

    fun saveProgress(chapterId: String, page: Int, pageCount: Int, chapterLabel: String) {
        if (!_state.value.detailsLoaded()) return
        val manga = _state.value.manga ?: return
        val chapter = _state.value.run { chapter?.takeIf { it.id == chapterId } ?: readerChapter(chapters, chapterId, chapterLabel) }
        appScope.launch {
            library.saveProgress(manga, chapter, chapterLabel, page, pageCount)
            refreshHomeSurfaces()
            // Saved on every page turn; the quest counts each chapter id only once.
            if (ProfileRules.chapterRead(page, pageCount)) profile?.onChapterRead(chapter.id)
        }
    }

    fun setReaderMode(mode: ReaderMode) = viewModelScope.launch {
        library.updatePreference(mangaId) { it.copy(readerMode = mode.name) }
    }

    fun setTranslationEnabled(enabled: Boolean) = viewModelScope.launch {
        settings.setMangaTranslate(enabled)
        if (!enabled) _translation.value = ChapterTranslationState()
    }

    fun setAutoScrollEnabled(enabled: Boolean) = viewModelScope.launch {
        settings.setMangaAutoScroll(enabled)
    }

    fun translateCurrentChapter() {
        val chapter = _state.value.chapter ?: return
        if (_translation.value.running) return
        viewModelScope.launch {
            val pages = _state.value.pages ?: return@launch
            val cached = translator.cachedChapterPages(cacheDir, chapter.id, pages.size)
            if (cached != null) {
                _translation.value = ChapterTranslationState(running = false, done = cached.size, total = cached.size, pages = cached)
                settings.setMangaTranslate(true)
                return@launch
            }
            val progressive = progressivePages(chapter.id, pages)
            _translation.value = ChapterTranslationState(
                running = true,
                done = progressive.translatedCount,
                total = pages.size,
                pages = progressive.pages,
            )
            MangaTranslateWorker.enqueue(
                appContext,
                chapter.id,
                _state.value.manga?.title.orEmpty(),
                chapter.number?.let { appContext.getString(R.string.manga_chapter_number, it) }
                    ?: chapter.title.orEmpty(),
                chapter.language,
            )
            settings.setMangaTranslate(true)
            watchTranslationWork(chapter.id, pages.size)
        }
    }

    /** Mirrors the foreground notification's WorkManager state while the reader is open. */
    private fun watchTranslationWork(chapterId: String, pageCount: Int) {
        translationWorkJob?.cancel()
        translationWorkJob = viewModelScope.launch {
            var observedWorkId: java.util.UUID? = null
            WorkManager.getInstance(appContext)
                .getWorkInfosForUniqueWorkFlow(MangaTranslateWorker.uniqueName(chapterId))
                .collect { infos ->
                    val active = infos.firstOrNull {
                        it.state == WorkInfo.State.ENQUEUED ||
                            it.state == WorkInfo.State.BLOCKED ||
                            it.state == WorkInfo.State.RUNNING
                    }
                    if (active != null) observedWorkId = active.id
                    val work = active ?: observedWorkId?.let { id -> infos.firstOrNull { it.id == id } }
                        ?: return@collect
                    if (_state.value.chapter?.id != chapterId) return@collect
                    val originalPages = _state.value.pages ?: return@collect
                    val done = work.progress.getInt(MangaTranslateWorker.KEY_DONE, 0)
                    val total = work.progress.getInt(MangaTranslateWorker.KEY_TOTAL, pageCount)
                    val progressive = progressivePages(chapterId, originalPages)
                    val ready = maxOf(done, progressive.translatedCount)
                    when (work.state) {
                        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED, WorkInfo.State.RUNNING ->
                            _translation.update {
                                it.copy(
                                    running = true,
                                    done = ready,
                                    total = total,
                                    pages = progressive.pages,
                                    error = null,
                                )
                            }
                        WorkInfo.State.SUCCEEDED -> {
                            val cached = translator.cachedChapterPages(cacheDir, chapterId, pageCount)
                            if (cached != null) {
                                _translation.value = ChapterTranslationState(
                                    running = false,
                                    done = cached.size,
                                    total = cached.size,
                                    pages = cached,
                                )
                            } else {
                                _translation.update {
                                    it.copy(running = false, done = ready, total = total, pages = progressive.pages)
                                }
                            }
                            translationWorkJob?.cancel()
                        }
                        WorkInfo.State.FAILED -> {
                            _translation.update {
                                it.copy(
                                    running = false,
                                    done = ready,
                                    total = total,
                                    pages = progressive.pages,
                                    error = if (ready > 0) {
                                        UiText(R.string.manga_reader_translate_partial_failed, listOf(ready, total))
                                    } else {
                                        UiText(R.string.manga_reader_translate_failed)
                                    },
                                )
                            }
                            translationWorkJob?.cancel()
                        }
                        WorkInfo.State.CANCELLED -> {
                            _translation.update {
                                it.copy(running = false, done = ready, total = total, pages = progressive.pages)
                            }
                            translationWorkJob?.cancel()
                        }
                    }
                }
        }
    }

    fun showOriginal() { _translation.value = ChapterTranslationState() }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(FlowPreview::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MangaReaderRoute(mangaId: String, chapterId: String, source: String = "", onBack: () -> Unit) {
    val ctx = LocalContext.current
    val vm: MangaReaderViewModel = fuwaViewModel(key = "reader-$mangaId-$chapterId-$source") { c, _ ->
        MangaReaderViewModel(mangaId, chapterId, c.mangaRepository, c.mangaLibrary, c.settingsStore, c.mangaDownloads, c.mangaTranslator, c.appScope, ctx.cacheDir, c.profileRepository, c::refreshHomeSurfaces, ctx.applicationContext, source)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val storedMode by vm.readerMode.collectAsStateWithLifecycle()
    val dualCoverAlone by vm.dualCoverAlone.collectAsStateWithLifecycle()
    val windowConfig = LocalConfiguration.current
    val dualAvailable = dualPageActive(windowConfig.screenWidthDp, windowConfig.screenHeightDp)
    val readerMode = effectiveReaderMode(storedMode, dualAvailable)
    val translation by vm.translation.collectAsStateWithLifecycle()
    val translationEnabled by vm.translationEnabled.collectAsStateWithLifecycle()
    val autoScrollEnabled by vm.autoScrollEnabled.collectAsStateWithLifecycle()
    val keepScreenOn by vm.keepScreenOn.collectAsStateWithLifecycle()
    val tapLayout by vm.tapLayout.collectAsStateWithLifecycle()
    val readerFilter by vm.readerFilter.collectAsStateWithLifecycle()
    val volumeKeys by vm.volumeKeys.collectAsStateWithLifecycle()
    val brightness by vm.brightness.collectAsStateWithLifecycle()
    val pageFilter = remember(readerFilter) {
        filterMatrix(readerFilter)?.let { ColorFilter.colorMatrix(ColorMatrix(it)) }
    }
    var controls by remember { mutableStateOf(ReaderControlsState(visible = true, lastInteractionMs = System.currentTimeMillis())) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val showControlsLabel = stringResource(R.string.manga_reader_show_controls)
    fun touch() { controls = controls.touched(System.currentTimeMillis()) }

    // Auto-hide the reader bars after a short idle period.
    LaunchedEffect(Unit) {
        while (true) {
            delay(250)
            controls = controls.tick(System.currentTimeMillis())
        }
    }

    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity, controls.visible) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (controls.visible) controller?.show(WindowInsetsCompat.Type.systemBars()) else controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    // Keep the screen awake while reading, when the user opted in.
    DisposableEffect(activity, keepScreenOn) {
        val window = activity?.window
        if (keepScreenOn) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    // In-reader brightness override, restored to the system value when the reader closes.
    DisposableEffect(activity, brightness) {
        val window = activity?.window
        brightnessValue(brightness)?.let { v ->
            window?.attributes = window.attributes.apply { screenBrightness = v }
        }
        onDispose {
            window?.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val chapter = state.chapter
        val originalPages = state.pages
        when {
            state.error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ErrorState(state.error!!, onRetry = { vm.open(state.requestedId.ifEmpty { chapterId }) })
            }
            chapter == null || originalPages == null -> Column(Modifier.fillMaxSize().padding(top = 64.dp)) {
                repeat(3) {
                    SkeletonBox(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).aspectRatio(1f / 1.4f),
                        shape = RoundedCornerShape(8.dp),
                    )
                }
            }
            originalPages.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ErrorState(UiText(R.string.manga_detail_no_chapters), onRetry = { vm.open(state.requestedId.ifEmpty { chapterId }) })
            }
            else -> key(chapter.id) {
                val label = chapterLabel(chapter)
                val translationAvailable = !isShinigamiId(chapter.id) && !isKomikuId(chapter.id)
                val showingTranslated = translation.pages != null
                val pages = translation.pages ?: originalPages
                val startPage = state.startPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                var firstPageDrawn by remember { mutableStateOf(false) }
                ReportDrawnWhen { firstPageDrawn }
                val onFirstPage = { firstPageDrawn = true; perf.end("reader.firstPage"); Unit }
                val readable = remember(state.chapters) { state.chapters.filter { it.externalUrl == null && it.pages > 0 } }
                val next = nextChapter(readable, chapter.id)
                val previous = previousChapter(readable, chapter.id)
                val screenHeightDp = LocalConfiguration.current.screenHeightDp
                val listState = rememberLazyListState(
                    initialFirstVisibleItemIndex = if (startPage == 0) 0 else startPage + 1,
                    cacheWindow = remember(screenHeightDp) { LazyLayoutCacheWindow(ahead = (screenHeightDp * 1.5f).dp, behind = (screenHeightDp * 0.5f).dp) },
                )
                // One pager item per screen: a spread in dual mode, a single page otherwise.
                val units = remember(pages.size, readerMode.isDual(), dualCoverAlone) {
                    if (readerMode.isDual()) spreads(pages.size, dualCoverAlone) else List(pages.size) { listOf(it) }
                }
                // The end card (pager item >= units.size) counts as the last page, like before.
                val pageOfUnit = { unit: Int -> pageReadAtUnit(unit, units, pages.size) }
                // Mode switches restore to the first page of the spread instead.
                val firstPageOfUnit = { unit: Int -> if (unit >= units.size) (pages.size - 1).coerceAtLeast(0) else units[unit].first() }
                val pagerState = rememberPagerState(initialPage = spreadOfPage(startPage, units)) { units.size + if (next != null) 1 else 0 }
                var openingNext by remember(chapter.id) { mutableStateOf(false) }
                val openNext = {
                    if (!openingNext) {
                        next?.let {
                            openingNext = true
                            vm.open(it.id)
                        }
                    }
                }
                val openNextState = rememberUpdatedState(openNext)
                val endScrollConnection = remember(listState, next?.id) {
                    object : NestedScrollConnection {
                        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                            if (
                                source == NestedScrollSource.UserInput &&
                                available.y < -1f &&
                                !listState.canScrollForward
                            ) openNextState.value()
                            return Offset.Zero
                        }
                    }
                }
                val currentPage by remember(readerMode, pages.size, units) {
                    derivedStateOf {
                        if (readerMode == ReaderMode.WEBTOON) {
                            (listState.firstVisibleItemIndex - 1).coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                        } else pageOfUnit(pagerState.currentPage)
                    }
                }
                var lastPage by remember { mutableIntStateOf(startPage) }
                var modeInitialized by remember { mutableStateOf(false) }
                LaunchedEffect(readerMode, dualCoverAlone) {
                    if (modeInitialized) {
                        if (readerMode == ReaderMode.WEBTOON) listState.scrollToItem(lastPage + 1)
                        else pagerState.scrollToPage(spreadOfPage(lastPage, units))
                    }
                    modeInitialized = true
                    snapshotFlow {
                        if (readerMode == ReaderMode.WEBTOON) {
                            (listState.firstVisibleItemIndex - 1).coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                        } else firstPageOfUnit(pagerState.currentPage)
                    }.drop(1).collect { lastPage = it }
                }
                val latestLabel by rememberUpdatedState(label)
                LaunchedEffect(chapter.id, readerMode) {
                    snapshotFlow { currentPage }.distinctUntilChanged().debounce(1_000).collect { vm.saveProgress(chapter.id, it, pages.size, latestLabel) }
                }
                val readerLoader = remember(ctx) { (ctx.applicationContext as FuwaApp).container.readerImageLoader }
                val preloader = remember(chapter.id, ctx) {
                    val lowRam = (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
                    ReaderPreloader(
                        ahead = preloadAhead(lowRam),
                        enabled = {
                            !(ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode &&
                                (ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).restrictBackgroundStatus !=
                                ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
                        },
                        enqueue = { url -> readerLoader.enqueue(preloadRequest(ctx, url)).let { d -> { d.dispose() } } },
                    )
                }
                DisposableEffect(preloader) { onDispose { preloader.cancelAll() } }
                LaunchedEffect(preloader, pages, readerMode, next?.id) {
                    val scope = this
                    snapshotFlow { currentPage }.distinctUntilChanged().collect { page ->
                        // Webtoon: the lazy list cacheWindow already covers the next pages.
                        if (readerMode == ReaderMode.WEBTOON) preloader.cancelAll() else preloader.update(pages, units.getOrNull(spreadOfPage(page, units))?.last() ?: page)
                        if (next != null && shouldPrefetchNext(page, pages.size, true)) {
                            scope.launch { vm.prefetchNext(next)?.let(preloader::warm) }
                        }
                    }
                }
                val latestPage by rememberUpdatedState(currentPage)
                DisposableEffect(Unit) { onDispose { vm.saveProgress(chapter.id, latestPage, pages.size, latestLabel) } }

                // Auto-translate on chapter open when enabled
                val detailsLoaded = state.detailsLoaded()
                LaunchedEffect(chapter.id, translationAvailable, translationEnabled, detailsLoaded) {
                    if (detailsLoaded && translationAvailable && translationEnabled && !showingTranslated && !translation.running) {
                        vm.translateCurrentChapter()
                    }
                }

                val autoScrollPxPerSecond = with(LocalDensity.current) { 42.dp.toPx() }
                LaunchedEffect(
                    chapter.id,
                    readerMode,
                    autoScrollEnabled,
                    settingsOpen,
                    pickerOpen,
                    translation.running,
                    next?.id,
                ) {
                    if (
                        readerMode == ReaderMode.WEBTOON &&
                        autoScrollEnabled &&
                        !settingsOpen &&
                        !pickerOpen &&
                        !translation.running
                    ) {
                        var previousFrame = withFrameNanos { it }
                        while (currentCoroutineContext().isActive) {
                            val frame = withFrameNanos { it }
                            val seconds = ((frame - previousFrame) / 1_000_000_000f).coerceIn(0f, 0.05f)
                            previousFrame = frame
                            listState.scrollBy(autoScrollPxPerSecond * seconds)
                            if (!listState.canScrollForward) {
                                if (next != null) {
                                    delay(700)
                                    openNext()
                                }
                                break
                            }
                        }
                    }
                }

                LaunchedEffect(chapter.id, readerMode, pagerState.settledPage, pages.size, next?.id) {
                    if (readerMode != ReaderMode.WEBTOON && pagerState.settledPage >= units.size) openNext()
                }

                // Page turn for tap zones and volume keys; at a chapter end it opens the next chapter like a tap does.
                val step: (TapAction) -> Unit = { action ->
                    scope.launch {
                        val forward = action == TapAction.NEXT
                        if (action == TapAction.TOGGLE_CONTROLS) return@launch
                        if (readerMode == ReaderMode.WEBTOON) {
                            if (forward && !listState.canScrollForward) { if (next != null) openNext() }
                            else {
                                val dy = listState.layoutInfo.viewportSize.height * WEBTOON_TAP_SCROLL
                                listState.animateScrollBy(if (forward) dy else -dy)
                            }
                        } else {
                            val target = pagerState.currentPage + if (forward) 1 else -1
                            if (target in 0 until pagerState.pageCount) pagerState.animateScrollToPage(target)
                            else if (forward && next != null) openNext()
                        }
                    }
                }
                val stepState = rememberUpdatedState(step)
                val tapLayoutState = rememberUpdatedState(tapLayout)
                val modeState = rememberUpdatedState(readerMode)
                // Registered only while the option is on and no sheet is open: a non-null handler swallows the volume keys.
                val volumeActive = volumeKeys && !settingsOpen && !pickerOpen
                DisposableEffect(volumeActive) {
                    if (volumeActive) ReaderKeys.handler = { up -> stepState.value(volumeAction(up, modeState.value)) }
                    onDispose { ReaderKeys.handler = null }
                }

                var zoom by remember { mutableStateOf(ZoomState()) }
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoom.scale
                            scaleY = zoom.scale
                            translationX = zoom.offsetX
                            translationY = zoom.offsetY
                        }
                        .pointerInput(Unit) {
                            // Two-finger pinch zooms straight from 1x (no double-tap needed). A single
                            // finger still scrolls the pager/webtoon while at 1x (we don't consume it),
                            // and pans once zoomed. A clean tap toggles controls / advances the page.
                            val touchSlop = viewConfiguration.touchSlop
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val startPos = down.position
                                var moved = false
                                var multiTouch = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.size >= 2) {
                                        multiTouch = true
                                        moved = true
                                        val zoomChange = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        val centroid = event.calculateCentroid(useCurrent = true)
                                        if (centroid != Offset.Unspecified && (zoomChange != 1f || pan != Offset.Zero)) {
                                            zoom = applyPinch(zoom, zoomChange, pan.x, pan.y, centroid.x, centroid.y, size.width.toFloat(), size.height.toFloat())
                                        }
                                        event.changes.forEach { it.consume() }
                                    } else if (pressed.size == 1) {
                                        val change = pressed.first()
                                        if ((change.position - startPos).getDistance() > touchSlop) moved = true
                                        if (zoom.scale > READER_MIN_ZOOM) {
                                            val pan = event.calculatePan()
                                            if (pan != Offset.Zero) {
                                                zoom = applyPan(zoom, pan.x, pan.y, size.width.toFloat(), size.height.toFloat())
                                                change.consume()
                                            }
                                        }
                                    }
                                    if (event.changes.all { !it.pressed }) break
                                }
                                val zone = tapAction(startPos.x, size.width.toFloat(), tapLayoutState.value, modeState.value)
                                if (!moved && !multiTouch && zone != TapAction.TOGGLE_CONTROLS && zoom.scale <= READER_MIN_ZOOM) {
                                    stepState.value(zone)
                                } else if (!moved && !multiTouch) {
                                    // When tap zones are OFF, a tap always toggles the HUD instead of unexpectedly jumping chapters.
                                    if (tapLayoutState.value == TapLayout.OFF) {
                                        controls = controls.toggled(System.currentTimeMillis())
                                    } else if (readerMode == ReaderMode.WEBTOON) {
                                        if (next != null && !listState.canScrollForward) openNext()
                                        else controls = controls.toggled(System.currentTimeMillis())
                                    } else {
                                        if (shouldAdvanceReaderOnTap(currentPage, pages.size, next != null)) openNext()
                                        else controls = controls.toggled(System.currentTimeMillis())
                                    }
                                }
                            }
                        }
                        .semantics {
                            customActions = listOf(
                                CustomAccessibilityAction(showControlsLabel) {
                                    controls = controls.shown(System.currentTimeMillis())
                                    true
                                },
                            )
                        },
                ) {
                    if (readerMode == ReaderMode.WEBTOON) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize().nestedScroll(endScrollConnection),
                        ) {
                            item(key = "credit-top") { Credit(chapter, Modifier.statusBarsPadding().padding(top = 56.dp, bottom = 8.dp)) }
                            itemsIndexed(pages, key = { i, _ -> "${chapter.id}-$i" }) { i, url ->
                                Page(url = url, index = i, generation = state.generation, onDrawn = { if (i == startPage) onFirstPage() }, onFailed = vm::refreshPages, colorFilter = pageFilter)
                            }
                            item(key = "end") { EndCard(label, chapter, next, onNext = openNext) }
                        }
                    } else {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            reverseLayout = readerMode.isRtl(),
                            modifier = Modifier.fillMaxSize(),
                            key = { "${chapter.id}-$it" },
                        ) { page ->
                            if (page >= units.size) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    EndCard(label, chapter, next, onNext = openNext)
                                }
                            } else if (readerMode.isDual()) {
                                // Each side takes half the width and fits whole; a lone page stays centred at the same size.
                                val spread = units[page]
                                Row(Modifier.fillMaxSize()) {
                                    if (spread.size == 1) Spacer(Modifier.weight(0.5f))
                                    spreadOrder(readerMode.isRtl(), spread).forEach { i ->
                                        Box(Modifier.weight(1f).fillMaxHeight()) {
                                            ReaderPage(url = pages[i], index = i, generation = state.generation, onDrawn = { if (i == startPage) onFirstPage() }, onFailed = vm::refreshPages, colorFilter = pageFilter)
                                        }
                                    }
                                    if (spread.size == 1) Spacer(Modifier.weight(0.5f))
                                }
                            } else {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    ReaderPage(url = pages[page], index = page, generation = state.generation, onDrawn = { if (page == startPage) onFirstPage() }, onFailed = vm::refreshPages, colorFilter = pageFilter)
                                }
                            }
                        }
                    }
                }

                // Compact progress banner: reading can continue while completed pages appear in place.
                AnimatedVisibility(
                    visible = translation.running && (controls.visible || translation.done == 0),
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    val percent = if (translation.total > 0) {
                        (translation.done * 100 / translation.total.coerceAtLeast(1)).coerceIn(0, 100)
                    } else 0
                    Column(
                        Modifier.statusBarsPadding().padding(top = 58.dp)
                            .fillMaxWidth(0.9f).clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.86f)).padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(stringResource(R.string.manga_reader_translating_chapter), color = Color.White, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(6.dp))
                        if (translation.total > 0) {
                            FuwaLinearProgress(
                                progress = { (translation.done.toFloat() / translation.total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(
                                stringResource(
                                    R.string.manga_reader_translate_ready_progress,
                                    translation.done,
                                    translation.total,
                                    percent,
                                ),
                                color = Color.White.copy(alpha = 0.9f),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        } else {
                            FuwaLinearProgress(Modifier.fillMaxWidth())
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            stringResource(
                                if (translation.done > 0) R.string.manga_reader_translate_live_hint
                                else R.string.manga_reader_translate_preparing_detail,
                            ),
                            color = Color.White.copy(alpha = 0.68f),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                if (translation.error != null) {
                    val partialFailure = translation.done > 0
                    val errorPosition = if (partialFailure) {
                        Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 80.dp)
                    } else {
                        Modifier.align(Alignment.Center)
                    }
                    Column(
                        errorPosition.fillMaxWidth(if (partialFailure) 0.9f else 0.85f).clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.85f)).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(translation.error!!.text(), color = Color.White, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(8.dp))
                        Row {
                            TextButton(onClick = { vm.translateCurrentChapter() }) { Text(stringResource(R.string.manga_reader_translate_retry), color = Color.White) }
                            TextButton(onClick = { vm.showOriginal() }) { Text(stringResource(R.string.manga_reader_show_original), color = Color.White.copy(alpha = 0.8f)) }
                        }
                    }
                }

                AnimatedVisibility(controls.visible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
                    val translationSuffix = when {
                        translation.running && translation.total > 0 -> " · ID ${translation.done}/${translation.total}"
                        showingTranslated -> " · ID"
                        else -> ""
                    }
                    ReaderInfoPill(
                        title = state.manga?.title.orEmpty(),
                        chapterInfo = label + translationSuffix + " · " + stringResource(R.string.manga_reader_page, currentPage + 1, pages.size),
                        onBack = { touch(); onBack() },
                        onPick = { touch(); pickerOpen = true },
                        translateTint = if (translationAvailable) (if (showingTranslated) Color(0xFFFFB0C9) else Color.White) else null,
                        translateEnabled = !translation.running,
                        onTranslate = { touch(); if (showingTranslated) vm.showOriginal() else vm.translateCurrentChapter() },
                        modifier = Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                if (pickerOpen) ChapterPicker(readable, chapter.id, onPick = { pickerOpen = false; if (it != chapter.id) vm.open(it) }, onDismiss = { pickerOpen = false })
                AnimatedVisibility(controls.visible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
                    ReaderToolbar(
                        page = currentPage,
                        pageCount = pages.size,
                        reversed = sliderReversed(readerMode),
                        hasPrev = previous != null,
                        hasNext = next != null,
                        onPage = { page -> scope.launch { if (readerMode == ReaderMode.WEBTOON) listState.scrollToItem(page + 1) else pagerState.scrollToPage(spreadOfPage(page, units)) } },
                        onInteract = ::touch,
                        onPrev = { touch(); previous?.let { vm.open(it.id) } },
                        onNext = { touch(); next?.let { vm.open(it.id) } },
                        onSettings = { touch(); settingsOpen = true },
                        modifier = Modifier.navigationBarsPadding().padding(bottom = 16.dp),
                    )
                }
                if (settingsOpen) ReaderSettingsSheet(
                    selected = storedMode, onSelect = vm::setReaderMode,
                    dualAvailable = dualAvailable, dualCoverAlone = dualCoverAlone, onDualCoverAloneChange = vm::setDualCoverAlone,
                    autoScrollEnabled = autoScrollEnabled,
                    onAutoScrollChange = vm::setAutoScrollEnabled,
                    keepScreenOn = keepScreenOn,
                    onKeepScreenOnChange = vm::setKeepScreenOn,
                    tapLayout = tapLayout, onTapLayoutChange = vm::setTapLayout,
                    volumeKeys = volumeKeys, onVolumeKeysChange = vm::setVolumeKeys,
                    brightness = brightness, onBrightnessChange = vm::setBrightness,
                    filter = readerFilter, onFilterChange = vm::setReaderFilter,
                    translationAvailable = translationAvailable, translationEnabled = translationEnabled,
                    showingTranslated = showingTranslated,
                    translationRunning = translation.running,
                    onTranslate = { vm.translateCurrentChapter() }, onShowOriginal = { vm.showOriginal() },
                    onTranslationPrefChange = vm::setTranslationEnabled,
                    onDismiss = { settingsOpen = false },
                )
            }
        }
        if (state.error != null || state.chapter == null || state.pages.isNullOrEmpty()) {
            IconButton(onClick = onBack, modifier = Modifier.statusBarsPadding().padding(4.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back), tint = Color.White)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChapterPicker(chapters: List<MangaChapter>, currentId: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val at = chapters.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (at - 3).coerceAtLeast(0))
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.manga_reader_pick), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        LazyColumn(state = listState, modifier = Modifier.navigationBarsPadding()) {
            items(chapters.distinctBy { it.id }, key = { it.id }) { c ->
                val current = c.id == currentId
                Row(Modifier.fillMaxWidth().clickable { onPick(c.id) }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        listOfNotNull(chapterLabel(c), c.title?.takeIf { it.isNotBlank() && c.number != null }).joinToString(" · "),
                        style = MaterialTheme.typography.bodyLarge, fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                        color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    if (current) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun Credit(chapter: MangaChapter, modifier: Modifier = Modifier) {
    val sourceRes = readerLabelRes(chapter.id)
    Text(
        when {
            sourceRes != null -> stringResource(sourceRes)
            chapter.group != null -> stringResource(R.string.manga_reader_scanlation, chapter.group)
            else -> chapter.group ?: stringResource(R.string.manga_reader_source_mangapark)
        },
        color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelMedium,
        textAlign = TextAlign.Center, modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )
}

@Composable
private fun Page(url: String, index: Int, generation: Int, onDrawn: () -> Unit, onFailed: () -> Unit, colorFilter: ColorFilter? = null) {
    val ctx = LocalContext.current
    val loader = remember(ctx) { (ctx.applicationContext as FuwaApp).container.readerImageLoader }
    val candidates = remember(url) { mangaPageCandidates(url).ifEmpty { listOf(url) } }
    var candidateIndex by remember(url, generation) { mutableIntStateOf(0) }
    val requestIndex = candidateIndex
    var status by remember(url, generation) { mutableStateOf<AsyncImagePainter.State?>(null) }
    val description = stringResource(R.string.manga_reader_page_cd, index + 1)
    Box(
        Modifier.fillMaxWidth().then(if (status is AsyncImagePainter.State.Success) Modifier else Modifier.aspectRatio(1f / 1.4f)),
        contentAlignment = Alignment.Center,
    ) {
        key(generation, requestIndex) {
            AsyncImage(
                model = readerImageRequest(ctx, candidates[requestIndex]), imageLoader = loader, contentDescription = description, contentScale = ContentScale.FillWidth, colorFilter = colorFilter,
                onState = { next ->
                    if (next is AsyncImagePainter.State.Error && requestIndex < candidates.lastIndex) { status = null; candidateIndex = requestIndex + 1 }
                    else status = next
                    if (next is AsyncImagePainter.State.Success) onDrawn()
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        when (status) {
            is AsyncImagePainter.State.Error -> TextButton(onClick = onFailed, modifier = Modifier.semantics { contentDescription = description }) {
                Icon(Icons.Rounded.Refresh, null, tint = Color.White)
                Text(stringResource(R.string.manga_reader_reload), color = Color.White, modifier = Modifier.padding(start = 6.dp))
            }
            is AsyncImagePainter.State.Success -> Unit
            else -> SkeletonBox(Modifier.fillMaxWidth().aspectRatio(1f / 1.4f), shape = RoundedCornerShape(4.dp))
        }
    }
}

@Composable
private fun ReaderPage(url: String, index: Int, generation: Int, onDrawn: () -> Unit, onFailed: () -> Unit, colorFilter: ColorFilter? = null) {
    val ctx = LocalContext.current
    val loader = remember(ctx) { (ctx.applicationContext as FuwaApp).container.readerImageLoader }
    val candidates = remember(url) { mangaPageCandidates(url).ifEmpty { listOf(url) } }
    var candidateIndex by remember(url, generation) { mutableIntStateOf(0) }
    val requestIndex = candidateIndex
    var status by remember(url, generation) { mutableStateOf<AsyncImagePainter.State?>(null) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        key(generation, requestIndex) {
            AsyncImage(
                model = readerImageRequest(ctx, candidates[requestIndex]), imageLoader = loader, contentDescription = stringResource(R.string.manga_reader_page_cd, index + 1),
                contentScale = ContentScale.Fit, colorFilter = colorFilter,
                onState = { next ->
                    if (next is AsyncImagePainter.State.Error && requestIndex < candidates.lastIndex) { status = null; candidateIndex = requestIndex + 1 }
                    else status = next
                    if (next is AsyncImagePainter.State.Success) onDrawn()
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        when (status) {
            is AsyncImagePainter.State.Error -> TextButton(onClick = onFailed) { Text(stringResource(R.string.manga_reader_reload), color = Color.White) }
            is AsyncImagePainter.State.Success -> Unit
            else -> SkeletonBox(Modifier.fillMaxWidth(0.85f).aspectRatio(1f / 1.4f), shape = RoundedCornerShape(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderSettingsSheet(
    selected: ReaderMode, onSelect: (ReaderMode) -> Unit,
    dualAvailable: Boolean, dualCoverAlone: Boolean, onDualCoverAloneChange: (Boolean) -> Unit,
    autoScrollEnabled: Boolean, onAutoScrollChange: (Boolean) -> Unit,
    keepScreenOn: Boolean, onKeepScreenOnChange: (Boolean) -> Unit,
    tapLayout: TapLayout, onTapLayoutChange: (TapLayout) -> Unit,
    volumeKeys: Boolean, onVolumeKeysChange: (Boolean) -> Unit,
    brightness: Int, onBrightnessChange: (Int) -> Unit,
    filter: ReaderFilter, onFilterChange: (ReaderFilter) -> Unit,
    translationAvailable: Boolean, translationEnabled: Boolean, showingTranslated: Boolean,
    translationRunning: Boolean,
    onTranslate: () -> Unit, onShowOriginal: () -> Unit, onTranslationPrefChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
      Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
        Text(stringResource(R.string.ux_reader_mode), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(20.dp))
        ReaderMode.entries.filter { !it.isDual() || dualAvailable || it == selected }.forEach { mode ->
            val label = when (mode) {
                ReaderMode.WEBTOON -> R.string.ux_reader_webtoon
                ReaderMode.SINGLE_PAGE -> R.string.ux_reader_single
                ReaderMode.RIGHT_TO_LEFT -> R.string.ux_reader_rtl
                ReaderMode.DUAL_PAGE -> R.string.ux_reader_dual
                ReaderMode.DUAL_PAGE_RTL -> R.string.ux_reader_dual_rtl
            }
            Row(Modifier.fillMaxWidth().clickable { onSelect(mode); onDismiss() }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(label), modifier = Modifier.weight(1f))
                if (mode == selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        if (dualAvailable) Row(
            Modifier.fillMaxWidth().clickable { onDualCoverAloneChange(!dualCoverAlone) }.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.ux_reader_dual_cover), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = dualCoverAlone, onCheckedChange = onDualCoverAloneChange)
        }
        HorizontalDivider(Modifier.padding(horizontal = 20.dp))
        val autoScrollAvailable = selected == ReaderMode.WEBTOON
        Row(
            Modifier.fillMaxWidth().clickable(enabled = autoScrollAvailable) { onAutoScrollChange(!autoScrollEnabled) }
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.manga_reader_auto_scroll),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (autoScrollAvailable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.manga_reader_auto_scroll_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = autoScrollEnabled && autoScrollAvailable,
                onCheckedChange = onAutoScrollChange,
                enabled = autoScrollAvailable,
            )
        }
        Row(
            Modifier.fillMaxWidth().clickable { onKeepScreenOnChange(!keepScreenOn) }
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.manga_settings_keep_screen_on), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(R.string.manga_settings_keep_screen_on_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = keepScreenOn, onCheckedChange = onKeepScreenOnChange)
        }
        Text(stringResource(R.string.manga_reader_tap_zones), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        ChipRow(
            TapLayout.entries, tapLayout, onTapLayoutChange,
            { stringResource(when (it) { TapLayout.OFF -> R.string.manga_reader_tap_off; TapLayout.EDGES -> R.string.manga_reader_tap_edges; TapLayout.THIRDS -> R.string.manga_reader_tap_half }) },
        )
        Row(
            Modifier.fillMaxWidth().clickable { onVolumeKeysChange(!volumeKeys) }.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.manga_reader_volume_keys), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = volumeKeys, onCheckedChange = onVolumeKeysChange)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.manga_reader_brightness), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.manga_reader_brightness_system), style = MaterialTheme.typography.bodySmall)
            Switch(checked = brightness == 0, onCheckedChange = { onBrightnessChange(if (it) 0 else 50) }, modifier = Modifier.padding(start = 8.dp))
        }
        Slider(
            value = brightness.coerceAtLeast(1).toFloat(), onValueChange = { onBrightnessChange(it.toInt()) },
            valueRange = 1f..100f, enabled = brightness != 0,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Text(stringResource(R.string.manga_reader_filter), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        ChipRow(
            ReaderFilter.entries, filter, onFilterChange,
            { stringResource(when (it) { ReaderFilter.NONE -> R.string.manga_reader_filter_none; ReaderFilter.SEPIA -> R.string.manga_reader_filter_sepia; ReaderFilter.NIGHT -> R.string.manga_reader_filter_night; ReaderFilter.GRAYSCALE -> R.string.manga_reader_filter_gray }) },
        )
        if (translationAvailable) {
            HorizontalDivider(Modifier.padding(horizontal = 20.dp))
            Text(stringResource(R.string.manga_reader_translate_settings), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            Row(
                Modifier.fillMaxWidth().clickable(enabled = !translationRunning) {
                    if (showingTranslated) onShowOriginal() else onTranslate()
                }.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(if (showingTranslated) R.string.manga_reader_show_original else R.string.manga_reader_translate_chapter),
                    color = if (translationRunning) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.Rounded.Translate,
                    null,
                    tint = when {
                        translationRunning -> MaterialTheme.colorScheme.onSurfaceVariant
                        showingTranslated -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.manga_reader_translate_auto), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.manga_reader_translate_auto_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = translationEnabled, onCheckedChange = onTranslationPrefChange)
            }
        }
      }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ChipRow(options: List<T>, selected: T, onSelect: (T) -> Unit, label: @Composable (T) -> String) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) }) }
    }
}

@Composable
private fun EndCard(label: String, chapter: MangaChapter, next: MangaChapter?, onNext: () -> Unit) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.manga_reader_end, label), color = Color.White, style = MaterialTheme.typography.titleMedium)
        Credit(chapter)
        if (next != null) {
            Button(onClick = onNext) { Text(stringResource(R.string.manga_reader_next)) }
            Text(
                stringResource(R.string.manga_reader_continue_hint),
                color = Color.White.copy(alpha = 0.65f),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }
        else Text(stringResource(R.string.manga_reader_last), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
    }
}
