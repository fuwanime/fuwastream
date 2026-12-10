package com.fuwanime.data.core

import java.text.Normalizer
import kotlin.math.abs

/** One AniList candidate for title matching: every name it goes by and its year. */
data class TitleCandidate(val names: List<String>, val year: Int?)

/** Logic that has a Rust implementation. [KotlinCore] is always available and is the reference behaviour. */
interface CoreBridge {
    /** Which implementation answers: "kotlin", or the Rust crate version. */
    fun version(): String

    fun normTitle(s: String?): String

    /** Index of the first candidate that shares a normalised name with the wanted titles and fits the year, else null. */
    fun pickMatchIndex(title: String, synonyms: List<String>, airedYear: Int?, candidates: List<TitleCandidate>, yearTolerance: Int): Int?
}

object KotlinCore : CoreBridge {
    private val SEASON_WORDS = Regex("\\b(season|the|part|cour)\\b")
    private val NON_ALNUM = Regex("[^a-z0-9]")
    private val MARKS = Regex("\\p{M}+")

    override fun version(): String = "kotlin"

    override fun normTitle(s: String?): String {
        if (s.isNullOrBlank()) return ""
        val ascii = MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFKD), "").lowercase()
        return NON_ALNUM.replace(SEASON_WORDS.replace(ascii, " "), "")
    }

    override fun pickMatchIndex(title: String, synonyms: List<String>, airedYear: Int?, candidates: List<TitleCandidate>, yearTolerance: Int): Int? {
        val wanted = (listOf(title) + synonyms).map(::normTitle).filter { it.isNotEmpty() }.toSet()
        if (wanted.isEmpty()) return null
        return candidates.indexOfFirst { c ->
            c.names.map(::normTitle).any { it.isNotEmpty() && it in wanted } &&
                (airedYear == null || (c.year != null && abs(c.year - airedYear) <= yearTolerance))
        }.takeIf { it >= 0 }
    }
}
