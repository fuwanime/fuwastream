package com.fuwanime

import com.fuwanime.ui.legal.THIRD_PARTY_HOSTS
import com.fuwanime.ui.legal.coversHost
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fails when code names a host the privacy policy table does not cover, or the published policy omits a table domain. */
class ThirdPartyHostsTest {
    private val url = Regex("""https?://([a-z0-9.-]+\.[a-z]{2,})""", RegexOption.IGNORE_CASE)
    private val bare = Regex(""""([a-z0-9-]+(?:\.[a-z0-9-]+)*\.(?:com|net|org|io|co|cc|ing|sbs|google|ws|id|gg|to|app|dev|me|tv))"""", RegexOption.IGNORE_CASE)

    // Not contacted: dead translator code (IsMangaChapterTranslator), the retired Comix name kept in the DoH list,
    // and "storage.com" which is a suffix filter for dynamic image hosts; "trakteer.id" is only opened in the
    // browser from the donation card, the app never contacts it. Add a reason when extending this list.
    private val ignored = setOf(
        "ismanga.com", "googleapis.com", "mailinator.com", "tempmail.com", "guerrillamail.com", "comix.ws", "storage.com",
        "example.com", "w3.org", "trakteer.id",
    )

    @Test fun everyHostInCodeIsInTheTable() {
        // The scrapers live in :core since the desktop split; the privacy table must still cover their hosts.
        val missing = (File("src/main/java").walk() + File("../core/src/commonMain").walk() + File("../core/src/jvmSharedMain").walk()).filter { it.extension == "kt" }.flatMap { f ->
            f.readLines()
                .filterNot { l -> l.trimStart().let { it.startsWith("//") || it.startsWith("*") || it.startsWith("/*") } }
                .flatMap { line -> (url.findAll(line) + bare.findAll(line)).map { it.groupValues[1].lowercase() } }
                .filterNot { h -> ignored.any { h == it || h.endsWith(".$it") } || coversHost(h) }
                .map { "${f.name}: $it" }
        }.toSet()
        assertTrue("Hosts missing from THIRD_PARTY_HOSTS (and so from the privacy policy):\n${missing.joinToString("\n")}", missing.isEmpty())
    }

    @Test fun everySourceHostIsInTheTable() {
        val sources = com.fuwanime.data.manga.testSources()
        val missing = sources.all.flatMap { s -> s.hosts.filterNot(::coversHost).map { "${s.id}: $it" } }
        assertTrue("MangaSource.hosts missing from THIRD_PARTY_HOSTS: $missing", missing.isEmpty())
    }

    @Test fun publishedPolicyListsEveryDomain() {
        val md = File("../docs/legal/privacy.md").readText()
        val absent = THIRD_PARTY_HOSTS.flatMap { it.domains }.filterNot { it in md }
        assertTrue("docs/legal/privacy.md lacks: $absent", absent.isEmpty())
    }
}
