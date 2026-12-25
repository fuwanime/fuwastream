package com.fuwanime.data

import com.fuwanime.data.remote.AK_PREFIX
import com.fuwanime.data.remote.KR_PREFIX
import com.fuwanime.data.remote.OD_PREFIX
import com.fuwanime.data.remote.RJD_PREFIX
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Legacy API files sit on a host that at times answers every request with a Cloudflare 403, so they are checked before use. */
internal fun isBlockedStorage(url: String): Boolean =
    url.toHttpUrlOrNull()?.host?.let { it == "animein.net" || it.endsWith(".animein.net") } == true

/**
 * The stream to play for an episode: [primary] (the answer of its own catalogue) when it has something playable,
 * otherwise the same title and episode from another catalogue. A failed answer, an empty one and one whose links are
 * all dead on this device count as "nothing playable". When no other catalogue has it either, [primary] comes back so
 * its own error is shown.
 */
suspend fun AnimeRepository.withFallback(
    primary: Result<EpisodeStream>,
    episodeId: String,
    episodeNumber: String,
    title: suspend () -> String,
): Result<EpisodeStream> {
    if (primary.getOrNull()?.let { plays(it) } == true) return primary
    val number = episodeNumber.ifBlank { primary.getOrNull()?.episode?.number.orEmpty() }
    // The catalogue that just came up empty is skipped: asking it again would only hold the spinner.
    val own = listOf(OD_PREFIX, KR_PREFIX, AK_PREFIX, RJD_PREFIX).firstOrNull { episodeId.startsWith(it) } ?: MAIN_PREFIX
    return alternateStream(title(), number, skipPrefix = own).takeIf { it.isSuccess } ?: primary
}
