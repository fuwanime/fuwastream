package com.fuwanime.data.manga

import com.fuwanime.util.runSuspendCatching
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Chapters merged so far; [answered] of [total] sources have replied. [primaryError] is set when the opened source failed. */
data class MergeProgress(
    val chapters: List<MangaChapter>,
    val answered: Int,
    val total: Int,
    val primaryError: Throwable? = null,
) {
    val complete get() = answered == total
}

/**
 * Runs the opened source ([primary], index 0) and every one of [others] at once and emits the growing merged list
 * each time one answers once the opened source has. A source that throws counts as answered with no chapters, so the flow never waits on it.
 * Emissions follow answer order; the list itself keeps source order, so the last emission is the full merge.
 */
internal fun progressiveMerge(
    primary: suspend () -> List<MangaChapter>,
    others: List<suspend () -> List<MangaChapter>>,
): Flow<MergeProgress> = channelFlow {
    val lock = Mutex()
    val parts = arrayOfNulls<List<MangaChapter>>(others.size + 1)
    var answered = 0
    var primaryError: Throwable? = null
    // send inside the lock keeps emissions in answer order
    suspend fun deliver(i: Int, result: Result<List<MangaChapter>>) = lock.withLock {
        parts[i] = result.getOrDefault(emptyList())
        if (i == 0) primaryError = result.exceptionOrNull()
        answered++
        // Hold partial lists until the opened source has answered, so language and "Lanjut" do not jump.
        if (parts[0] != null) send(MergeProgress(parts.filterNotNull().flatten(), answered, parts.size, primaryError))
    }
    launch { deliver(0, runSuspendCatching { primary() }) }
    others.forEachIndexed { i, o -> launch { deliver(i + 1, runSuspendCatching { o() }) } }
}
