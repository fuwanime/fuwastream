package com.fuwanime.data.leaderboard

import com.squareup.moshi.JsonClass

/** Which community board is on screen. The wire value is the `board` query parameter. */
enum class WatchBoard(val wire: String) {
    Time("time"),
    Streak("streak"),
}

/** One ranked row of GET /api/v1/community/leaderboard/watch. */
@JsonClass(generateAdapter = true)
data class WatchLeaderboardEntry(
    val rank: Int,
    val username: String,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    /** Only set on the watch-time board. */
    val totalWatchMs: Long? = null,
    /** Only set on the streak board. */
    val bestStreak: Int? = null,
    val isSelf: Boolean = false,
)

/** The caller's own standing, present even when they are outside the top list. */
@JsonClass(generateAdapter = true)
data class WatchStanding(
    val rank: Int? = null,
    val value: Long = 0,
    val username: String? = null,
)

@JsonClass(generateAdapter = true)
data class WatchLeaderboardResponse(
    val board: String,
    val entries: List<WatchLeaderboardEntry> = emptyList(),
    val standing: WatchStanding? = null,
    val updatedAt: String? = null,
)

/** Reply of the refresh endpoint: the caller's rank on both boards after recomputing. */
@JsonClass(generateAdapter = true)
data class WatchRefreshResponse(
    val time: WatchStanding = WatchStanding(),
    val streak: WatchStanding = WatchStanding(),
)

@JsonClass(generateAdapter = true)
data class LeaderboardSettings(val optOut: Boolean = false)
