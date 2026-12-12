package com.fuwanime.data

import androidx.annotation.StringRes
import com.fuwanime.R
import com.fuwanime.util.UiText

/** The shared code reports errors and sort orders without Android resources; this is where they get their text. */
fun SourceException.toUiText(): UiText = UiText(
    when (error) {
        SourceError.NotFound -> R.string.common_error_anime_not_found
        SourceError.StreamUnavailable -> R.string.common_error_stream_unavailable
    },
)

@get:StringRes
val SortOrder.label: Int
    get() = when (this) {
        SortOrder.POPULAR -> R.string.common_sort_popular
        SortOrder.TITLE -> R.string.common_sort_title
        SortOrder.LATEST -> R.string.common_sort_latest
    }
