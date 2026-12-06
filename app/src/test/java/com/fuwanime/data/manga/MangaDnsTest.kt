package com.fuwanime.data.manga

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import okhttp3.Dns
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

    private fun resp(type: Int, ip: String, ttl: Int = 300) = DohResponse(0, listOf(DohAnswer(type, ttl, ip)))
    private fun dns(includeIpv6: Boolean = true, query: (String, Int) -> DohResponse?) =
        MangaDns({ domains }, fallback = Dns { error("fallback used") }, includeIpv6 = includeIpv6, query = query)

    @Test fun lookupMergesAAndAaaaWithIpv4First() {
        val ips = dns { _, t -> if (t == 1) resp(1, "1.2.3.4") else resp(28, "2001:db8::1") }.lookup("komiku.org")
        assertEquals(listOf("1.2.3.4", "2001:db8:0:0:0:0:0:1"), ips.map { it.hostAddress })
    }

    @Test fun aaaaFailureIsIgnored() {
        val ips = dns { _, t -> if (t == 1) resp(1, "1.2.3.4") else error("boom") }.lookup("komiku.org")
        assertEquals(listOf("1.2.3.4"), ips.map { it.hostAddress })
    }

    @Test fun aSlowAaaaDoesNotHoldBackTheAAnswer() {
        val start = System.nanoTime()
        val ips = dns { _, t -> if (t == 1) resp(1, "1.2.3.4") else { Thread.sleep(3_000); resp(28, "2001:db8::1") } }.lookup("komiku.org")
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(listOf("1.2.3.4"), ips.map { it.hostAddress })
        assertTrue("took $ms ms", ms < 1_500)
    }

    @Test fun ipv4OnlyWhenFlagOff() {
        val types = java.util.Collections.synchronizedList(mutableListOf<Int>())
        dns(includeIpv6 = false) { _, t -> types += t; resp(1, "1.2.3.4") }.lookup("komiku.org")
        assertEquals(listOf(1), types)
    }

    @Test fun mergeKeepsWorkingFamily() {
        assertEquals(listOf("2001:db8::1"), dohAddresses(mergeDoh(DohResponse(3), resp(28, "2001:db8::1"))!!))
        assertEquals(null, mergeDoh(null, null))
    }
}
