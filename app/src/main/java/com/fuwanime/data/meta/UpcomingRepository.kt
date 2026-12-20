package com.fuwanime.data.meta

import com.fuwanime.data.Anime
import com.fuwanime.data.SeasonEntry

/** Sentinel-id prefix routing items that exist only on AniList (no streaming source episodes yet). */
const val UPCOMING_ID_PREFIX = "al-up:"

fun upcomingId(anilistId: Int): String = UPCOMING_ID_PREFIX + anilistId

/** AniList id from a sentinel id; null for ids from the streaming sources. */
fun anilistIdOf(id: String): Int? = id.removePrefix(UPCOMING_ID_PREFIX).takeIf { it != id }?.toIntOrNull()

/** AniList HTML description -> plain text; paragraphs become blank lines, inline tags are dropped. */
fun stripHtml(html: String?): String {
    if (html.isNullOrBlank()) return ""
    return html
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("</p>\\s*<p[^>]*>", RegexOption.IGNORE_CASE), "\n\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#039;", "'").replace("&apos;", "'")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
}

/** "2027-07-09"; undated components are omitted, a fully unknown date is blank. */
fun fuzzyDateText(date: FuzzyDate?): String {
    val year = date?.year ?: return ""
    val parts = mutableListOf(year.toString())
    date.month?.let { parts.add("%02d".format(it)) }
    if (date.day != null) date.day.let { parts.add("%02d".format(it)) }
    return parts.joinToString("-")
}

/**
 * AniList media -> catalogue Anime. The id carries the [UPCOMING_ID_PREFIX] sentinel so navigation can route these
 * titles to the AniList-only detail page; status is UPCOMING so the existing badge logic applies.
 * Titles with no usable name at all are dropped.
 */
fun upcomingAnime(m: AniListMedia): Anime? {
    val title = m.title.romaji?.trim()?.takeIf { it.isNotEmpty() }
        ?: m.title.english?.trim()?.takeIf { it.isNotEmpty() }
        ?: return null
    val cover = m.coverImage?.extraLarge?.takeIf { it.isNotEmpty() } ?: m.coverImage?.large.orEmpty()
    val alt = listOfNotNull(m.title.english?.trim(), m.title.native?.trim())
        .filter { it.isNotEmpty() && it != title }
        .distinct()
        .joinToString(", ")
    return Anime(
        id = upcomingId(m.id),
        title = title,
        synopsis = stripHtml(m.description),
        alternativeTitles = alt,
        poster = cover,
        cover = cover,
        type = m.format.orEmpty(),
        year = m.seasonYear?.toString().orEmpty(),
        status = if (m.status.equals("NOT_YET_RELEASED", true)) "UPCOMING" else m.status.orEmpty(),
        studio = m.studios?.nodes?.firstOrNull()?.name?.trim().orEmpty(),
        airedStart = fuzzyDateText(m.startDate),
        genres = m.genres.filter { it.isNotBlank() },
    )
}

/** A related anime (PREQUEL/SEQUEL/...) as a catalogue Anime; non-anime nodes are dropped. */
fun relatedAnime(edge: AniListRelationEdge, currentAnilistId: Int?): Anime? {
    val node = edge.node ?: return null
    if (node.type != null && node.type != "ANIME") return null
    val anilistId = node.id ?: return null
    if (anilistId == currentAnilistId) return null
    val title = node.title.romaji?.trim()?.takeIf { it.isNotEmpty() }
        ?: node.title.english?.trim()?.takeIf { it.isNotEmpty() }
        ?: return null
    val cover = node.coverImage?.extraLarge?.takeIf { it.isNotEmpty() } ?: node.coverImage?.large.orEmpty()
    return Anime(
        id = upcomingId(anilistId),
        title = title,
        poster = cover,
        cover = cover,
        type = node.format.orEmpty(),
        status = if (node.status.equals("NOT_YET_RELEASED", true)) "UPCOMING" else node.status.orEmpty(),
        airedStart = fuzzyDateText(node.startDate),
    )
}

/** "PREQUEL" -> "Prequel", "SIDE_STORY" -> "Side story". */
fun relationLabel(relationType: String?): String = relationType?.trim()
    ?.lowercase()?.replace('_', ' ')
    ?.replaceFirstChar { it.titlecase() } ?: ""

/** Season & Terkait rows for the AniList detail page: related anime first (dated, in airing order), self at the front. */
fun upcomingSeasons(m: AniListMedia): List<SeasonEntry> {
    val currentId = m.id
    val others = m.relations?.edges.orEmpty().mapNotNull { relatedAnime(it, currentId) }.distinctBy { it.id }
    if (others.isEmpty()) return emptyList()
    val self = Anime(
        id = upcomingId(currentId),
        title = m.title.romaji ?: m.title.english.orEmpty(),
        poster = m.coverImage?.extraLarge ?: m.coverImage?.large.orEmpty(),
        cover = m.coverImage?.extraLarge ?: m.coverImage?.large.orEmpty(),
        type = m.format.orEmpty(),
        status = if (m.status.equals("NOT_YET_RELEASED", true)) "UPCOMING" else m.status.orEmpty(),
        airedStart = fuzzyDateText(m.startDate),
    )
    val labels: Map<Int, String> = m.relations?.edges.orEmpty().mapNotNull { e ->
        val id = e.node?.id ?: return@mapNotNull null
        id to relationLabel(e.relationType)
    }.toMap()
    // Stable sort: undated entries keep the source order at the end.
    val related = others.filter { it.airedStart.isNotBlank() }.sortedBy { it.airedStart } +
        others.filter { it.airedStart.isBlank() }
    val entries = related.map { entry ->
        val key = entry.id.removePrefix(UPCOMING_ID_PREFIX).toIntOrNull()
        SeasonEntry(entry, key?.let { labels[it] } ?: "")
    }
    return listOf(SeasonEntry(self, "")) + entries
}

/**
 * The AniList meta the home shelf and the AniList-only detail page need. Failures resolve to an empty list so the
 * shelf silently hides instead of breaking the feed.
 */
class UpcomingRepository(private val api: AniListApi) {

    /** Most popular not-yet-released anime, [limit] titles. */
    suspend fun popular(limit: Int = 24): List<Anime> = runCatching {
        api.query(GraphQlRequest(UPCOMING_QUERY, mapOf("limit" to limit)))
            .data?.page?.media.orEmpty().mapNotNull(::upcomingAnime)
    }.getOrDefault(emptyList())

    /** One title by AniList id; null when the lookup failed. */
    suspend fun byId(anilistId: Int): AniListMedia? = runCatching {
        api.query(GraphQlRequest(BY_ID_QUERY, mapOf("id" to anilistId))).data?.media
    }.getOrNull()
}
