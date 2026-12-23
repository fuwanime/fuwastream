package com.fuwanime.data.account

/**
 * How often this device syncs the account by itself. Device-local on purpose: it is neither backed up nor synced.
 *
 * @property intervalHours gap between background syncs; 0 means no background sync.
 * @property foregroundGapMs shortest gap between syncs started by opening the app.
 * @property afterEpisode whether finishing an episode also syncs right away.
 */
enum class AccountAutoSync(val intervalHours: Long, val foregroundGapMs: Long, val afterEpisode: Boolean) {
    OFF(0L, Long.MAX_VALUE, false),
    HOURLY(1L, 5 * 60_000L, true),
    DAILY(24L, 24 * 60 * 60_000L, false);

    /** [last] is 0 when nothing was started yet. A clock moved backwards counts as due, so sync never stalls. */
    fun foregroundDue(last: Long, now: Long): Boolean =
        this != OFF && (last <= 0L || now < last || now - last >= foregroundGapMs)

    companion object {
        /** Matches the behaviour before the option existed, so updating the app changes nothing by itself. */
        val DEFAULT = HOURLY

        fun fromName(name: String?): AccountAutoSync = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
