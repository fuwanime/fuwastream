package com.fuwanime.data.manga

import com.fuwanime.data.local.SourceStatEntity

enum class SourceState { OK, FAILED, DISABLED, UNUSED }

data class SourceStatusRow(val id: String, val name: String, val state: SourceState, val successes: Int, val failures: Int, val lastAttemptAt: Long)

/** Brand names are not translated; an unknown id shows as itself. */
internal fun mangaSourceName(id: String): String = when (id) {
    "sh" -> "Shinigami"
    "km" -> "Komiku"
    "wt" -> "Webtoon"
    "kk" -> "KakaManga"
    "mp" -> "MangaPark"
    "rk" -> "Rawkuma"
    else -> id
}

/** The newest result of a source call and when it happened; counts alone cannot say whether a source recovered. */
data class LastOutcome(val ok: Boolean, val at: Long)

internal const val FAILED_WINDOW_MS = 24 * 3_600_000L

/** "sh=1@123,km=0@456"; entries that do not parse are dropped. Kept as one DataStore string, no schema change. */
fun encodeLastOutcomes(m: Map<String, LastOutcome>): String = m.entries.joinToString(",") { (id, o) -> "$id=${if (o.ok) 1 else 0}@${o.at}" }

fun decodeLastOutcomes(s: String?): Map<String, LastOutcome> = buildMap {
    s.orEmpty().split(',').forEach { part ->
        val id = part.substringBefore('=', "")
        val ok = part.substringAfter('=', "").substringBefore('@')
        val at = part.substringAfter('@', "").toLongOrNull()
        if (id.isNotEmpty() && (ok == "0" || ok == "1") && at != null) put(id, LastOutcome(ok == "1", at))
    }
}

/**
 * One row per registry source. Disabled wins; no calls yet is UNUSED. FAILED means the newest call failed within the
 * last 24 h; an older failure no longer counts, so a recovered source reads OK. The counts are lifetime info only.
 */
fun sourceStatusRows(
    ids: List<String>, stats: List<SourceStatEntity>, last: Map<String, LastOutcome>, now: Long, isEnabled: (String) -> Boolean,
): List<SourceStatusRow> {
    val byKey = stats.associateBy { it.sourceKey }
    return ids.map { id ->
        val e = byKey["manga:$id"]
        val ok = e?.successes ?: 0
        val bad = e?.failures ?: 0
        val l = last[id]
        val state = when {
            !isEnabled(id) -> SourceState.DISABLED
            l != null && !l.ok && now - l.at < FAILED_WINDOW_MS -> SourceState.FAILED
            ok + bad == 0 -> SourceState.UNUSED
            else -> SourceState.OK
        }
        SourceStatusRow(id, mangaSourceName(id), state, ok, bad, e?.lastUsedAt ?: 0)
    }
}
