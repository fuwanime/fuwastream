package com.fuwanime.ui.legal

/** The onboarding flags in the settings store; null means never written. */
data class Onboarding(val firstRunDone: Boolean?, val lastSeenVersionCode: Int?)

/** Which of the three first-run steps is on screen: content, backup folder, notifications. */
data class FirstRunState(val step: Int = 0) {
    val isLast get() = step == STEPS - 1
    fun next() = copy(step = (step + 1).coerceAtMost(STEPS - 1))
    fun back() = copy(step = (step - 1).coerceAtLeast(0))

    companion object { const val STEPS = 3 }
}

/** True for an install that confirmed its age before onboarding existed: it must skip the first run. */
fun isExistingInstall(ageConfirmed: Boolean, firstRunDone: Boolean?, lastSeenVersionCode: Int?): Boolean =
    ageConfirmed && firstRunDone == null && lastSeenVersionCode == null

/** After the age gate, once, for a fresh install only. [migrateExistingInstall] has already run for upgrades. */
fun shouldShowFirstRun(ageConfirmed: Boolean, firstRunDone: Boolean?, lastSeenVersionCode: Int?): Boolean =
    ageConfirmed && firstRunDone != true && lastSeenVersionCode == null

enum class WhatsNewAction { None, Show, SilentMark }

/** A fresh install just finished the first run: remember the version, show nothing. An upgrade shows it once. */
fun whatsNewAction(current: Int, lastSeen: Int?, fresh: Boolean): WhatsNewAction = when {
    fresh -> WhatsNewAction.SilentMark
    lastSeen == null || current > lastSeen -> WhatsNewAction.Show
    else -> WhatsNewAction.None
}
