package com.fuwanime.data.notify

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fuwanime.FuwaApp
import com.fuwanime.R
import com.fuwanime.data.local.CollectionStatus
import com.fuwanime.data.local.LibraryUpdateEntity
import com.fuwanime.data.local.TitleNotifyMode
import com.fuwanime.data.manga.MangaChapter
import com.fuwanime.data.manga.sourceRank
import com.fuwanime.util.localizedContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/** The number of a chapter ("12.5", "Chapter 3"), or null when it carries none. */
fun chapterNumber(c: MangaChapter): Double? = c.number?.let { it.toDoubleOrNull() ?: episodeNumber(it) }

/** Up to [limit] items with a [key] above [baseline], newest ones kept, in ascending order. A null baseline only seeds. */
fun <T> newestAbove(items: List<T>, baseline: Double?, limit: Int, key: (T) -> Double): List<T> =
    if (baseline == null) emptyList()
    else items.filter { isNewerRelease(key(it), baseline) }.sortedBy(key).takeLast(limit.coerceAtLeast(1))

/** Chapters newer than [baseline], one per number (the best-ranked source wins), ascending. */
fun newChaptersSince(chapters: List<MangaChapter>, baseline: Double?): List<MangaChapter> =
    chapters.filter { chapterNumber(it) != null }
        .groupBy { chapterNumber(it) }.values.map { g -> g.minBy { sourceRank(it.id) } }
        .let { newestAbove(it, baseline, Int.MAX_VALUE) { c -> chapterNumber(c)!! } }

/** The stored baseline after a check: never lowered, so a source dropping out cannot re-fire a notification. */
fun nextBaseline(old: Double?, newest: Double): Double = maxOf(old ?: newest, newest)

/** Auto-downloads always wait for an unmetered network; manual ones follow the global switch. */
fun autoDownloadNetwork(isAuto: Boolean, globalWifiOnly: Boolean): NetworkType =
    if (isAuto || globalWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED

/** The [cap] titles checked longest ago (never-checked first), so a big library is swept in rotation. */
fun rotateCandidates(ids: List<String>, checkedAt: Map<String, Long>, cap: Int): List<String> =
    ids.sortedBy { checkedAt[it] ?: 0L }.take(cap)

/**
 * Checks the user's ongoing manga favourites for new chapters every few hours: capped, serial and spaced so
 * the sources are not hammered. The first check per title only records a baseline. New chapters always land
 * in the Updates feed; the title may also notify and, when it opted in, queue the newest chapters (Wi-Fi only).
 */
class MangaUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as FuwaApp).container
        val settings = container.settingsStore.settings.first()
        val store = container.settingsStore
        val favorites = container.mangaLibrary.favorites.first()
            .filter { it.collectionStatus != CollectionStatus.COMPLETED.name && it.collectionStatus != CollectionStatus.DROPPED.name }
        val titles = favorites.associateBy { it.mangaId }
        val checked = titles.keys.associateWith { store.mangaCheckedAt(it) }
        val notifier = MangaNotifier(applicationContext)
        val res = localizedContext(applicationContext).resources
        val notified = ArrayList<String>()

        for ((i, id) in rotateCandidates(titles.keys.toList(), checked, MAX_TITLES).withIndex()) {
            val fav = titles.getValue(id)
            val preference = container.libraryRepository.titlePreferenceValue("MANGA", id)
            val mode = TitleNotifyMode.entries.firstOrNull { it.name == preference?.notifyMode } ?: TitleNotifyMode.DEFAULT
            val notify = when (mode) {
                TitleNotifyMode.DEFAULT -> settings.notifyNewChapters
                TitleNotifyMode.ALL -> true
                TitleNotifyMode.OFF, TitleNotifyMode.FINAL_ONLY -> false
            }
            val autoDownload = preference?.autoDownload == true
            if (i > 0) delay(SPACING_MS)
            runCatching {
                val chapters = withTimeoutOrNull(TITLE_TIMEOUT_MS) { container.mangaRepository.chapters(id, fresh = true) }
                    ?: return@runCatching
                store.setMangaCheckedAt(id, System.currentTimeMillis())
                val newest = chapters.mapNotNull(::chapterNumber).maxOrNull() ?: return@runCatching
                val baseline = store.mangaBaseline(id)
                val fresh = newChaptersSince(chapters, baseline)
                val last = fresh.lastOrNull()
                if (last == null) { store.setMangaBaseline(id, nextBaseline(baseline, newest)); return@runCatching }
                val now = System.currentTimeMillis()
                container.libraryRepository.recordUpdates(
                    fresh.map { c ->
                        val n = chapterNumber(c)!!
                        LibraryUpdateEntity("MANGA:${c.id}", "MANGA", id, fav.title, fav.coverUrl.orEmpty(), episodeLabelText(n), n, now, false)
                    },
                )
                if (notify) {
                    notifier.notifyNewChapter(id, fav.title, last.id, episodeLabelText(chapterNumber(last)!!))
                    notified += fav.title
                }
                if (autoDownload) {
                    val pick = fresh.takeLast((preference?.autoDownloadLimit ?: 3).coerceAtLeast(1))
                    val manga = container.mangaRepository.detail(id)
                    container.mangaDownloads.enqueue(
                        manga, pick,
                        label = { c -> c.number?.let { res.getString(R.string.manga_chapter_number, it) } ?: c.title.orEmpty() },
                        auto = true,
                    )
                }
                // Last, so a failed notify or enqueue retries the chapter on the next run.
                store.setMangaBaseline(id, nextBaseline(baseline, newest))
            }
        }
        if (notified.size >= 2) notifier.postSummary(notified)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "manga_update_check"
        private const val MAX_TITLES = 20
        private const val SPACING_MS = 1_500L
        private const val TITLE_TIMEOUT_MS = 20_000L

        private fun constraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build()

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<MangaUpdateWorker>(3, TimeUnit.HOURS)
                .setConstraints(constraints())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        /** Runs a check immediately from the notification settings screen. */
        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<MangaUpdateWorker>().setConstraints(constraints()).build()
            WorkManager.getInstance(context).enqueueUniqueWork("${WORK_NAME}_now", ExistingWorkPolicy.KEEP, request)
        }
    }
}
