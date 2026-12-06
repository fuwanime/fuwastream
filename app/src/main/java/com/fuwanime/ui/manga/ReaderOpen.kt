package com.fuwanime.ui.manga

import com.fuwanime.data.manga.Manga
import com.fuwanime.data.manga.MangaChapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

internal sealed interface ReaderLoad {
    /** Pages are known; [manga] and [chapters] are whatever was already at hand (placeholder or empty). */
    data class PagesReady(
        val manga: Manga?,
        val chapters: List<MangaChapter>,
        val chapter: MangaChapter,
        val pages: List<String>,
        val startPage: Int,
    ) : ReaderLoad

    data class DetailsReady(val manga: Manga, val chapters: List<MangaChapter>, val chapter: MangaChapter) : ReaderLoad

    data class Failed(val error: Throwable) : ReaderLoad
}

/** Saved reading position for the chapter plus a placeholder manga built from the history row. */
internal data class ReaderSaved(val label: String?, val page: Int?, val manga: Manga?)

internal fun ReaderState.acceptFor(id: String) = requestedId == id

/**
 * Emits [ReaderLoad.PagesReady] as soon as [loadPages] returns, then [ReaderLoad.DetailsReady] once the
 * slow detail + source merge ends. Both start at once, so total work is unchanged.
 */
internal fun readerLoad(
    chapterId: String,
    knownManga: Manga?,
    knownChapters: List<MangaChapter>,
    saved: suspend () -> ReaderSaved?,
    loadPages: suspend () -> List<String>,
    loadDetails: suspend () -> Pair<Manga, List<MangaChapter>>,
    offline: suspend () -> Pair<Manga, List<MangaChapter>>?,
): Flow<ReaderLoad> = flow {
    coroutineScope {
        val details = async {
            try {
                loadDetails()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Failing details never blocks reading; fall back to downloaded chapters if there are any.
                runCatching { offline() }.getOrNull()
            }
        }
        val pages = try {
            loadPages()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(ReaderLoad.Failed(e))
            return@coroutineScope
        }
        val s = saved()
        emit(
            ReaderLoad.PagesReady(
                manga = knownManga ?: s?.manga,
                chapters = knownChapters,
                chapter = readerChapter(knownChapters, chapterId, s?.label),
                pages = pages,
                startPage = readerStartIndex(s?.page, pages.size),
            ),
        )
        details.await()?.let { (manga, chapters) ->
            emit(ReaderLoad.DetailsReady(manga, chapters, readerChapter(chapters, chapterId, s?.label)))
        }
    }
}
