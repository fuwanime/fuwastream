package com.fuwanime

import com.fuwanime.data.SortOrder
import com.fuwanime.data.SourceError
import com.fuwanime.data.SourceException
import com.fuwanime.data.label
import com.fuwanime.data.toUiText
import com.fuwanime.util.friendlyText
import org.junit.Assert.assertEquals
import org.junit.Test

/** The shared repository no longer knows Android strings; these pin the text users saw before the move. */
class SourceErrorTextTest {
    @Test fun notFoundMapsToSameString() =
        assertEquals(R.string.common_error_anime_not_found, SourceException(SourceError.NotFound, "ak").toUiText().id)

    @Test fun streamUnavailableMapsToSameString() =
        assertEquals(R.string.common_error_stream_unavailable, SourceException(SourceError.StreamUnavailable).toUiText().id)

    @Test fun friendlyTextUsesTheMapping() =
        assertEquals(R.string.common_error_stream_unavailable, SourceException(SourceError.StreamUnavailable, "od").friendlyText().id)

    @Test fun sortLabelsUnchanged() {
        assertEquals(R.string.common_sort_popular, SortOrder.POPULAR.label)
        assertEquals(R.string.common_sort_title, SortOrder.TITLE.label)
        assertEquals(R.string.common_sort_latest, SortOrder.LATEST.label)
    }
}
