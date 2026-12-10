package com.fuwanime.data.core

import uniffi.fuwa_core.MatchCandidate
import uniffi.fuwa_core.coreVersion
import uniffi.fuwa_core.normTitle as rustNormTitle
import uniffi.fuwa_core.pickMatchIndex as rustPickMatchIndex

/** The only file that touches the generated UniFFI bindings; compiled only when Rust is built. */
object RustCore : CoreBridge {
    override fun version(): String = coreVersion()

    override fun normTitle(s: String?): String = rustNormTitle(s)

    override fun pickMatchIndex(title: String, synonyms: List<String>, airedYear: Int?, candidates: List<TitleCandidate>, yearTolerance: Int): Int? =
        rustPickMatchIndex(title, synonyms, airedYear, candidates.map { MatchCandidate(it.names, it.year) }, yearTolerance)
}
