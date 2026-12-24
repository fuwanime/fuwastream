package com.fuwanime.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import com.fuwanime.ui.theme.LocalShelfColors
import com.fuwanime.ui.theme.ShelfColors
import com.fuwanime.ui.theme.layerScheme
import com.fuwanime.ui.theme.shelfColors

/** The boxes Home is stacked from, below the pinned shelf; each is an index into [ShelfColors.layers]. */
internal const val LAYER_TODAY = 0
internal const val LAYER_LATEST = 1
internal const val LAYER_POPULAR = 2
private const val LAYER_HERO = -1

private val LayerRadius = 32.dp
private val LayerShape = RoundedCornerShape(topStart = LayerRadius, topEnd = LayerRadius)

/** How far the first box reaches over the shelf, so the shelf shows behind its round corners. */
internal val LayerOverlap = LayerRadius

/** Room at the end of a box before the next one starts. */
private val LayerTail = 28.dp

/** The shelf darkens by up to this much while the boxes slide over it, all of it after [DimDistance]. */
private const val MAX_DIM = 0.45f
private val DimDistance = 450.dp

@Composable
private fun homeShelfColors(): ShelfColors = LocalShelfColors.current ?: MaterialTheme.colorScheme.shelfColors()

/** Keeps a touch on a bare spot of a box from reaching the shelf pinned underneath; the list still scrolls with it. */
private fun Modifier.keepTouches(): Modifier = pointerInput(Unit) {}

/** Adds Home's sections as boxes: a section that starts another layer opens a new rounded box over the one before. */
internal class HomeLayerScope(private val list: LazyListScope) {
    private var current = LAYER_HERO

    fun item(layer: Int, key: String, content: @Composable () -> Unit) {
        val below = current
        current = layer
        if (below != layer && below != LAYER_HERO) {
            list.item(key = "tail-$below", contentType = below) {
                Box(Modifier.fillMaxWidth().height(LayerTail).background(homeShelfColors().layers[below]).keepTouches())
            }
        }
        list.item(key = key, contentType = layer) { HomeLayer(layer, below, content) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeLayer(layer: Int, below: Int, content: @Composable () -> Unit) {
    val shelf = homeShelfColors()
    val scheme = MaterialTheme.colorScheme
    val colour = shelf.layers[layer]
    val box = when (below) {
        layer -> Modifier.background(colour)
        LAYER_HERO -> Modifier.background(colour, LayerShape)
        else -> Modifier.background(shelf.layers[below]).background(colour, LayerShape)
    }
    Box(Modifier.fillMaxWidth().then(box).keepTouches()) {
        MaterialTheme(
            colorScheme = remember(scheme, shelf, layer) { scheme.layerScheme(shelf, layer) },
            motionScheme = MaterialTheme.motionScheme,
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
        ) { content() }
    }
}

/** 0 at rest, [MAX_DIM] once the boxes are well over the shelf. */
internal fun heroDim(scrolled: Float, distance: Float): Float = MAX_DIM * (scrolled / distance).coerceIn(0f, 1f)

/**
 * Holds the shelf still while the list scrolls, so the boxes rise over it, and dims it as they do. Without [pin] (reduced
 * motion) it scrolls away like any other item.
 */
@Composable
internal fun Modifier.pinnedShelf(list: LazyListState, pin: Boolean): Modifier {
    val cover = homeShelfColors().layers[LAYER_LATEST]
    return layout { measurable, constraints ->
        val shelf = measurable.measure(constraints)
        layout(shelf.width, (shelf.height - LayerOverlap.roundToPx()).coerceAtLeast(0)) {
            shelf.placeWithLayer(0, 0) { translationY = if (pin) list.heroScroll() else 0f }
        }
    }.drawWithContent {
        drawContent()
        if (pin) drawRect(cover, alpha = heroDim(list.heroScroll(), DimDistance.toPx()))
    }
}

private fun LazyListState.heroScroll(): Float = if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset.toFloat() else 0f

/** What shows around the boxes: the page or the shelf behind the round corners, and the last box running on to the end. */
@Composable
internal fun Modifier.homeLayerBackdrop(list: LazyListState): Modifier {
    val shelf = homeShelfColors()
    val page = MaterialTheme.colorScheme.background
    return drawBehind {
        val hero = list.firstVisibleItemIndex == 0
        drawRect(if (hero) page else lerp(shelf.gap, shelf.layers[LAYER_LATEST], MAX_DIM))
        val last = list.layoutInfo.visibleItemsInfo.lastOrNull() ?: return@drawBehind
        val colour = shelf.layers.getOrNull(last.contentType as? Int ?: LAYER_HERO) ?: return@drawBehind
        val end = (last.offset + last.size).toFloat()
        if (end < size.height) drawRect(colour, topLeft = Offset(0f, end), size = size.copy(height = size.height - end))
    }
}

/** A list item of a box: which layer it belongs to and where it starts, in pixels from the top of the list. */
internal data class LayerSpan(val layer: Int, val top: Int)

/** The colour under [line]: each box takes over from the one before while its top edge crosses the [blend] pixels above. */
internal fun layerColourAt(line: Float, blend: Float, base: Color, layers: List<Color>, spans: List<LayerSpan>): Color {
    var colour = base
    for (span in spans) {
        val share = ((line - span.top) / blend).coerceIn(0f, 1f)
        if (share == 0f) break
        val box = layers.getOrNull(span.layer) ?: continue
        colour = if (share == 1f) box else lerp(colour, box, share)
    }
    return colour
}

/** Tells the bars above and below Home which box is passing them. Ask it while drawing, never while composing. */
@Stable
class HomeLayerTracker {
    private var list by mutableStateOf<LazyListState?>(null)

    internal fun follow(state: LazyListState) { list = state }

    internal fun release(state: LazyListState) { if (list === state) list = null }

    /** The top bar's colour: [base] over the shelf, then the box that reached it. [share] fades the effect in and out. */
    internal fun top(base: Color, layers: List<Color>, blend: Float, share: Float): Color {
        val state = list ?: return base
        return lerp(base, layerColourAt(blend, blend, base, layers, state.spans()), share)
    }

    /** The same for the fade behind the bottom bar. */
    internal fun bottom(base: Color, layers: List<Color>, blend: Float, share: Float): Color {
        val state = list ?: return base
        val end = state.layoutInfo.viewportSize.height.toFloat()
        return lerp(base, layerColourAt(end, blend, base, layers, state.spans()), share)
    }

    private fun LazyListState.spans(): List<LayerSpan> =
        layoutInfo.visibleItemsInfo.mapNotNull { item -> (item.contentType as? Int)?.let { LayerSpan(it, item.offset) } }
}

val LocalHomeLayerTracker = staticCompositionLocalOf<HomeLayerTracker?> { null }
