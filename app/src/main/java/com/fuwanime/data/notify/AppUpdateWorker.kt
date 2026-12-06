package com.fuwanime.data.notify

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import androidx.work.WorkerParameters
import com.fuwanime.BuildConfig
import com.fuwanime.FuwaApp
import com.fuwanime.MainActivity
import com.fuwanime.R
import com.fuwanime.data.isNewerRelease
import com.fuwanime.util.localizedContext
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Checks GitHub Releases for a newer app version and posts a system notification.
 * Runs periodically in the background and can be triggered when the app opens, so
 * users get an "announcement" without a real-time push server.
 *
 * The first time a tag is seen it is notified once (if newer than the installed
 * build), unless the user already dismissed that update banner.
 */
class AppUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as FuwaApp).container
        val settings = container.settingsStore.settings.first()
        if (!settings.notifyAppUpdates) return Result.success()

        val release = container.updateRepository.latest(force = inputData.getBoolean(KEY_FORCE, false)) ?: return Result.success()
        val currentTag = currentTag()
        if (!isNewerRelease(release.tagName, currentTag)) return Result.success()

        val dismissed = container.settingsStore.dismissedUpdateTag()
        val notified = container.settingsStore.updateNotifiedTag()
        if (release.tagName == dismissed || release.tagName == notified) return Result.success()

        val title = release.name?.takeIf { it.isNotBlank() } ?: "FuwaStream ${release.tagName.removePrefix("v")}"
        val posted = AppUpdateNotifier(applicationContext).notifyUpdate(
            tag = release.tagName,
            title = title,
        )
        if (posted) container.settingsStore.setUpdateNotifiedTag(release.tagName)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "app_update_check"

        fun schedule(context: Context) {
            if (!BuildConfig.UPDATER) return
            val request = PeriodicWorkRequestBuilder<AppUpdateWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        private const val KEY_FORCE = "force"

        /** [force] skips the hourly throttle (Settings "check now") and replaces a queued run. */
        fun runNow(context: Context, force: Boolean = false) {
            if (!BuildConfig.UPDATER) return
            val request = OneTimeWorkRequestBuilder<AppUpdateWorker>()
                .setInputData(workDataOf(KEY_FORCE to force))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "${WORK_NAME}_now",
                if (force) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request,
            )
        }

        /** Release tag produced by this install, e.g. "build-8" or "v2.1.7". */
        fun currentTag(): String {
            val versionName = BuildConfig.VERSION_NAME
            return if (versionName.contains("build.")) {
                "build-" + versionName.substringAfterLast('.')
            } else {
                "v$versionName"
            }
        }
    }
}

/** Posts "app update available" notifications; silent no-op without permission/channel. */
class AppUpdateNotifier(private val context: Context) {

    private val res get() = localizedContext(context).resources
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun ready(): Boolean = ensureChannel(
        context, manager, CHANNEL_ID,
        res.getString(R.string.system_channel_app_updates_name),
        res.getString(R.string.system_channel_app_updates_desc),
    )

    /**
     * Shows an update notification. Opens the app on tap, where the update installs in one step.
     * Returns true when posted (or handed to the system).
     */
    fun notifyUpdate(tag: String, title: String): Boolean {
        if (!ready()) return false

        // Opens the app, whose Beranda shows the update banner with the one-tap install; no browser, no GitHub page.
        val contentIntent = PendingIntent.getActivity(
            context,
            tag.hashCode(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fuwa)
            .setContentTitle(res.getString(R.string.system_app_update_title, tag))
            .setContentText(title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(title))
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        manager.notify(NOTIFICATION_ID, notification)
        return true
    }

    companion object {
        const val CHANNEL_ID = "app_updates"
        const val NOTIFICATION_ID = 0xA11D
    }
}
