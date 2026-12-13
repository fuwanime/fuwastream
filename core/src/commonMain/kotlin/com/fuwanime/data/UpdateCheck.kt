package com.fuwanime.data

/**
 * True when [candidate] is a newer release than [current].
 * - "build-N" vs "build-M": numeric comparison.
 * - "vX.Y.Z" vs "vA.B.C": SemVer numerical comparison; a "-suffix" is ignored.
 * - "vX.Y.Z" vs "build-N": always offered as an update (SemVer migration).
 * - Downgrades, identical tags, or unknown tag formats return false.
 */
fun isNewerRelease(candidate: String, current: String): Boolean {
    fun build(tag: String) = tag.removePrefix("build-").takeIf { tag.startsWith("build-") }?.toIntOrNull()
    // CI builds carry a pre-release suffix ("v2.1.0-ci.105"); they rank as the release they were built after.
    fun version(tag: String) = tag.takeIf { it.startsWith("v") }?.drop(1)?.substringBefore('-')?.split('.')?.map { it.toIntOrNull() ?: return null }

    val cBuild = build(candidate)
    val curBuild = build(current)
    if (cBuild != null && curBuild != null) return cBuild > curBuild

    val cVer = version(candidate)
    val curVer = version(current)
    if (cVer != null && curVer != null) {
        for (i in 0 until maxOf(cVer.size, curVer.size)) {
            val a = cVer.getOrElse(i) { 0 }
            val b = curVer.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    // SemVer transition: any valid SemVer release (vX.Y.Z) is newer than legacy build-N releases.
    if (cVer != null && curBuild != null) return true

    return false
}
