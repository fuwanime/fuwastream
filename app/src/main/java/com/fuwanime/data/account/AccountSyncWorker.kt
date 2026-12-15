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

        private val connectedConstraint = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        fun schedulePeriodic(context: Context) {
            val req = PeriodicWorkRequestBuilder<AccountSyncWorker>(6, TimeUnit.HOURS)
                .setConstraints(connectedConstraint)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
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

