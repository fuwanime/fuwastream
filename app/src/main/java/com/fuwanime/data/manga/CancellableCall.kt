package com.fuwanime.data.manga

import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Response

/**
 * Runs the call on [Dispatchers.IO] and hands the open response to [read]. Cancelling the coroutine cancels the call and
 * resumes at once. A plain `withContext(IO) { execute() }` ignores cancellation until the socket gives up, so a
 * `withTimeout` around it does not limit anything and a new search has to wait for the previous one's stuck requests.
 */
internal suspend fun <T> Call.cancellable(read: (Response) -> T): T = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    // An answer that comes after the cancellation is dropped by the continuation.
    Dispatchers.IO.dispatch(EmptyCoroutineContext) { cont.resumeWith(runCatching { execute().use(read) }) }
}
