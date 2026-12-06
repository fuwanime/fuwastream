package com.fuwanime.live

enum class Health { OK, BROKEN, BLOCKED, ERROR }

/** The last HTTP response a source got, as seen by [SourceHealthLiveTest]'s recording interceptor. */
data class HttpProbe(
    val code: Int,
    val bodyLength: Int,
    /** "Just a moment" page or a `cf-mitigated` header. */
    val challenge: Boolean = false,
    /** Final URL is on another host than the request. */
    val crossHostRedirect: Boolean = false,
    /** Content-Type is JSON: a tiny body is then a real (empty) answer, not a bot wall. */
    val json: Boolean = false,
)

/** One short plain line for result.json, issue bodies and the step summary (site-controlled text). */
fun sanitizeDetail(raw: String?): String =
    (raw ?: "").replace(Regex("[\\r\\n`@|]"), " ").replace(Regex("\\s+"), " ").trim().take(200)

/**
 * Pure verdict for one source step. blocked = a bot wall we cannot judge from CI (never an issue);
 * broken = the site answered but the parser got nothing; error = no usable answer (DNS, timeout, 5xx).
 */
fun classifyHealth(probe: HttpProbe?, failure: Throwable?, emptyResult: Boolean): Health {
    if (failure == null && !emptyResult) return Health.OK
    if (probe == null) return if (failure != null) Health.ERROR else Health.BROKEN
    val blocked = probe.challenge || probe.code in setOf(403, 429, 503) ||
        (probe.code == 200 && !probe.json && probe.bodyLength < 300) ||
        (probe.crossHostRedirect && probe.bodyLength == 0)
    return when {
        blocked -> Health.BLOCKED
        probe.code >= 500 -> Health.ERROR
        else -> Health.BROKEN
    }
}
