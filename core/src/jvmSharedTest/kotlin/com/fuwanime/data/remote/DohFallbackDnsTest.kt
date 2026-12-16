package com.fuwanime.data.remote

import java.net.InetAddress
import java.net.UnknownHostException
import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DohFallbackDnsTest {
    @Test fun parsesAAndSkipsCname() {
        val raw = """
            {"Status":0,"Answer":[
              {"type":5,"TTL":300,"data":"alias.example.com."},
              {"type":1,"TTL":180,"data":"104.21.23.124"},
              {"type":1,"TTL":300,"data":"172.67.211.21"}
            ]}
        """.trimIndent()
        val res = DohFallbackDns.parseDohJson(raw)
        assertNotNull(res)
        assertEquals(listOf("104.21.23.124", "172.67.211.21"), res!!.ips)
        assertEquals(180, res.ttlSeconds)
    }

    @Test fun returnsNullOnNonZeroStatus() {
        assertNull(DohFallbackDns.parseDohJson("""{"Status":3,"Answer":[]}"""))
    }

    @Test fun alwaysDohDomainsBypassBrokenSystemDns() {
        val failingSystem = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = throw UnknownHostException(hostname)
        }
        val dns = DohFallbackDns(
            systemDns = failingSystem,
            dohLookup = { host, _ ->
                if (host == "api.fuwanime.cyou") DohFallbackDns.DohResult(listOf("104.21.23.124"), 300) else null
            },
        )
        val ips = dns.lookup("api.fuwanime.cyou")
        assertEquals(listOf("104.21.23.124"), ips.map { it.hostAddress })
    }

    @Test fun fallsBackToDohWhenSystemThrowsUnknownHost() {
        val failingSystem = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = throw UnknownHostException(hostname)
        }
        val dns = DohFallbackDns(
            alwaysDohDomains = emptySet(),
            systemDns = failingSystem,
            dohLookup = { _, _ -> DohFallbackDns.DohResult(listOf("1.2.3.4"), 300) },
        )
        val ips = dns.lookup("otakudesu.show")
        assertEquals(listOf("1.2.3.4"), ips.map { it.hostAddress })
    }
}

