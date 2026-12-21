package com.fuwanime.data.comments

import com.fuwanime.data.matchKey
import com.squareup.moshi.JsonClass

/** Thread target kinds understood by the account server. */
object CommentKind {
    const val ANIME_SERIES = "anime_series"
    const val ANIME_EPISODE = "anime_episode"
    const val MANGA_SERIES = "manga_series"
    const val MANGA_CHAPTER = "manga_chapter"
}

/** Longest comment the server accepts. */
const val COMMENT_MAX_LENGTH = 1000

@JsonClass(generateAdapter = true)
data class CommentUser(
    val username: String,
    val name: String? = null,
    /** Server path or URL of the user's uploaded picture; null falls back to the initials circle. */
    val avatarUrl: String? = null,
) {
    /** What other people see: the profile display name when set, else the account username. */
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: username
}

/** Turns the server's relative avatar path into an absolute URL using the account server base URL. */
fun resolveAvatarUrl(baseUrl: String, path: String?): String? {
    val p = path?.trim().orEmpty()
    if (p.isEmpty()) return null
    if (p.startsWith("http://") || p.startsWith("https://")) return p
    return baseUrl.trimEnd('/') + "/" + p.trimStart('/')
}

@JsonClass(generateAdapter = true)
data class CommentDto(
    val id: String,
    val parentId: String? = null,
    val body: String = "",
    val createdAt: Long = 0L,
    val mine: Boolean = false,
    val user: CommentUser? = null,
)

/** Removes a deleted comment and any replies the server cascaded away with it. */
fun withoutComment(items: List<CommentDto>, id: String): List<CommentDto> =
    items.filterNot { it.id == id || it.parentId == id }

@JsonClass(generateAdapter = true)
data class CommentsPage(
    val items: List<CommentDto> = emptyList(),
    val hasMore: Boolean = false,
    val nextCursor: String? = null,
)

@JsonClass(generateAdapter = true)
data class PostCommentRequest(
    val kind: String,
    val key: String,
    val body: String,
    val parentId: String? = null,
)

@JsonClass(generateAdapter = true)
data class CommentAck(val ok: Boolean = false)

@JsonClass(generateAdapter = true)
data class ReportCommentRequest(val reason: String? = null)

/**
 * Canonical thread keys shared by the app and the server (server normalises to lowercase again): the title's
 * [matchKey] so comments follow the show across sources, plus the episode or chapter number.
 */
fun seriesCommentKey(title: String): String = matchKey(title).ifBlank { "untitled" }.take(150)

fun episodeCommentKey(title: String, episodeNumber: String): String =
    "${seriesCommentKey(title)}#ep${unitPart(episodeNumber)}".take(160)

fun chapterCommentKey(title: String, chapterNumber: String?): String =
    "${seriesCommentKey(title)}#ch${unitPart(chapterNumber.orEmpty())}".take(160)

private fun unitPart(raw: String): String =
    raw.trim().lowercase().replace(Regex("\\s+"), "").ifBlank { "0" }
