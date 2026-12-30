package com.fuwanime.data.notify

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fuwanime.FuwaApp
import com.fuwanime.MainActivity
import com.fuwanime.R
import com.fuwanime.util.localizedContext
import kotlinx.coroutines.flow.first
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * One daily digest instead of a ping per title.
 *
 * The per-title workers are accurate but noisy: a user following eight shows gets eight
 * notifications in a morning and turns the channel off. This worker collects the same facts into
 * a single notification ("3 episode baru, 2 chapter manga") once a day, and only when something
 * actually happened.
 *
 * It reads the update rows the other workers already record, so it never touches the network.
 */
class DailyDigestWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as FuwaApp).container
        val settings = container.settingsStore.settings.first()
        if (!settings.notifyDailyDigest) return Result.success()

        val notifier = DailyDigestNotifier(applicationContext)
        if (!notifier.canPost()) return Result.success()

        val since = container.settingsStore.digestSince()
        val updates = runCatching {
            container.libraryRepository.updatesSince(since).filter { it.mediaType == "ANIME" || it.mediaType == "MANGA" }
        }.getOrDefault(emptyList())

        // Nothing new since the last digest: stay silent rather than post an empty "no news" ping.
        if (updates.isEmpty()) return Result.success()

        val anime = updates.count { it.mediaType == "ANIME" }
        val manga = updates.count { it.mediaType == "MANGA" }
        notifier.post(anime, manga, updates.take(6).map { it.title })

        container.settingsStore.setDigestSince(System.currentTimeMillis())
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "daily_digest"

        /**
         * Schedules one run per day, late afternoon so the digest lands after most releases.
         * Re-scheduling with UPDATE keeps a single worker when the user toggles the setting.
         */
        fun schedule(context: Context) {
            val now = Calendar.getInstance()
            val target = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 17)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                if (before(now)) add(Calendar.DAY_OF_YEAR, 1)
            }
            val delay = target.timeInMillis - now.timeInMillis
            val request = PeriodicWorkRequestBuilder<DailyDigestWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        /** Cancels the digest when the user turns it off. */
        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}

/** Posts the single digest notification on its own channel, so it can be muted separately. */
class DailyDigestNotifier(private val context: Context) {

    private val res get() = localizedContext(context).resources
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    /** False without notification permission, or when the user muted this channel. */
    fun canPost(): Boolean = ensureChannel(
        context,
        manager,
        CHANNEL_ID,
        res.getString(R.string.system_channel_digest_name),
        res.getString(R.string.system_channel_digest_desc),
    )

    fun post(anime: Int, manga: Int, titles: List<String>) {
        if (!canPost()) return
        val contentIntent = PendingIntent.getActivity(
            context,
            DIGEST_ID,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = digestTitle(res, anime, manga)
        val style = NotificationCompat.InboxStyle().also { inbox -> titles.forEach { inbox.addLine(it) } }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fuwa)
            .setContentTitle(title)
            .setContentText(titles.joinToString(", "))
            .setStyle(style)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
        manager.notify(DIGEST_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "daily_digest"
        const val DIGEST_ID = 0xD16E
    }
}

/** "3 episode dan 2 chapter baru", dropping the zero side. */
fun digestTitle(res: android.content.res.Resources, anime: Int, manga: Int): String = when {
    anime > 0 && manga > 0 -> res.getString(R.string.system_digest_both, anime, manga)
    anime > 0 -> res.getQuantityString(R.plurals.system_digest_anime, anime, anime)
    else -> res.getQuantityString(R.plurals.system_digest_manga, manga, manga)
}
