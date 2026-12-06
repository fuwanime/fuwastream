package com.fuwanime.util

import kotlinx.coroutines.CancellationException

/** Like runCatching, but cancellation propagates so cancelled lookups really stop. */
inline fun <T> runSuspendCatching(block: () -> T): Result<T> =
    try { Result.success(block()) } catch (e: CancellationException) { throw e } catch (e: Throwable) { Result.failure(e) }
