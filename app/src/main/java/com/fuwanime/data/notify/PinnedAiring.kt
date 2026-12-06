package com.fuwanime.data.notify

/** The one anime whose next episode the user pinned; [airingAtMs] is an absolute epoch time. */
data class PinnedAiring(val animeId: String, val title: String, val episode: Int, val airingAtMs: Long)

/** What to do with a pin: reject it, show the countdown now, or wait until [LEAD_MS] before airing. */
sealed interface PinPlan {
    data object Unknown : PinPlan
    data object Past : PinPlan
    data object PostNow : PinPlan
    data class Wait(val delayMs: Long) : PinPlan
}

/** Live Updates are only for imminent events, so the countdown starts this long before airing. */
const val LEAD_MS = 60 * 60_000L

fun planPin(airingAtMs: Long?, nowMs: Long, leadMs: Long = LEAD_MS): PinPlan = when {
    airingAtMs == null || airingAtMs <= 0 -> PinPlan.Unknown
    airingAtMs <= nowMs -> PinPlan.Past
    airingAtMs - leadMs <= nowMs -> PinPlan.PostNow
    else -> PinPlan.Wait(airingAtMs - leadMs - nowMs)
}

/** One DataStore string, so a new pin replaces the old one atomically. Tabs in the title become spaces. */
fun encodePin(p: PinnedAiring): String =
    listOf(p.animeId.replace('\t', ' '), p.title.replace('\t', ' '), p.episode, p.airingAtMs).joinToString("\t")

fun decodePin(raw: String?): PinnedAiring? {
    val f = raw?.split('\t') ?: return null
    if (f.size != 4) return null
    return PinnedAiring(f[0], f[1], f[2].toIntOrNull() ?: return null, f[3].toLongOrNull() ?: return null)
}
