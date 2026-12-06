package com.fuwanime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Hosts that carry the update, account and token traffic must never be reachable over http://. */
class NetworkSecurityConfigTest {
    private fun parse(path: String) =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path)).documentElement

    private val httpsOnly = listOf(
        "github.com", "githubusercontent.com", "api.github.com", "mangatranslate.com",
        "akunlama.com", "anilist.co", "googleapis.com", "youtube.com", "dailymotion.com",
    )

    @Test
    fun baseConfig_keepsCleartextForThirdPartyCatalogues() {
        val base = parse("src/main/res/xml/network_security_config.xml").getElementsByTagName("base-config").item(0) as Element
        assertEquals("true", base.getAttribute("cleartextTrafficPermitted"))
    }

    @Test
    fun sensitiveDomains_areHttpsOnlyWithSubdomains() {
        val configs = parse("src/main/res/xml/network_security_config.xml").getElementsByTagName("domain-config")
        val blocked = mutableMapOf<String, String>()
        for (i in 0 until configs.length) {
            val cfg = configs.item(i) as Element
            if (cfg.getAttribute("cleartextTrafficPermitted") != "false") continue
            val domains = cfg.getElementsByTagName("domain")
            for (j in 0 until domains.length) {
                val d = domains.item(j) as Element
                blocked[d.textContent.trim()] = d.getAttribute("includeSubdomains")
            }
        }
        httpsOnly.forEach { host ->
            assertTrue("$host must be in a cleartext=false domain-config", host in blocked)
            assertEquals("$host must include subdomains", "true", blocked[host])
        }
    }

    @Test
    fun manifest_usesConfigAndNoLongerSetsUsesCleartextTraffic() {
        val app = parse("src/main/AndroidManifest.xml").getElementsByTagName("application").item(0) as Element
        val ns = "http://schemas.android.com/apk/res/android"
        assertEquals("@xml/network_security_config", app.getAttributeNS(ns, "networkSecurityConfig"))
        assertFalse(app.hasAttributeNS(ns, "usesCleartextTraffic"))
    }
}
