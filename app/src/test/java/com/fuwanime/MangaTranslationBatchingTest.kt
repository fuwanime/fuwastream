package com.fuwanime

import com.fuwanime.data.manga.MAX_BLOCKS_PER_BATCH
import com.fuwanime.data.manga.MAX_CHARS_PER_BATCH
import com.fuwanime.data.manga.parseTranslateBatch
import com.fuwanime.data.manga.parseTranslateSingle
import com.fuwanime.data.manga.translateBatchUrl
import com.fuwanime.data.manga.translateBatches
import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The batched translate request must never drop, duplicate or reorder a recognised block.
 * Robolectric is required because the JSON parsing runs against the real org.json implementation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MangaTranslationBatchingTest {
    @Test fun shortPageFitsInOneBatch() {
        val blocks = List(6) { "line $it" }
        assertEquals(listOf(blocks), translateBatches(blocks))
    }

    @Test fun blockCountIsCapped() {
        val blocks = List(MAX_BLOCKS_PER_BATCH * 2 + 3) { "b$it" }
        val batches = translateBatches(blocks)
        assertEquals(3, batches.size)
        assertTrue(batches.all { it.size <= MAX_BLOCKS_PER_BATCH })
        assertEquals(blocks, batches.flatten())
    }

    @Test fun characterBudgetSplitsWithoutLosingOrder() {
        val block = "x".repeat(MAX_CHARS_PER_BATCH / 3)
        val blocks = List(7) { block }
        val batches = translateBatches(blocks)
        assertTrue(batches.size > 1)
        assertTrue(batches.all { b -> b.sumOf { it.length } <= MAX_CHARS_PER_BATCH })
        assertEquals(blocks, batches.flatten())
    }

    @Test fun singleOversizedBlockStillTravelsAlone() {
        val huge = "y".repeat(MAX_CHARS_PER_BATCH * 3)
        val blocks = listOf("a", huge, "b")
        val batches = translateBatches(blocks)
        assertEquals(blocks, batches.flatten())
        assertTrue(batches.any { it == listOf(huge) })
    }

    @Test fun emptyInputProducesNoRequest() {
        assertTrue(translateBatches(emptyList()).isEmpty())
    }

    @Test fun batchUrlCarriesOneQueryPerBlock() {
        val url = translateBatchUrl(listOf("Good morning", "See you tomorrow"), "ja")
        assertEquals("dict-chrome-ex", url.queryParameter("client"))
        assertEquals("ja", url.queryParameter("sl"))
        assertEquals("id", url.queryParameter("tl"))
        assertEquals(listOf("Good morning", "See you tomorrow"), url.queryParameterValues("q"))
    }

    @Test fun batchAnswerMapsOneStringPerBlock() {
        val body = """["Selamat pagi","Sampai besok","Dimana stasiunnya?"]"""
        assertEquals(listOf("Selamat pagi", "Sampai besok", "Dimana stasiunnya?"), parseTranslateBatch(body))
    }

    @Test fun batchAnswerKeepsEmptySlotsAligned() {
        val body = """["", "Hai"]"""
        assertEquals(listOf("", "Hai"), parseTranslateBatch(body))
    }

    @Test fun singleAnswerJoinsSentenceSegments() {
        val body = """[[["Selamat pagi. ","Good morning. ",null,null,10],["Cuacanya bagus.","Nice weather.",null,null,3]],null,"en"]"""
        assertEquals("Selamat pagi. Cuacanya bagus.", parseTranslateSingle(body))
    }

    @Test fun singleAnswerWithoutSegmentsIsEmpty() {
        assertEquals("", parseTranslateSingle("""[null,null,"en"]"""))
    }
}
