package com.fuwanime.data.donate

import com.squareup.moshi.JsonClass

/** Reply of GET /api/v1/donate/leaderboard: the public Trakteer leaderboard, already aggregated by the server. */
@JsonClass(generateAdapter = true)
data class LeaderboardResponse(
    val period: String,
    val creator: LeaderboardCreator,
    val unit: LeaderboardUnit,
    val goal: LeaderboardGoal? = null,
    val total: LeaderboardTotal,
    val donors: List<LeaderboardDonor>,
    val updatedAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class LeaderboardCreator(val name: String, val username: String)

/** The creator's Trakteer unit: [price] is rupiah per unit. */
@JsonClass(generateAdapter = true)
data class LeaderboardUnit(val name: String, val price: Int)

/** The creator's active Trakteer goal, all in rupiah. */
@JsonClass(generateAdapter = true)
data class LeaderboardGoal(val title: String, val collected: Long, val target: Long)

@JsonClass(generateAdapter = true)
data class LeaderboardTotal(val amount: Long, val supporters: Int, val supports: Int)

/** One row of the top list; [amount] is rupiah, [quantity] is units, [supports] is how many tips it stands for. */
@JsonClass(generateAdapter = true)
data class LeaderboardDonor(
    val rank: Int,
    val name: String,
    val amount: Long,
    val quantity: Int,
    val supports: Int,
    val lastAt: Long? = null,
)

/** Reply of GET /api/v1/donate/supporter: whether [name] (case-insensitive) has ever tipped the creator. */
@JsonClass(generateAdapter = true)
data class SupporterCheck(
    val name: String,
    val eligible: Boolean,
    val amount: Long = 0,
)
