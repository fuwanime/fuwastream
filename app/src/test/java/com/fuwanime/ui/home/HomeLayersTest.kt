package com.fuwanime.ui.home

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HomeLayersTest {
    private val base = Color(0xFF522759)
    private val layers = listOf(Color(0xFF4A2054), Color(0xFF2F1539), Color(0xFF1F3346))

    private fun topBar(vararg spans: LayerSpan) = layerColourAt(line = 100f, blend = 100f, base = base, layers = layers, spans = spans.toList())

    @Test fun barKeepsItsColourOverTheShelf() {
        assertEquals(base, topBar(LayerSpan(-1, 0), LayerSpan(LAYER_TODAY, 600), LayerSpan(LAYER_LATEST, 900)))
        assertEquals(base, topBar())
    }

    @Test fun barTakesTheColourOfTheBoxThatReachedIt() {
        assertEquals(layers[LAYER_TODAY], topBar(LayerSpan(-1, -600), LayerSpan(LAYER_TODAY, 0), LayerSpan(LAYER_LATEST, 300)))
        assertEquals(layers[LAYER_LATEST], topBar(LayerSpan(LAYER_TODAY, -300), LayerSpan(LAYER_LATEST, -20), LayerSpan(LAYER_POPULAR, 500)))
        assertEquals(layers[LAYER_POPULAR], topBar(LayerSpan(LAYER_POPULAR, -800), LayerSpan(LAYER_POPULAR, 200)))
    }

    @Test fun barFadesWhileABoxArrives() {
        val halfway = topBar(LayerSpan(-1, -500), LayerSpan(LAYER_TODAY, 50), LayerSpan(LAYER_LATEST, 300))
        assertNotEquals(base, halfway)
        assertNotEquals(layers[LAYER_TODAY], halfway)
    }

    @Test fun unknownLayersAreSkipped() {
        assertEquals(base, layerColourAt(100f, 100f, base, emptyList(), listOf(LayerSpan(LAYER_TODAY, 0))))
    }

    @Test fun shelfDimsUpToALimit() {
        assertEquals(0f, heroDim(0f, 450f), 0f)
        assertEquals(0.225f, heroDim(225f, 450f), 0.001f)
        assertEquals(0.45f, heroDim(2000f, 450f), 0.001f)
    }
}
