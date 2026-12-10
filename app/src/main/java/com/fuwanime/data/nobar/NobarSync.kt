package com.fuwanime.data.nobar

import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sqrt

sealed interface SyncAction {
    data object Hold : SyncAction
    data class Speed(val rate: Float) : SyncAction
    data class Seek(val posMs: Long) : SyncAction
    data object Play : SyncAction
    data object Pause : SyncAction
}

/** Pure drift correction for a guest following the host. Called every 500 ms. */
object NobarSync {
    private const val IGNORE_MS = 100L
    private const val SEEK_MS = 2_000L
    private const val COOLDOWN_MS = 2_000L
    private const val PAUSED_SEEK_MS = 300L

    /**
     * [hostAtServerMs] is the server time at which the host was at [hostPosMs]. Drift is local minus target, so ahead is positive.
     * [msSinceLastCorrection] is the time since the last seek or start; a seek inside the cooldown is held back.
     */
    fun decide(
        hostPlaying: Boolean, hostPosMs: Long, hostAtServerMs: Long, serverNowMs: Long,
        localPosMs: Long, localPlaying: Boolean, msSinceLastCorrection: Long, localRate: Float = 1f,
    ): SyncAction {
        if (hostPlaying != localPlaying) return if (hostPlaying) SyncAction.Play else SyncAction.Pause
        val target = hostPosMs + if (hostPlaying) (serverNowMs - hostAtServerMs).coerceAtLeast(0) else 0
        val drift = localPosMs - target
        val mag = abs(drift)
        return when {
            mag < IGNORE_MS -> if (localRate == 1f) SyncAction.Hold else SyncAction.Speed(1f)
            // Paused players do not move, so a speed nudge never closes the gap: jump instead, or leave a tiny gap alone.
            !hostPlaying -> when {
                mag < PAUSED_SEEK_MS -> if (localRate == 1f) SyncAction.Hold else SyncAction.Speed(1f)
                msSinceLastCorrection < COOLDOWN_MS -> SyncAction.Hold
                else -> SyncAction.Seek(target)
            }
            mag >= SEEK_MS -> if (msSinceLastCorrection < COOLDOWN_MS) SyncAction.Hold else SyncAction.Seek(target)
            else -> {
                val rate = (1f - drift.sign.toFloat() * sqrt(mag / 1000f) * 0.15f).coerceIn(0.95f, 1.05f)
                if (abs(rate - localRate) < 0.005f) SyncAction.Hold else SyncAction.Speed(rate)
            }
        }
    }
}
