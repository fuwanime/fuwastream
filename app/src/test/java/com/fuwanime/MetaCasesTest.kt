package com.fuwanime

import com.fuwanime.data.core.CoreBridge
import com.fuwanime.data.core.KotlinCore
import com.fuwanime.data.core.NativeCore
import com.fuwanime.data.core.TitleCandidate
import com.squareup.moshi.Moshi
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** rust/fuwa-core/tests/meta_cases.json is also run by `cargo test`; Kotlin is the reference behaviour. */
private object MetaCases {
    @Suppress("UNCHECKED_CAST")
    private val doc = Moshi.Builder().build().adapter(Any::class.java)
        .fromJson(File("../rust/fuwa-core/tests/meta_cases.json").readText()) as Map<String, Any?>

    class Match(val title: String, val synonyms: List<String>, val airedYear: Int?, val tolerance: Int, val candidates: List<TitleCandidate>, val expected: Int?)

    @Suppress("UNCHECKED_CAST")
    val norm = (doc["norm"] as List<Map<String, String>>).map { it["in"]!! to it["out"]!! }

    @Suppress("UNCHECKED_CAST")
    val match = (doc["match"] as List<Map<String, Any?>>).map { m ->
        Match(
            m["title"] as String, m["synonyms"] as List<String>, (m["airedYear"] as Double?)?.toInt(), (m["tolerance"] as Double).toInt(),
            (m["candidates"] as List<Map<String, Any?>>).map { TitleCandidate(it["names"] as List<String>, (it["year"] as Double?)?.toInt()) },
            (m["expected"] as Double?)?.toInt(),
        )
    }

    fun check(core: CoreBridge) {
        for ((input, out) in norm) assertEquals("norm \"$input\"", out, core.normTitle(input))
        assertEquals("", core.normTitle(null))
        for (m in match) {
            assertEquals("match \"${m.title}\"", m.expected, core.pickMatchIndex(m.title, m.synonyms, m.airedYear, m.candidates, m.tolerance))
        }
    }
}

class MetaCasesTest {
    @Test fun tableHasEnoughCases() = assertTrue(MetaCases.norm.size >= 30 && MetaCases.match.size >= 15)

    @Test fun kotlinMatchesTable() = MetaCases.check(KotlinCore)

    @Test fun activeBridgeMatchesTable() = MetaCases.check(NativeCore.bridge)
}

/** Runs only when the host library loaded (build.yml builds it); `Assume` skips it otherwise. */
class MetaParityTest {
    @Test fun rustMatchesKotlin() {
        val cause = runCatching { Class.forName("com.fuwanime.data.core.RustCore").getField("INSTANCE").get(null) as CoreBridge }
            .mapCatching { it.version() }.exceptionOrNull()
        assumeTrue("host Rust library not loaded: ${cause?.stackTraceToString()?.take(1500)}", NativeCore.available)
        MetaCases.check(NativeCore.bridge)
        for ((input, _) in MetaCases.norm) assertEquals(KotlinCore.normTitle(input), NativeCore.bridge.normTitle(input))
    }
}
