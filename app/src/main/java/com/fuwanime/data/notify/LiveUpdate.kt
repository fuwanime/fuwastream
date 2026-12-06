package com.fuwanime.data.notify

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat

/** Pure progress model: [percent] and [chipText] are null while indeterminate; [segments] are the step sizes. */
data class LiveProgress(val percent: Int?, val chipText: String?, val segments: List<Int>)

fun liveProgress(done: Int, total: Int): LiveProgress {
    if (total <= 0) return LiveProgress(null, null, emptyList())
    val pct = (done.coerceIn(0, total) * 100) / total
    return LiveProgress(pct, "$pct%", List(total.coerceAtMost(10)) { 1 })
}

/** Mirrors the documented Android 16 promotion criteria that we control. */
fun livePromotable(sdk: Int, channelImportance: Int, ongoing: Boolean, hasTitle: Boolean, colorized: Boolean): Boolean =
    sdk >= 36 && channelImportance > NotificationManager.IMPORTANCE_MIN && ongoing && hasTitle && !colorized

/** Asks Android 16+ to promote this ongoing progress notification (Live Update); a no-op elsewhere, so the plain notification is the fallback. */
fun NotificationCompat.Builder.promoteIfAvailable(context: Context, chip: String?): NotificationCompat.Builder {
    if (Build.VERSION.SDK_INT < 36) return this
    val allowed = context.getSystemService(NotificationManager::class.java).canPostPromotedNotifications()
    if (!allowed) return this
    return addExtras(
        Bundle().apply {
            putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true)
            if (chip != null) putString(EXTRA_SHORT_CRITICAL_TEXT, chip)
        },
    )
}

// Literal because the platform constant did not resolve at compileSdk 37; same key Notification.Builder#setShortCriticalText writes.
private const val EXTRA_SHORT_CRITICAL_TEXT = "android.shortCriticalText"
