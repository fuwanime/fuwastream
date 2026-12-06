package com.fuwanime.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RefererBaseTest {
    private val compiled = "https://animekompi.sbs"
    private val moved = "https://ak.example.org"
    private fun base(url: String, override: String? = moved) = refererBaseFor(url.toHttpUrl(), compiled, override)

    @Test fun compiledHostAndItsSubdomainsGetTheCompiledBase() {
        assertEquals(compiled, base("https://animekompi.sbs/a"))
        assertEquals(compiled, base("https://v11.animekompi.sbs/api/episodes/stream"))
    }

    @Test fun oldHostAfterSwitchStillGetsItsOwnBase() {
        assertEquals(compiled, base("https://v11.animekompi.sbs/x", moved))
        assertEquals(moved, base("https://ak.example.org/x", moved))
        assertEquals(moved, base("https://v2.ak.example.org/x", moved))
    }

    @Test fun lookalikeAndForeignHostsGetNothing() {
        assertNull(base("https://evilanimekompi.sbs/x"))
        assertNull(base("https://animekompi.sbs.evil.com/x"))
        assertNull(base("https://evilak.example.org/x"))
        assertNull(base("https://other.org/x"))
    }

    @Test fun noOverrideMeansOnlyTheCompiledHost() {
        assertNull(base("https://ak.example.org/x", null))
        assertEquals(compiled, base("https://animekompi.sbs/x", null))
    }
}
