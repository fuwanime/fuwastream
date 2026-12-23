package com.fuwanime

import android.app.Application
import android.graphics.Rect
import com.fuwanime.data.manga.RecognizedBlock
import com.fuwanime.data.manga.TranslatedBlock
import com.fuwanime.data.manga.groupBubbleBlocks
import com.fuwanime.data.manga.sameBubble
import com.fuwanime.data.manga.widenNarrowBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Vertical-text bubbles arrive from OCR as one block per column. Translating each column on its own
 * produced the unreadable "AKU / AKAN / AKU / AKAN" stacks, so columns of one bubble must be merged
 * into a single block before translation and split bubbles must stay apart.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MangaTranslationBubbleTest {
    private fun block(text: String, left: Int, top: Int, right: Int, bottom: Int) =
        RecognizedBlock(text, Rect(left, top, right, bottom), 0xFFFFFFFF.toInt(), 0xFF000000.toInt())

    @Test fun columnsOfOneBubbleAreMerged() {
        // A tall bubble split into three vertical columns, right-to-left Japanese order.
        val blocks = listOf(
            block("AKU", 300, 100, 340, 400),
            block("AKAN", 250, 100, 290, 400),
            block("AKU", 200, 100, 240, 400),
        )
        val merged = groupBubbleBlocks(blocks, "ja")
        assertEquals(1, merged.size)
        assertEquals("AKU AKAN AKU", merged.single().text)
        assertEquals(Rect(200, 100, 340, 400), merged.single().rect)
    }

    @Test fun stackedLinesOfOneBubbleAreMerged() {
        val blocks = listOf(
            block("SE-SUATU HAL", 100, 100, 400, 140),
            block("YANG SAMA", 100, 150, 400, 190),
        )
        val merged = groupBubbleBlocks(blocks, "en")
        assertEquals(1, merged.size)
        assertEquals("SE-SUATU HAL YANG SAMA", merged.single().text)
    }

    @Test fun separateBubblesStaySeparate() {
        val blocks = listOf(
            block("First bubble", 100, 100, 300, 180),
            block("Second bubble", 100, 900, 300, 980),
            block("Third bubble", 600, 100, 800, 180),
        )
        assertEquals(3, groupBubbleBlocks(blocks, "en").size)
    }

    @Test fun bubbleOnThePageEdgeDoesNotSwallowItsNeighbour() {
        val blocks = listOf(
            block("Left", 40, 300, 200, 380),
            block("Right", 210, 300, 380, 380),
        )
        assertEquals(2, groupBubbleBlocks(blocks, "en").size)
    }

    @Test fun sameBubbleRejectsDistantBlocks() {
        val a = Rect(100, 100, 300, 200)
        assertTrue(sameBubble(a, Rect(120, 210, 280, 260)))
        assertFalse(sameBubble(a, Rect(120, 500, 280, 560)))
    }

    @Test fun emptyAndSingleInputsPassThrough() {
        assertTrue(groupBubbleBlocks(emptyList(), "en").isEmpty())
        val one = listOf(block("Solo", 10, 10, 90, 60))
        assertEquals(one, groupBubbleBlocks(one, "en"))
    }

    // ---------- vertical column widening ----------

    private fun translated(left: Float, top: Float, right: Float, bottom: Float) =
        TranslatedBlock(left, top, right, bottom, "text", 0xFFFFFFFF.toInt(), 0xFF000000.toInt())

    @Test fun narrowColumnGetsWidenedIntoFreeSpace() {
        val column = translated(0.40f, 0.10f, 0.45f, 0.40f) // 50x300 px on a 1000x1000 page
        val widened = widenNarrowBlock(column, listOf(column), 1000f, 1000f)
        assertTrue(widened.right - widened.left > column.right - column.left)
        // Never a giant white box: at most half the page width.
        assertTrue((widened.right - widened.left) <= 0.5f + 1e-4f)
    }

    @Test fun wideningStopsAtANeighbour() {
        val column = translated(0.40f, 0.10f, 0.45f, 0.40f)
        val neighbour = translated(0.60f, 0.10f, 0.95f, 0.40f)
        val widened = widenNarrowBlock(column, listOf(column, neighbour), 1000f, 1000f)
        assertTrue("must not cover the neighbour", widened.right <= neighbour.left + 1e-4f)
        assertTrue(widened.right > column.right)
    }

    @Test fun wideBlockIsLeftAlone() {
        val bubble = translated(0.10f, 0.10f, 0.60f, 0.30f)
        assertEquals(bubble, widenNarrowBlock(bubble, listOf(bubble), 1000f, 1000f))
    }

    @Test fun wideningNeverLeavesThePage() {
        val column = translated(0.0f, 0.10f, 0.04f, 0.40f)
        val widened = widenNarrowBlock(column, listOf(column), 1000f, 1000f)
        assertTrue(widened.left >= 0f)
        assertTrue(widened.right <= 1f)
    }
}
