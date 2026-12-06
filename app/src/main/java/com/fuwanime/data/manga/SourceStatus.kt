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

/**
 * One row per registry source. Disabled wins; no calls yet is UNUSED. The table keeps counts, not the last result,
 * so a source whose failures are at least its successes reads as FAILED (shortcut: coarse, no per-call history).
 */
fun sourceStatusRows(ids: List<String>, stats: List<SourceStatEntity>, isEnabled: (String) -> Boolean): List<SourceStatusRow> {
    val byKey = stats.associateBy { it.sourceKey }
    return ids.map { id ->
        val e = byKey["manga:$id"]
        val ok = e?.successes ?: 0
        val bad = e?.failures ?: 0
        val state = when {
            !isEnabled(id) -> SourceState.DISABLED
            ok + bad == 0 -> SourceState.UNUSED
            bad >= ok -> SourceState.FAILED
            else -> SourceState.OK
        }
        SourceStatusRow(id, mangaSourceName(id), state, ok, bad, e?.lastUsedAt ?: 0)
    }
}
