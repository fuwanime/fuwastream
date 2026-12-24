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
        return when (val res = container.accountSyncRepository.syncNow()) {
            is AccountResult.Ok -> Result.success()
            is AccountResult.Error -> if (res.code == 401) Result.failure() else Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_NAME = "account-sync-periodic"
        private const val ONE_TIME_NAME = "account-sync-now"
        private const val PERIODIC_INTERVAL_HOURS = 1L
        private const val STALE_AFTER_MS = 5 * 60_000L
        private const val AUTO_PREFS = "account_sync_auto"

        private val connectedConstraint = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        fun schedulePeriodic(context: Context) {
            val req = PeriodicWorkRequestBuilder<AccountSyncWorker>(PERIODIC_INTERVAL_HOURS, TimeUnit.HOURS)
                .setConstraints(connectedConstraint)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req,
            )
        }

        /** Auto sync on app foreground, throttled so returning to the app repeatedly does not spam the server. */
        fun enqueueIfStale(context: Context, minIntervalMs: Long = STALE_AFTER_MS) {
            val app = context.applicationContext as FuwaApp
            if (app.container.accountAuthStore.current() == null) return
            val prefs = app.getSharedPreferences(AUTO_PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val last = prefs.getLong("last_enqueued_at", 0L)
            if (last > 0L && now >= last && now - last < minIntervalMs) return
            prefs.edit().putLong("last_enqueued_at", now).apply()
            enqueueNow(context)
        }

        fun enqueueNow(context: Context) {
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

