package com.fuwanime.data

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Seconds in the background before the lock returns; 0 locks on every return. */
val APP_LOCK_GRACE_OPTIONS = listOf(0, 30, 120)

/**
 * Whether coming back to the app needs authentication. A clock that moved backwards locks (never trusts a
 * negative gap). Locking only covers the UI, so a player in PiP keeps playing untouched.
 */
fun shouldLock(enabled: Boolean, lockedNow: Boolean, backgroundedAtMs: Long?, nowMs: Long, graceMs: Long, playingInPip: Boolean): Boolean {
    if (!enabled) return false
    if (lockedNow) return true
    if (playingInPip || backgroundedAtMs == null) return false
    val away = nowMs - backgroundedAtMs
    return away < 0 || away >= graceMs
}

/**
 * App content (nav host, dialogs, sheets) is only composed while unlocked, so no separate window can
 * show above the cover or be read by TalkBack. The PiP window never draws the cover, so it keeps its content.
 */
fun appContentVisible(locked: Boolean, inPip: Boolean): Boolean = !locked || inPip

/**
 * Combined biometric+credential authenticators are unsupported on API 29 and below, where the library
 * reports "not supported"; there a secured lock screen is the fallback ([deviceSecure]).
 */
fun lockAvailable(sdk: Int, canAuthenticateResult: Int, deviceSecure: Boolean): Boolean =
    canAuthenticateResult == 0 || (sdk < 30 && deviceSecure) // 0 = BiometricManager.BIOMETRIC_SUCCESS

/**
 * Process-wide lock state. Settings live in their own SharedPreferences file, read synchronously before the
 * first frame and excluded from every backup path (a restore onto a phone without a screen lock must not lock the user out).
 * A new process starts locked, which is the cold-start lock.
 */
class AppLock(private val prefs: SharedPreferences) {
    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, false))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
    private val _graceSeconds = MutableStateFlow(prefs.getInt(KEY_GRACE, 0))
    val graceSeconds: StateFlow<Int> = _graceSeconds.asStateFlow()
    private val _locked = MutableStateFlow(_enabled.value)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private var backgroundedAt: Long? = null

    /** True while a system prompt is open; its own activity (API < 30 credential) must not re-lock or re-prompt. */
    @Volatile var authenticating = false

    /** Callers have just authenticated (or are turning it off), so the session starts unlocked. */
    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, on).apply()
        _enabled.value = on
        _locked.value = false
        backgroundedAt = null
    }

    fun setGraceSeconds(s: Int) {
        prefs.edit().putInt(KEY_GRACE, s).apply()
        _graceSeconds.value = s
    }

    fun unlock() {
        _locked.value = false
        backgroundedAt = null
    }

    fun onStopped(nowMs: Long) {
        if (!authenticating && backgroundedAt == null) backgroundedAt = nowMs
    }

    /** Returns true when the lock is (now) on. */
    fun onStarted(nowMs: Long, inPip: Boolean): Boolean {
        if (shouldLock(_enabled.value, _locked.value, backgroundedAt, nowMs, _graceSeconds.value * 1000L, inPip)) _locked.value = true
        if (!authenticating) backgroundedAt = null
        return _locked.value
    }

    private companion object {
        const val KEY_ENABLED = "enabled"
        const val KEY_GRACE = "grace_seconds"
    }
}
