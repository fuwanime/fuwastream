package com.fuwanime.data

import androidx.compose.runtime.Immutable
import com.fuwanime.data.remote.API_HOST
import com.fuwanime.data.remote.AnimeDto
import com.fuwanime.data.remote.EpisodeDto
import com.fuwanime.data.remote.ServerDto

@Immutable
data class Anime(
    val id: String,
    val title: String,
    val synopsis: String = "",
    val alternativeTitles: String = "",
    val poster: String = "",
    val cover: String = "",
    val type: String = "",
    val year: String = "",
    val status: String = "",
    val views: Long = 0,
    val favorites: Long = 0,
    val studio: String = "",
    val airedStart: String = "",
    val genres: List<String> = emptyList(),
    /** Schedule only: next air time as reported by the API. */
    val nextAirTime: String = "",
) {
    val isOngoing: Boolean get() = status.equals("ONGOING", ignoreCase = true)
    val isUpcoming: Boolean get() = status.equals("UPCOMING", true) || status.equals("NOT_YET_AIRED", true)
    /** The premiere year from [airedStart] when known: the catalog's [year] is often the airing year, not the first. */
    val displayYear: String
        get() = airedStart.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }
            ?: year.takeUnless { it.isBlank() || it.equals("UNKNOWN", true) }.orEmpty()
    val backdrop: String get() = cover.ifBlank { poster }
}

/** Explicit mature genres offered by the anime catalogs; broad demographics such as Seinen/Harem are not included. */
val MATURE_ANIME_GENRES = listOf("Ecchi", "Erotica", "Hentai", "Hentong")

private val MATURE_ANIME_GENRE_KEYS = setOf(
    "ecchi", "erotica", "hentai", "hentong", "adult", "mature", "smut",
    "sexual content", "explicit sexual content", "18+", "r18", "r 18", "rx",
    // Explicit sub-genres people search for by name.
    "ntr", "netorare", "netori", "doujinshi", "uncensored", "borderline h",
    // Manga-only tags that are explicit by themselves.
    "loli", "shota", "incest",
)

/** True only for an explicitly mature genre/rating, never merely Harem, Seinen, Yaoi, or Yuri. */
fun isMatureAnimeGenre(label: String): Boolean {
    val key = label.trim().lowercase().replace('_', ' ').replace('-', ' ').replace(Regex("\\s+"), " ")
    return key in MATURE_ANIME_GENRE_KEYS || key.startsWith("r18 ") || key.startsWith("rx ")
}

fun Anime.hasMatureGenre(): Boolean = genres.any(::isMatureAnimeGenre)

@Immutable
data class Episode(
    val id: String,
    val number: String,
    val title: String,
    val thumbnail: String = "",
    val releaseDate: String = "",
    val views: Long = 0,
    val isNew: Boolean = false,
) {
    /** Numeric episode index for sorting; fractional episodes (e.g. 12.5) keep their order. */
    val sortKey: Double get() = number.toDoubleOrNull() ?: Double.MAX_VALUE
}

@Immutable
data class StreamSource(
    val url: String,
    val quality: String,
    val server: String,
) {
    /** Vertical resolution parsed from labels like "720p"; 0 when unknown. */
    val height: Int get() = Regex("""(\d{3,4})""").find(quality)?.value?.toIntOrNull() ?: 0
}

/** The best source below [current] that has not been tried yet; null when there is nothing lower. */
fun List<StreamSource>.nextLowerThan(current: StreamSource, tried: Set<String>): StreamSource? =
    filter { it.height in 1 until current.height && it.url !in tried }.maxByOrNull { it.height }

/** Source whose resolution is nearest the preferred height; unlabeled sources rank last. */
fun List<StreamSource>.closestTo(preferredHeight: Int): StreamSource? =
    minByOrNull { s -> if (s.height == 0) Int.MAX_VALUE else kotlin.math.abs(s.height - preferredHeight) }

/** Local reliability of one server/quality pair. Kept tiny so it can be ranked without Android types. */
data class SourceReliability(val successes: Int, val failures: Int, val startupTotalMs: Long) {
    /** Laplace-smoothed success rate: a never-tried source starts neutral instead of looking perfect. */
    val rate: Double get() = (successes + 1.0) / (successes + failures + 2.0)
    val averageStartupMs: Long get() = if (successes == 0) Long.MAX_VALUE else startupTotalMs / successes
}

fun StreamSource.reliabilityKey(): String = server.trim().lowercase().ifBlank { quality.trim().lowercase() }

/**
 * Smart Source order: resolution closest to the user's preference first, then the most reliable server,
 * then the one that starts fastest. The first entry is the recommended source.
 */
fun List<StreamSource>.smartOrder(
    preferredHeight: Int,
    stats: Map<String, SourceReliability>,
): List<StreamSource> = sortedWith(
    compareBy<StreamSource>(
        { s -> if (s.height == 0) Int.MAX_VALUE else kotlin.math.abs(s.height - preferredHeight) },
        { s -> -(stats[s.reliabilityKey()]?.rate ?: 0.5) },
        { s -> stats[s.reliabilityKey()]?.averageStartupMs ?: Long.MAX_VALUE },
    ),
)

/** The best of [extra] that beats every [current] source without passing the [preferred] height; null when none does. */
fun upgradeTarget(current: List<StreamSource>, extra: List<StreamSource>, preferred: Int): StreamSource? {
    val best = current.maxOfOrNull { it.height } ?: 0
    return extra.filter { it.height in (best + 1)..preferred }.maxByOrNull { it.height }
}

/** Where the opening sits in an anime's episodes, as marked by the user. */
data class OpMark(val startMs: Long, val endMs: Long) {
    val isValid: Boolean get() = endMs > startMs
}

/** A title from the latest-episodes feed. */
@Immutable
data class LatestRelease(val anime: Anime, val episodeLabel: String, val updatedAt: String)

/** One entry of a title's franchise list ("S1", "Movie", …) from the detail response. */
@Immutable
data class SeasonEntry(val anime: Anime, val label: String)

@Immutable
data class AnimeDetail(val anime: Anime, val seasons: List<SeasonEntry>)

@Immutable
data class EpisodeStream(
    val episode: Episode?,
    val sources: List<StreamSource>,
)

fun AnimeDto.toAnime() = Anime(
    id = id,
    title = title.trim(),
    synopsis = synopsis.orEmpty().replace("\r\n", "\n").trim(),
    alternativeTitles = synonyms.orEmpty().trim(),
    poster = imageUrl(imagePoster ?: imageCover),
    cover = imageUrl(imageCover),
    type = type.orEmpty(),
    year = year.orEmpty(),
    status = status.orEmpty(),
    views = views?.toLongOrNull() ?: 0,
    favorites = favorites?.toLongOrNull() ?: 0,
    studio = studio.orEmpty(),
    airedStart = airedStart.orEmpty(),
    // Franchise entries send "-" for no genre.
    genres = genre.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() && it != "-" },
    nextAirTime = keyTime.orEmpty(),
)

fun EpisodeDto.toEpisode(): Episode {
    val number = when (val i = index) {
        is Double -> if (i % 1.0 == 0.0) i.toLong().toString() else i.toString()
        null -> ""
        else -> i.toString()
    }
    return Episode(
        id = id,
        number = number,
        title = title?.trim().orEmpty().ifBlank { "Episode $number" },
        thumbnail = imageUrl(image),
        releaseDate = keyTime.orEmpty(),
        views = views?.toLongOrNull() ?: 0,
        isNew = when (val n = isNew) {
            is String -> n.trim() == "1" || n.trim().equals("true", ignoreCase = true)
            is Number -> n.toInt() == 1
            is Boolean -> n
            else -> false
        },
    )
}

/** The latest-episodes feed reuses `genre` for the episode label, so the anime gets no genres from it. */
fun AnimeDto.toLatestRelease() = LatestRelease(
    anime = toAnime().copy(genres = emptyList()),
    episodeLabel = genre?.trim()?.takeIf { it.startsWith("Episode", ignoreCase = true) }.orEmpty(),
    updatedAt = keyTimeUpdate?.trim().orEmpty(),
)

fun ServerDto.toSource() = StreamSource(
    url = link.trim(),
    quality = quality?.trim().orEmpty().ifBlank { "Auto" },
    server = name?.trim().orEmpty(),
)

/** Normalises the API's mix of absolute, protocol-relative and root-relative image paths. */
fun imageUrl(raw: String?): String {
    val url = raw?.trim().orEmpty()
    if (url.isEmpty()) return ""
    return when {
        url.startsWith("http://") || url.startsWith("https://") -> url
        url.startsWith("//") -> "https:$url"
        url.startsWith("/") -> "$API_HOST$url"
        else -> "$API_HOST/$url"
    }
}
