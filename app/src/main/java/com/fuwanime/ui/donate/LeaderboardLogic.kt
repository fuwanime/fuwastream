package com.fuwanime.ui.donate

import java.text.NumberFormat
import java.util.Locale

/** Period ids understood by GET /api/v1/donate/leaderboard. */
const val PERIOD_ALL = "all"
const val PERIOD_MONTH = "month"
const val PERIOD_WEEK = "week"

/** Initials in the round avatar: first letters of at most two words, upper-cased ("Aku atming kau member" -> "AA"). */
fun donorInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return "?"
    return words.take(2).joinToString("") { it.first().uppercase() }
}

/** Rupiah amount in the app language: "Rp 105.000" (id) or "Rp 105,000" (en). */
fun formatRupiah(amount: Long, locale: Locale): String {
    val nf = NumberFormat.getIntegerInstance(locale)
    nf.isGroupingUsed = true
    return "Rp ${nf.format(amount)}"
}

/** Goal progress clamped to 0f..1f, so a zero target or collected > target cannot break the bar. */
fun goalProgress(collected: Long, target: Long): Float {
    if (target <= 0) return 0f
    return (collected.toDouble() / target).coerceIn(0.0, 1.0).toFloat()
}
