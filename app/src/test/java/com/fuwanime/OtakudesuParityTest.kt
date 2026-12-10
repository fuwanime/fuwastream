package com.fuwanime

import com.fuwanime.data.core.CoreBridge
import com.fuwanime.data.core.KotlinCore
import com.fuwanime.data.core.NativeCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The Otakudesu golden fixtures (also used by `cargo test`) through both implementations; Kotlin is the reference. */
private object OtakudesuFixtures {
    private fun res(name: String) = javaClass.classLoader!!.getResource("otakudesu/$name")!!.readText().replace("{{BASE}}", "http://base.test")

    val ongoing = res("ongoing.html")
    val search = res("search.html")
    val detail = res("detail.html")
    val episode = res("episode.html")
    val odcdn = res("odcdn.html")
    val odstream = res("odstream.html")
    val movie = """<div class="episodelist"><ul><li><a href="/episode/film-sub-indo/">Film Subtitle Indonesia</a></li></ul></div>"""
    private val noise = listOf("", "<html></html>", "<div class=\"detpost\"><a href=\"/anime/\">x</a></div>", "class=\"mirrorstream\" <a data-content=\"%%%\">x</a>")

    /** Everything the readers produce for the fixtures, as one comparable list. */
    fun run(core: CoreBridge): List<Any?> = buildList {
        add(core.odHasNext(ongoing))
        add(core.odCards(ongoing, "ONGOING"))
        add(core.odCards(ongoing, "COMPLETED"))
        add(core.odSearchCards(search))
        add(core.odDetail(detail, "alpha-s2-sub-indo"))
        add(core.odEpisodes(detail, "alpha-s2-sub-indo"))
        add(core.odEpisodes(movie, "film"))
        add(core.odEpisodeTitle(episode))
        add(core.odMirrors(episode))
        add(core.odActions(episode))
        add(core.odDownloads(episode))
        add(core.odIframeSrc(episode))
        add(core.odDesustreamVideo(odcdn))
        add(core.odDesustreamVideo(odstream))
        add(core.odEpisodeNumber("Alpha Episode 9.5 Sub"))
        add(core.odEpisodeNumber("Movie"))
        add(core.odJsonData("""{"data":"abc"}"""))
        add(core.odJsonData("""{"data":""}"""))
        for (s in listOf("YWJj", "YQ==", "YQ", "YW Jj\n", "YQ=", "Y", "YW-j", "", "eyJpZCI6MjA4NDk3LCJpIjowLCJxIjoiNDgwcCJ9")) add(core.odDecodeBase64(s))
        for (n in noise) {
            add(core.odCards(n, "X")); add(core.odSearchCards(n)); add(core.odDetail(n, "slug")); add(core.odEpisodes(n, "slug"))
            add(core.odMirrors(n)); add(core.odActions(n)); add(core.odDownloads(n)); add(core.odIframeSrc(n)); add(core.odDesustreamVideo(n))
        }
    }

    fun expectOnKotlinAndActive() {
        // Spot checks against the fixtures' known content, so a wrong shared answer cannot pass unnoticed.
        assertEquals(listOf("od:alpha-s2-sub-indo", "od:beta-sub-indo"), KotlinCore.odCards(ongoing, "ONGOING").map { it.id })
        assertEquals(listOf("mega", "odcdn", "odstream", "blogs"), KotlinCore.odMirrors(episode).map { it.label })
        assertEquals(listOf("10", "9.5", "1"), KotlinCore.odEpisodes(detail, "alpha-s2-sub-indo").map { it.number })
        assertEquals("1", KotlinCore.odEpisodes(movie, "film")[0].number)
        assertEquals("Alpha S2 Episode 10 Subtitle Indonesia", KotlinCore.odEpisodeTitle(episode))
        assertEquals("abc", KotlinCore.odDecodeBase64("YW Jj\n"))
        assertEquals(null, KotlinCore.odDecodeBase64("YW-j"))
        assertEquals(run(KotlinCore), run(NativeCore.bridge))
    }
}

class OtakudesuCasesTest {
    @Test fun activeBridgeMatchesKotlin() = OtakudesuFixtures.expectOnKotlinAndActive()
}

/** Runs only when the host library loaded (build.yml builds it); `Assume` skips it otherwise. */
class OtakudesuParityTest {
    @Test fun rustMatchesKotlin() {
        val cause = runCatching { Class.forName("com.fuwanime.data.core.RustCore").getField("INSTANCE").get(null) as CoreBridge }
            .mapCatching { it.version() }.exceptionOrNull()
        assumeTrue("host Rust library not loaded: ${cause?.stackTraceToString()?.take(1500)}", NativeCore.available)
        assertTrue(NativeCore.bridge.version() != "kotlin")
        assertEquals(OtakudesuFixtures.run(KotlinCore), OtakudesuFixtures.run(NativeCore.bridge))
    }
}
