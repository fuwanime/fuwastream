package com.fuwanime.data.notify

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fuwanime.FuwaApp
import com.fuwanime.MainActivity
import com.fuwanime.R
import com.fuwanime.data.local.SettingsStore
import com.fuwanime.util.localizedContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** Pin and unpin: the DataStore pin and the single one-time job move together. No exact alarm is needed: the countdown is absolute. */
object PinnedAiringScheduler {
    private const val WORK_NAME = "pinned_airing"
    const val NOTIFICATION_ID = 0x91A1
    const val CHANNEL_ID = "pinned_airing"

    suspend fun pin(context: Context, store: SettingsStore, pin: PinnedAiring, nowMs: Long = System.currentTimeMillis()) {
        val delay = when (val plan = planPin(pin.airingAtMs, nowMs)) {
            is PinPlan.Wait -> plan.delayMs
            PinPlan.PostNow -> 0L
            else -> return
        }
        store.setPinnedAiring(pin)
        enqueue(context, delay)
    }

    suspend fun unpin(context: Context, store: SettingsStore) {
        store.setPinnedAiring(null)
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    /** REPLACE, so pinning another anime drops the earlier job. */
    internal fun enqueue(context: Context, delayMs: Long) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<PinnedAiringWorker>().setInitialDelay(delayMs, TimeUnit.MILLISECONDS).build(),
        )
    }
}

/** Runs about an hour before airing (countdown notification), then again at airing time ("now airing", pin cleared). */
class PinnedAiringWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val store = (applicationContext as FuwaApp).container.settingsStore
        val pin = decodePin(store.pinnedAiringRaw.first()) ?: return Result.success()
        val now = System.currentTimeMillis()
        when (val plan = planPin(pin.airingAtMs, now)) {
            PinPlan.Unknown -> store.setPinnedAiring(null)
            is PinPlan.Wait -> PinnedAiringScheduler.enqueue(applicationContext, plan.delayMs)
            PinPlan.PostNow -> {
                post(pin, aired = false)
                PinnedAiringScheduler.enqueue(applicationContext, pin.airingAtMs - now)
            }
            PinPlan.Past -> {
                post(pin, aired = true)
                store.setPinnedAiring(null)
            }
        }
        return Result.success()
    }

    private fun post(pin: PinnedAiring, aired: Boolean) {
        val ctx = applicationContext
        val res = localizedContext(ctx).resources
        val manager = ctx.getSystemService(NotificationManager::class.java)
        if (!ensureChannel(ctx, manager, PinnedAiringScheduler.CHANNEL_ID, res.getString(R.string.pin_airing_channel_name), res.getString(R.string.pin_airing_channel_desc))) return
        val open = PendingIntent.getActivity(
            ctx, pin.animeId.hashCode(),
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_ANIME_ID, pin.animeId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(ctx, PinnedAiringScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_fuwa)
            .setContentTitle(pin.title)
            .setContentIntent(open)
        if (aired) {
            builder.setContentText(res.getString(R.string.pin_airing_aired, pin.episode))
                .setAutoCancel(true)
                .addAction(0, res.getString(R.string.system_action_watch), open)
        } else {
            val unpin = PinActionReceiver.pendingIntent(ctx)
            builder.setContentText(res.getString(R.string.pin_airing_title, pin.episode))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setWhen(pin.airingAtMs)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setDeleteIntent(unpin)
                .addAction(0, res.getString(R.string.unpin_airing), unpin)
                .promoteIfAvailable(ctx, chip = null)
        }
        manager.notify(PinnedAiringScheduler.NOTIFICATION_ID, builder.build())
    }
}

/** The Unpin action (and the swipe-away) of the countdown notification. */
class PinActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                PinnedAiringScheduler.unpin(app, (app as FuwaApp).container.settingsStore)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 0, Intent(context, PinActionReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
