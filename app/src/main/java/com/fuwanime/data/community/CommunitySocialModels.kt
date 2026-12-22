package com.fuwanime.data.community

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class PublicProfile(
    val user: CommunityCreator = CommunityCreator(""),
    val bio: String = "",
    val isPublic: Boolean = true,
    val showFollowers: Boolean = true,
    val showActivity: Boolean = true,
    val followers: Int? = null,
    val following: Int? = null,
    val publicLists: Int = 0,
    val isFollowing: Boolean = false,
    val isSelf: Boolean = false,
    val joinedAt: Long = 0L,
    val lists: List<CommunityList> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class PublicProfileResponse(val profile: PublicProfile = PublicProfile())

@JsonClass(generateAdapter = true)
data class ProfileSettings(
    val username: String = "",
    val bio: String = "",
    val isPublic: Boolean = true,
    val showFollowers: Boolean = true,
    val showActivity: Boolean = true,
)

@JsonClass(generateAdapter = true)
data class ProfileSettingsResponse(val profile: ProfileSettings = ProfileSettings())

@JsonClass(generateAdapter = true)
data class ProfileSettingsRequest(
    val bio: String,
    val isPublic: Boolean,
    val showFollowers: Boolean,
    val showActivity: Boolean,
)

@JsonClass(generateAdapter = true)
data class FollowResponse(val following: Boolean = false, val followers: Int = 0)

@JsonClass(generateAdapter = true)
data class FollowUser(
    val user: CommunityCreator = CommunityCreator(""),
    val followedAt: Long = 0L,
    val isFollowing: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class FollowPage(
    val items: List<FollowUser> = emptyList(),
    val hasMore: Boolean = false,
    val nextCursor: String? = null,
)

@JsonClass(generateAdapter = true)
data class ActivityItem(
    val id: String = "",
    val type: String = "",
    val createdAt: Long = 0L,
    val actor: CommunityCreator = CommunityCreator(""),
    val list: CommunityList? = null,
    val targetUser: CommunityCreator? = null,
)

@JsonClass(generateAdapter = true)
data class ActivityPage(
    val items: List<ActivityItem> = emptyList(),
    val hasMore: Boolean = false,
    val nextCursor: String? = null,
)

@JsonClass(generateAdapter = true)
data class ListAnalytics(
    val totalVisits: Int = 0,
    val visits7d: Int = 0,
    val visits30d: Int = 0,
)

const val PROFILE_BIO_MAX = 200
const val FEED_SCOPE_GLOBAL = "global"
const val FEED_SCOPE_FOLLOWING = "following"

/** Client mirror of the server's public-profile bio limit (200 chars after trim). */
fun profileBioTooLong(bio: String): Boolean = bio.trim().length > PROFILE_BIO_MAX
