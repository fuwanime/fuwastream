package com.fuwanime.data.account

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
import java.util.concurrent.TimeUnit

class AccountSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as FuwaApp).container
        if (container.accountAuthStore.current() == null) return Result.success()
        // Only automatic syncs run here; "Sync now" calls the repository. A job queued before the switch-off is skipped.
        if (autoSync(applicationContext) == AccountAutoSync.OFF) return Result.success()
        return when (val res = container.accountSyncRepository.syncNow()) {
            is AccountResult.Ok -> Result.success()
            is AccountResult.Error -> if (res.code == 401) Result.failure() else Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_NAME = "account-sync-periodic"
        private const val ONE_TIME_NAME = "account-sync-now"
        private const val AUTO_PREFS = "account_sync_auto"
        private const val KEY_MODE = "mode"
        private const val KEY_LAST_ENQUEUED = "last_enqueued_at"

        private val connectedConstraint = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        private fun prefs(context: Context) =
            context.applicationContext.getSharedPreferences(AUTO_PREFS, Context.MODE_PRIVATE)

        fun autoSync(context: Context): AccountAutoSync = AccountAutoSync.fromName(prefs(context).getString(KEY_MODE, null))

        /** Saves the choice and applies it right away. */
        fun setAutoSync(context: Context, mode: AccountAutoSync) {
            prefs(context).edit().putString(KEY_MODE, mode.name).apply()
            schedulePeriodic(context)
        }

        /** Back to the default, for "Hapus semua data". */
        fun resetAutoSync(context: Context) = prefs(context).edit().clear().apply()

        /** Schedules background sync at the chosen interval, or cancels it when auto sync is off. */
        fun schedulePeriodic(context: Context) {
            val mode = autoSync(context)
            if (mode == AccountAutoSync.OFF) {
                WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_NAME)
                return
            }
            val req = PeriodicWorkRequestBuilder<AccountSyncWorker>(mode.intervalHours, TimeUnit.HOURS)
                .setConstraints(connectedConstraint)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req,
            )
        }

        /** Auto sync on app foreground, throttled so returning to the app repeatedly does not spam the server. */
        fun enqueueIfStale(context: Context) {
            val app = context.applicationContext as FuwaApp
            if (app.container.accountAuthStore.current() == null) return
            val store = prefs(app)
            val now = System.currentTimeMillis()
            if (!autoSync(app).foregroundDue(store.getLong(KEY_LAST_ENQUEUED, 0L), now)) return
            store.edit().putLong(KEY_LAST_ENQUEUED, now).apply()
            enqueueNow(context)
        }

        /** Auto sync right after an episode is finished, when the chosen mode asks for it. */
        fun enqueueAfterEpisode(context: Context) {
            if (autoSync(context).afterEpisode) enqueueNow(context)
        }

        private fun enqueueNow(context: Context) {
            val req = OneTimeWorkRequestBuilder<AccountSyncWorker>()
                .setConstraints(connectedConstraint)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                ONE_TIME_NAME,
                ExistingWorkPolicy.REPLACE,
                req,
            )
        }
    }
}
