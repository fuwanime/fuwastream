package com.fuwanime.data.manga

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaDnsTest {
    private val domains = testSources().dohDomains

    @Test fun blockedMangaHostsUseDoh() {
        assertTrue(needsDoh("api.shngm.io", domains))
        assertTrue(needsDoh("assets.shngm.id", domains))
        assertTrue(needsDoh("komiku.to", domains))
        assertTrue(needsDoh("komiku.org", domains))
        assertTrue(needsDoh("rawkuma.net", domains))
        assertTrue(needsDoh("cdn.rawkuma.com", domains))
    }

    @Test fun otherHostsUseTheSystemResolver() {
        assertFalse(needsDoh("mangapark.cc", domains))
        assertFalse(needsDoh("comix.ws", domains))
        assertFalse(needsDoh("api.comix.ws", domains))
        assertFalse(needsDoh("xyz-api.animein.net", domains))
        assertFalse(needsDoh("evilshngm.io", domains))
    }
}
