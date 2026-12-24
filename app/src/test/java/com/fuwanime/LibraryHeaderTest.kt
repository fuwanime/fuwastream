package com.fuwanime

import com.fuwanime.ui.library.HeaderStops
import com.fuwanime.ui.library.headerBeforeList
import com.fuwanime.ui.library.headerRest
import com.fuwanime.ui.library.headerStops
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryHeaderTest {
    private val stops = headerStops(title = 300f, switch = 144f, keepSwitch = false, pinned = false)

    @Test fun collectionKeepsOnlyItsTabs() = assertEquals(HeaderStops(min = -444f, titleGone = -300f), stops)

    @Test fun otherPagesKeepTheSwitch() = assertEquals(HeaderStops(-300f, -300f), headerStops(300f, 144f, keepSwitch = true, pinned = false))

    @Test fun selectingKeepsTheWholeHeader() = assertEquals(0f, headerBeforeList(0f, -80f, headerStops(300f, 0f, keepSwitch = false, pinned = true)), 0f)

    @Test fun scrollingDownShortensTheHeaderFirst() {
        assertEquals(-80f, headerBeforeList(0f, -80f, stops), 0f)
        assertEquals(-444f, headerBeforeList(-400f, -80f, stops), 0f)
    }

    @Test fun scrollingUpBringsBackTheSwitchButNotTheTitle() {
        assertEquals(-364f, headerBeforeList(-444f, 80f, stops), 0f)
        assertEquals(-300f, headerBeforeList(-320f, 80f, stops), 0f)
        assertEquals(-200f, headerBeforeList(-200f, 80f, stops), 0f)
    }

    @Test fun restsAtTheNearestStop() {
        assertEquals(0f, headerRest(-100f, stops), 0f)
        assertEquals(-300f, headerRest(-340f, stops), 0f)
        assertEquals(-444f, headerRest(-400f, stops), 0f)
    }
}
