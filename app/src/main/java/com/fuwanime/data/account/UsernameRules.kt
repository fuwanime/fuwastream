package com.fuwanime.data.account

/** Rules matching the server's register/rename schema. */
const val USERNAME_MIN_LENGTH = 3
const val USERNAME_MAX_LENGTH = 32

/** How long an account must wait between username changes. */
const val USERNAME_COOLDOWN_MS = 7L * 24 * 60 * 60 * 1000

private val USERNAME_PATTERN = Regex("^[a-zA-Z0-9_.-]+$")

enum class UsernameIssue { LENGTH, CHARS, SAME }

/** Client-side pre-check before calling PATCH /api/v1/auth/username; null means the server should accept it. */
fun usernameIssue(input: String, current: String): UsernameIssue? {
    val trimmed = input.trim()
    if (trimmed.length < USERNAME_MIN_LENGTH || trimmed.length > USERNAME_MAX_LENGTH) return UsernameIssue.LENGTH
    if (!USERNAME_PATTERN.matches(trimmed)) return UsernameIssue.CHARS
    if (trimmed == current.trim()) return UsernameIssue.SAME
    return null
}

/** Milliseconds left on the rename cooldown, clamped at zero. */
fun usernameCooldownRemainingMs(nextChangeAt: Long?, now: Long): Long =
    if (nextChangeAt == null) 0L else (nextChangeAt - now).coerceAtLeast(0L)
