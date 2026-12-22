package com.fuwanime.data.community

import com.fuwanime.data.matchKey
import com.squareup.moshi.JsonClass

const val PICKS_SORT_TRENDING = "trending"
const val PICKS_SORT_NEWEST = "newest"
const val PICKS_SORT_MOST_SAVED = "most_saved"

const val PICKS_VISIBILITY_PUBLIC = "public"
const val PICKS_VISIBILITY_UNLISTED = "unlisted"
const val PICKS_VISIBILITY_PRIVATE = "private"

/** Public web app origin used for share links (`/picks/<slug>`). */
const val PICKS_WEB_BASE = "https://stream.fuwanime.cyou"

const val PICKS_TITLE_MIN = 3
const val PICKS_TITLE_MAX = 80
const val PICKS_DESCRIPTION_MAX = 500
const val PICKS_ITEMS_MIN = 1
const val PICKS_ITEMS_MAX = 100

val PICKS_CATEGORIES = listOf(
    "action", "adventure", "comedy", "drama", "fantasy", "romance", "sci-fi", "slice_of_life",
    "sports", "mystery", "thriller", "horror", "music", "isekai", "other",
)
val PICKS_VISIBILITIES = listOf(PICKS_VISIBILITY_PUBLIC, PICKS_VISIBILITY_UNLISTED, PICKS_VISIBILITY_PRIVATE)
val PICKS_REPORT_REASONS = listOf("spam", "harassment", "inappropriate", "misleading", "copyright", "other")

@JsonClass(generateAdapter = true)
data class CommunityCreator(
    val username: String,
    val name: String? = null,
    val avatarUrl: String? = null,
) {
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: username
}

@JsonClass(generateAdapter = true)
data class CommunityItem(
    val id: String = "",
    val mediaType: String = "anime",
    val canonicalKey: String = "",
    val title: String = "",
    val sourceKey: String? = null,
    val sourceId: String? = null,
    val posterUrl: String? = null,
    val note: String? = null,
    val position: Int = 0,
)

@JsonClass(generateAdapter = true)
data class CommunityList(
    val id: String = "",
    val slug: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = "",
    val visibility: String = PICKS_VISIBILITY_PUBLIC,
    val status: String = "published",
    val version: Int? = null,
    val itemCount: Int = 0,
    val previewPosters: List<String> = emptyList(),
    val mediaTypes: List<String> = emptyList(),
    val likeCount: Int = 0,
    val saveCount: Int = 0,
    val liked: Boolean = false,
    val saved: Boolean = false,
    val creator: CommunityCreator? = null,
    val publishedAt: Long = 0L,
    val updatedAt: Long = 0L,
    val items: List<CommunityItem> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class CommunityPage(
    val items: List<CommunityList> = emptyList(),
    val hasMore: Boolean = false,
    val nextCursor: String? = null,
)

@JsonClass(generateAdapter = true)
data class CommunityListResponse(val list: CommunityList)

@JsonClass(generateAdapter = true)
data class CommunityItemInput(
    val mediaType: String,
    val canonicalKey: String,
    val title: String,
    val sourceKey: String? = null,
    val sourceId: String? = null,
    val posterUrl: String? = null,
    val note: String? = null,
)

@JsonClass(generateAdapter = true)
data class CreateListRequest(
    val title: String,
    val description: String,
    val category: String,
    val visibility: String,
    val clientRef: String,
    val items: List<CommunityItemInput>,
)

@JsonClass(generateAdapter = true)
data class UpdateListRequest(
    val title: String,
    val description: String,
    val category: String,
    val visibility: String,
    val version: Int,
)

@JsonClass(generateAdapter = true)
data class ReplaceItemsRequest(
    val items: List<CommunityItemInput>,
    val version: Int,
)

@JsonClass(generateAdapter = true)
data class LikeResponse(val liked: Boolean = false, val likeCount: Int = 0)

@JsonClass(generateAdapter = true)
data class SaveResponse(val saved: Boolean = false, val saveCount: Int = 0)

@JsonClass(generateAdapter = true)
data class CommunityAck(val ok: Boolean = false)

@JsonClass(generateAdapter = true)
data class ReportListRequest(val reason: String, val note: String? = null)

/** Stable public share link for a published list. */
fun picksShareUrl(slug: String): String = "$PICKS_WEB_BASE/picks/$slug"

/** Idempotency key tying one local collection list to its published community list. */
fun picksClientRef(localListId: Long): String = "local-list-$localListId"

enum class PicksIssue { TITLE_LENGTH, DESCRIPTION_LENGTH, ITEMS_COUNT }

/** Client-side mirror of the server's publish/edit validation (title 3-80, description <=500, 1-100 items). */
fun picksIssue(title: String, description: String, itemCount: Int): PicksIssue? {
    val t = title.trim().length
    if (t < PICKS_TITLE_MIN || t > PICKS_TITLE_MAX) return PicksIssue.TITLE_LENGTH
    if (description.trim().length > PICKS_DESCRIPTION_MAX) return PicksIssue.DESCRIPTION_LENGTH
    if (itemCount < PICKS_ITEMS_MIN || itemCount > PICKS_ITEMS_MAX) return PicksIssue.ITEMS_COUNT
    return null
}

/** Local collection item data needed to build a publish payload (keeps this file free of Room types for tests). */
data class PicksDraftItem(
    val title: String,
    val poster: String,
    val mediaType: String,
    val contentId: String = "",
)

/** Maps one local collection row to the API item: canonical key via matchKey, https-only poster, unknown types as anime. */
fun picksDraftItemToInput(item: PicksDraftItem): CommunityItemInput {
    val media = if (item.mediaType.equals("MANGA", ignoreCase = true)) "manga" else "anime"
    val key = matchKey(item.title).ifBlank { "untitled" }.take(160)
    val title = item.title.trim().take(200).ifEmpty { key }
    val poster = item.poster.trim().takeIf { it.startsWith("https://") && it.length <= 500 }
    val sourceId = item.contentId.trim().takeIf { it.isNotEmpty() }?.take(80)
    return CommunityItemInput(
        mediaType = media,
        canonicalKey = key,
        title = title,
        sourceKey = null,
        sourceId = sourceId,
        posterUrl = poster,
        note = null,
    )
}

/** Converts edited items back into API items, keeping keys stable and re-deriving positions from list order. */
fun communityItemsToInputs(items: List<CommunityItem>): List<CommunityItemInput> = items.map { item ->
    CommunityItemInput(
        mediaType = item.mediaType,
        canonicalKey = item.canonicalKey,
        title = item.title,
        sourceKey = item.sourceKey,
        sourceId = item.sourceId,
        posterUrl = item.posterUrl,
        note = item.note,
    )
}
