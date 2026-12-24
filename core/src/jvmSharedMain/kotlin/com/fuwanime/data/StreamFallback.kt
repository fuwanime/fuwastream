package com.fuwanime.data

import com.fuwanime.data.remote.AK_PREFIX
import com.fuwanime.data.remote.KR_PREFIX
import com.fuwanime.data.remote.OD_PREFIX
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Legacy API files are served from a host that challenges every request with a Cloudflare 403. */
private fun isBlockedStorage(url: String): Boolean =
    url.toHttpUrlOrNull()?.host?.let { it == "animein.net" || it.endsWith(".animein.net") } == true

/**
 * The stream to play for an episode: [primary] (the answer of its own catalogue) when it has something playable,
 * otherwise the same title and episode from another catalogue. A failed, empty and storage-blocked answer all count
 * as "nothing playable". When no other catalogue has it either, [primary] comes back so its own error is shown.
 */
suspend fun AnimeRepository.withFallback(
    primary: Result<EpisodeStream>,
    episodeId: String,
    episodeNumber: String,
    title: suspend () -> String,
): Result<EpisodeStream> {
    val sources = primary.getOrNull()?.sources.orEmpty()
    if (sources.any { !isBlockedStorage(it.url) }) return primary
    val number = episodeNumber.ifBlank { primary.getOrNull()?.episode?.number.orEmpty() }
    // The catalogue that just came up empty is skipped: asking it again would only hold the spinner.
    val own = listOf(OD_PREFIX, KR_PREFIX, AK_PREFIX).firstOrNull { episodeId.startsWith(it) }
    return alternateStream(title(), number, skipPrefix = own).takeIf { it.isSuccess } ?: primary
}
