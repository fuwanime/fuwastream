package com.fuwanime

import com.fuwanime.data.remote.RajadonghuaId
import com.fuwanime.data.remote.isRajadonghuaId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RajadonghuaIdTest {
    @Test
    fun animeIdCarriesOnlyTheSlug() {
        val id = RajadonghuaId.anime("tales-of-herding-gods")
        assertEquals("rjd:tales-of-herding-gods", id)
        assertTrue(isRajadonghuaId(id))
        assertEquals(Triple("tales-of-herding-gods", null, null), RajadonghuaId.parts(id))
    }

    @Test
    fun episodeIdCarriesNumberAndUuid() {
        val id = RajadonghuaId.episode("a-show", "12", "uuid-123")
        assertEquals("rjd:a-show:12:uuid-123", id)
        assertEquals(Triple("a-show", "12", "uuid-123"), RajadonghuaId.parts(id))
    }

    @Test
    fun foreignAndBrokenIdsDoNotParse() {
        assertFalse(isRajadonghuaId("kr:1/slug"))
        assertNull(RajadonghuaId.parts("kr:1/slug"))
        assertNull(RajadonghuaId.parts("rjd:"))
        assertNull(RajadonghuaId.parts("rjd:a:b"))
    }
}
