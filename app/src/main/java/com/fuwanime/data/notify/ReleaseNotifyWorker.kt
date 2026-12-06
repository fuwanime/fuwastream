package com.fuwanime.data.notify

import android.content.Context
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
import com.fuwanime.data.local.AppSettings
import com.fuwanime.data.local.TitleNotifyMode
import com.fuwanime.util.localizedContext
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Periodically posts notifications for new episodes of any **ongoing** anime, not only the user's
 * favourites. Manga chapters are checked by [MangaUpdateWorker]. The first run per title only records a baseline, so
 * turning the feature on never greets the user with a burst of stale "new" pings.
 *
 * Favourited, ongoing anime are skipped here: [EpisodeNotifyWorker] already notifies them and writes
 * the Library badge baselines, so handling them in both places would double-notify.
 */
class ReleaseNotifyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as FuwaApp).container
        val settings = container.settingsStore.settings.first()
        // A per-title ALL override must keep working while the global switch is off.
        val preferences = runCatching { container.libraryRepository.titlePreferences().first() }.getOrDefault(emptyList())
        val animeOverride = preferences.any { it.mediaType == "ANIME" && it.notifyMode == TitleNotifyMode.ALL.name }
        val animePass = settings.notifyOngoingAnime || animeOverride
        if (!animePass) return Result.success()

        runCatching { notifyAnimeReleases(settings) }
        return Result.success()
    }

    private suspend fun notifyAnimeReleases(settings: AppSettings) {
        val container = (applicationContext as FuwaApp).container
        val favorites = container.libraryRepository.allFavorites().mapTo(HashSet()) { it.animeId }
        val releases = container.animeRepository.latestReleases(limit = ANIME_FEED).getOrNull().orEmpty()
        val res = localizedContext(applicationContext).resources
        val notifier = EpisodeNotifier(applicationContext)
        val notified = ArrayList<String>()

        for (release in releases) {
            val anime = release.anime
            if (anime.id in favorites) continue
            // The feed implies "recently aired"; only drop it when the API explicitly says it is finished.
            if (anime.status.isNotBlank() && !anime.status.equals("ONGOING", true)) continue
            val mode = titleNotifyMode(container, "ANIME", anime.id)
            val notify = when (mode) {
                TitleNotifyMode.DEFAULT -> settings.notifyOngoingAnime
                TitleNotifyMode.ALL -> true
                TitleNotifyMode.OFF, TitleNotifyMode.FINAL_ONLY -> false
            }
            if (!notify) continue
            val number = episodeNumber(release.episodeLabel) ?: continue

            val baseline = container.settingsStore.releaseBaseline(anime.id)
            container.settingsStore.setReleaseBaseline(anime.id, number)
            if (isNewerRelease(number, baseline)) {
                notifier.notifyAnime(
                    animeId = anime.id,
                    title = anime.title,
                    poster = anime.poster,
                    cover = anime.cover,
                    text = res.getString(R.string.system_new_episode_text, episodeLabelText(number)),
                )
                notified += anime.title
            }
        }
        if (notified.size >= 2) notifier.postSummary(notified)
    }

    private suspend fun titleNotifyMode(container: com.fuwanime.AppContainer, mediaType: String, id: String): TitleNotifyMode =
        container.libraryRepository.titlePreferenceValue(mediaType, id)?.notifyMode
            ?.let { raw -> TitleNotifyMode.entries.firstOrNull { it.name == raw } }
            ?: TitleNotifyMode.DEFAULT

    companion object {
        private const val WORK_NAME = "release_check"

        /** How many feed entries to scan per run; anime updates are a few dozen a day. */
        private const val ANIME_FEED = 50

        /** Schedules a frequent sweep (every 15 min, WorkManager minimum) for near-real-time release checks. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ReleaseNotifyWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        /** Runs a check immediately from the notification settings screen. */
        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<ReleaseNotifyWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "${WORK_NAME}_now",
                ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }
}
