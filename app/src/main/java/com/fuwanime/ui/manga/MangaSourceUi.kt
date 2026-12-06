package com.fuwanime.ui.manga

import androidx.annotation.StringRes
import com.fuwanime.R
import com.fuwanime.data.manga.MANGA_SOURCE_IDS

private class SourceUi(val label: String, @StringRes val credit: Int, @StringRes val reader: Int)

// Keyed by registry id; adding a source adds one row here.
private val SOURCE_UI = mapOf(
    "sh" to SourceUi("Shinigami", R.string.manga_credit_shinigami, R.string.manga_reader_source_shinigami),
    "km" to SourceUi("Komiku", R.string.manga_credit_komiku, R.string.manga_reader_source_komiku),
    "wt" to SourceUi("WEBTOON", R.string.manga_credit_webtoon, R.string.manga_reader_source_webtoon),
    "kk" to SourceUi("MangaKakalot", R.string.manga_credit_kakamanga, R.string.manga_reader_source_kakamanga),
    "mp" to SourceUi("MangaPark", R.string.manga_credit_mangapark, R.string.manga_reader_source_mangapark),
    "rk" to SourceUi("Rawkuma", R.string.manga_credit_rawkuma, R.string.manga_reader_source_rawkuma),
)

private fun ui(anyId: String): SourceUi? = SOURCE_UI[MANGA_SOURCE_IDS.firstOrNull { anyId.startsWith("$it:") }]

/** Display name of the source owning a manga or chapter id; MangaPark for an unknown id (legacy default). */
fun sourceLabel(anyId: String): String = (ui(anyId) ?: SOURCE_UI.getValue("mp")).label

/** "Data and images from ..." line under the info table. */
@StringRes fun creditRes(anyId: String): Int = (ui(anyId) ?: SOURCE_UI.getValue("mp")).credit

/** Short source label in the reader, or null when the id belongs to no source. */
@StringRes fun readerLabelRes(anyId: String): Int? = ui(anyId)?.reader
