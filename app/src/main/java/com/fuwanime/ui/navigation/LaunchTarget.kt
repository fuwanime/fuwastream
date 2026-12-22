package com.fuwanime.ui.navigation

import android.content.Intent
import com.fuwanime.data.local.WatchHistoryEntity
import com.fuwanime.ui.motion.sharedEpisodeKey

/** Where the app should land when opened from a notification, shortcut or widget. */
sealed interface LaunchTarget {
    data class Anime(val id: String) : LaunchTarget
    data class Manga(val id: String) : LaunchTarget
    data object Search : LaunchTarget
    data object Schedule : LaunchTarget
    data object Stats : LaunchTarget
    data class Resume(val episodeId: String) : LaunchTarget
    data class Episode(val animeId: String, val episodeId: String, val number: String) : LaunchTarget
    data class MangaChapter(val mangaId: String, val chapterId: String) : LaunchTarget
    data class Nobar(val code: String) : LaunchTarget
    data class Picks(val slug: String) : LaunchTarget
}

private const val PICKS_HOST_URL_PREFIX = "https://stream.fuwanime.cyou/picks/"
private val PICKS_SLUG_REGEX = Regex("^[a-z0-9]+(?:-[a-z0-9]+)*$")

/** Whether [uri] is an https FuwaStream Picks App Link (host + `/picks/` prefix). */
fun isPicksHostUrl(uri: String?): Boolean =
    uri?.trim()?.startsWith(PICKS_HOST_URL_PREFIX, ignoreCase = true) == true

/** The room code of a `fuwastream://nobar/CODE` link, or null for any other or malformed link. */
fun parseNobarLink(uri: String?): String? {
    val rest = uri?.removePrefix("fuwastream://nobar/")?.takeIf { it != uri } ?: return null
    return com.fuwanime.data.nobar.RoomCode.normalize(rest.trimEnd('/'))
}

/** The list slug of a `https://stream.fuwanime.cyou/picks/<slug>` link, or null when malformed. */
fun parsePicksLink(uri: String?): String? {
    val raw = uri?.trim() ?: return null
    if (!raw.startsWith(PICKS_HOST_URL_PREFIX, ignoreCase = true)) return null
    val rest = raw.substring(PICKS_HOST_URL_PREFIX.length)
    val slug = rest.substringBefore('?').substringBefore('#').trimEnd('/')
    return slug.takeIf { it.length in 1..80 && PICKS_SLUG_REGEX.matches(it) }
}

/** Picks an external browser package from ACTION_VIEW candidates, never our own App Link handler. */
fun pickBrowserPackage(ownPackage: String, candidates: List<String>): String? {
    val external = candidates.filter { it != ownPackage }.distinct()
    return external.firstOrNull { it.contains("chrome", ignoreCase = true) }
        ?: external.firstOrNull { it.contains("browser", ignoreCase = true) }
        ?: external.firstOrNull()
}

const val TAB_EXPLORE_SEARCH = "explore_search"
const val TAB_SCHEDULE = "schedule"
const val TAB_STATS = "stats"

/** Resume beats a specific title, which beats a tab; blank values count as absent. */
fun parseLaunchTarget(
    animeId: String?,
    tab: String?,
    resumeEpisodeId: String?,
    mangaId: String? = null,
    episodeId: String? = null,
    episodeNumber: String? = null,
    chapterId: String? = null,
): LaunchTarget? {
    resumeEpisodeId?.takeIf { it.isNotBlank() }?.let { return LaunchTarget.Resume(it) }
    if (!animeId.isNullOrBlank() && !episodeId.isNullOrBlank()) return LaunchTarget.Episode(animeId, episodeId, episodeNumber.orEmpty())
    if (!mangaId.isNullOrBlank() && !chapterId.isNullOrBlank()) return LaunchTarget.MangaChapter(mangaId, chapterId)
    animeId?.takeIf { it.isNotBlank() }?.let { return LaunchTarget.Anime(it) }
    mangaId?.takeIf { it.isNotBlank() }?.let { return LaunchTarget.Manga(it) }
    return when (tab) {
        TAB_EXPLORE_SEARCH -> LaunchTarget.Search
        TAB_SCHEDULE -> LaunchTarget.Schedule
        TAB_STATS -> LaunchTarget.Stats
        else -> null
    }
}

/** Player route that resumes [e]; [origin] keys the shared thumbnail when a visible row launched it. */
fun playerRouteFor(e: WatchHistoryEntity, origin: String?): String = Routes.player(
    e.animeId, e.episodeId, e.episodeNumber,
    e.episodeThumbnail.ifBlank { e.animeCover },
    shared = origin?.let { sharedEpisodeKey(e.episodeId, it) },
)

/** Null when the episode is no longer in history, so the app simply opens on Beranda. */
fun resumeRoute(entry: WatchHistoryEntity?): String? = entry?.let { playerRouteFor(it, null) }

/**
 * Whether the launching intent's target should be applied: not after process death ([restored]) and not when
 * Recents relaunches the task with its original intent, or the user would be pulled back to that screen.
 */
fun isFreshLaunch(restored: Boolean, flags: Int): Boolean =
    !restored && (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0
