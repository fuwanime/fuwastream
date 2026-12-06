package com.fuwanime

import com.fuwanime.util.PerfMarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerfMarksTest {
    @Test fun endReportsElapsedOnceThenNull() {
        var now = 0L
        val seen = mutableListOf<Pair<String, Long>>()
        val marks = PerfMarks({ now }, { k, ms -> seen += k to ms })
        marks.start("reader.firstPage")
        now += 1_500_000_000L
        assertEquals(1500L, marks.end("reader.firstPage"))
        assertNull(marks.end("reader.firstPage"))
        assertNull(marks.end("never.started"))
        assertEquals(listOf("reader.firstPage" to 1500L), seen)
    }
}
