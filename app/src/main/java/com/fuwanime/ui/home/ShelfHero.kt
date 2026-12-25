package com.fuwanime.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuwanime.R
import com.fuwanime.ui.components.NetImage
import com.fuwanime.ui.components.ProgressLine
import com.fuwanime.ui.components.SkeletonBox
import com.fuwanime.ui.motion.LocalReduceMotion
import com.fuwanime.ui.motion.Motion
import com.fuwanime.ui.motion.pressScale
import com.fuwanime.ui.motion.sharedKey
import com.fuwanime.ui.theme.LocalShelfColors
import com.fuwanime.ui.theme.ShelfColors
import com.fuwanime.ui.theme.lightRunsOn
import com.fuwanime.ui.theme.rememberAnimeSeed
import com.fuwanime.ui.theme.shelfColors
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One case on the hero shelf, already worded for the screen that shows it. */
@Immutable
data class ShelfItem(
    /** Unique on the shelf. */
    val key: String,
    val title: String,
    val poster: String,
    /** Short label on the cover, e.g. "#1 musim ini". */
    val label: String,
    val meta: String,
    /** What is new about the title right now, e.g. "Ep 12 · 2 jam lalu"; null when there is nothing to tell. */
    val note: String? = null,
    val action: String,
    val actionIcon: ImageVector = Icons.Rounded.PlayArrow,
    /** Watched part of the episode (0..1); null for titles not started. */
    val progress: Float? = null,
    /** Shared-element key of the cover; null when it flies nowhere. */
    val sharedKey: String? = null,
    /** Null hides the favourite button. */
    val favorite: Boolean? = null,
)

private const val ADVANCE_MS = 6_000L
private const val COVER_RATIO = 0.7f
private val SpineWidth = 48.dp
private val CaseGap = 10.dp
private val ShelfTop = 14.dp
/** How far the shade under the cases reaches down before the stage has its own colour again. */
private val FloorDepth = 24.dp
/** The same for the light from the wall, which needs more room to fade without a visible end. */
private val LightDepth = 80.dp
private val StageShape = RoundedCornerShape(40.dp)
// Its lower edge runs on under the box that covers it.
private val CoveredStageShape = RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp)

// On Home the stage ends in round corners of its own, clear of the first box below. The room between the two is wider
// than any space inside them, so they read as two parts.
private val StageEndShape = RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp)
private val StageGap = 40.dp

// The hinge side stays tighter than the free side, so a turning case reads as one solid object.
private val CoverShape = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp)
private val SpineShape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 6.dp, bottomEnd = 6.dp)

/** Live TalkBack state: true while touch exploration is on. */
@Composable
internal fun rememberTouchExplorationOn(): Boolean {
    val am = LocalContext.current.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
    var on by remember { mutableStateOf(am.isTouchExplorationEnabled) }
    DisposableEffect(am) {
        val l = android.view.accessibility.AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        am.addTouchExplorationStateChangeListener(l)
        onDispose { am.removeTouchExplorationStateChangeListener(l) }
    }
    return on
}

/**
 * Featured shelf: titles stand as cases with their spines out, and the selected one turns to show its cover. Drag or
 * tap a spine to browse, tap the cover or the button to open. Only layer properties change while it moves, so the
 * cases are not recomposed per frame.
 */
@Composable
fun ShelfHero(
    items: List<ShelfItem>,
    onOpen: (Int) -> Unit,
    modifier: Modifier = Modifier,
    autoAdvance: Boolean = false,
    onToggleFavorite: (Int) -> Unit = {},
    /** How much of the stage continues under a box that overlaps it; the content stays clear of it. */
    underlap: Dp = 0.dp,
) {
    if (items.isEmpty()) return
    val count = items.size
    val loops = shelfLoops(count)
    // The place on the shelf, not the item: a looping shelf counts on past its last case.
    var slot by rememberSaveable { mutableIntStateOf(0) }
    val current = shelfIndex(count, slot)
    val position = remember { Animatable(slot.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val talkBackOn = rememberTouchExplorationOn()

    // A refresh can bring more or fewer titles; the place then starts again from the item it stands for.
    LaunchedEffect(count) {
        slot = shelfIndex(count, slot)
        position.snapTo(slot.toFloat())
    }

    fun settle(target: Int, velocity: Float = 0f) {
        slot = target
        scope.launch {
            if (reduceMotion) {
                position.snapTo(target.toFloat())
            } else {
                position.animateTo(target.toFloat(), spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), velocity)
            }
        }
    }

    if (autoAdvance) {
        // Keyed on the selection too, so a title the user just picked always gets its full time.
        LaunchedEffect(count, slot, dragging, talkBackOn, reduceMotion) {
            if (heroAutoAdvance(count, dragging, talkBackOn, reduceMotion)) {
                delay(ADVANCE_MS)
                settle(if (loops) slot + 1 else (slot + 1) % count)
            }
        }
    }

    val config = LocalConfiguration.current
    val coverWidth = shelfCoverWidthDp(config.screenWidthDp, config.screenHeightDp).dp
    val coverHeight = coverWidth / COVER_RATIO
    val density = LocalDensity.current
    val caseSize = remember(coverWidth, density) { with(density) { ShelfSize(coverWidth.toPx(), SpineWidth.toPx(), CaseGap.toPx()) } }
    // One case further per this much drag: close to how far the shelf itself slides between two cases.
    val step = caseSize.cover * 0.6f
    val flick = with(density) { 400.dp.toPx() }
    var dragStart by remember { mutableIntStateOf(slot) }
    val dragState = rememberDraggableState { delta ->
        scope.launch {
            val next = (position.value - delta / step).coerceIn(dragStart - 1f, dragStart + 1f)
            position.snapTo(if (loops) next else next.coerceIn(-0.12f, count - 1 + 0.12f))
        }
    }

    ShelfStage(modifier, underlap) {
        // Not clipped: a turning case comes forward and reaches a little past its own height.
        Box(
            Modifier
                .fillMaxWidth()
                .shelfWall()
                .padding(top = ShelfTop)
                .height(coverHeight)
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    enabled = count > 1,
                    onDragStarted = {
                        dragStart = slot
                        dragging = true
                    },
                    onDragStopped = { velocity ->
                        dragging = false
                        settle(shelfSettle(count, dragStart, position.value, velocity, flick), -velocity / step)
                    },
                )
                .selectableGroup(),
            contentAlignment = Alignment.Center,
        ) {
            items.forEachIndexed { index, item ->
                key(item.key) {
                    ShelfCase(
                        item = item,
                        index = index,
                        count = count,
                        selected = index == current,
                        position = { position.value },
                        caseSize = caseSize,
                        coverModifier = Modifier.size(coverWidth, coverHeight),
                        spineModifier = Modifier.size(SpineWidth, coverHeight),
                        spineLength = coverHeight,
                        onSelect = { settle(shelfSlot(count, index, position.value)) },
                        onOpen = { onOpen(index) },
                    )
                }
            }
        }
        val hasNotes = items.any { it.note != null }
        StageFront(underlap) {
            Crossfade(
                current,
                animationSpec = if (reduceMotion) tween(0) else tween(Motion.Short),
                label = "shelfInfo",
            ) { shown ->
                items.getOrNull(shown)?.let { item ->
                    ShelfInfo(item, hasNotes, onOpen = { onOpen(shown) }, onToggleFavorite = { onToggleFavorite(shown) })
                }
            }
        }
    }
}

@Composable
private fun currentShelfColors(): ShelfColors = LocalShelfColors.current ?: MaterialTheme.colorScheme.shelfColors()

/** The rounded colour block the shelf stands in. */
@Composable
private fun ShelfStage(modifier: Modifier = Modifier, underlap: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    val shelf = currentShelfColors()
    val covered = underlap > 0.dp
    Column(
        modifier.fillMaxWidth().clip(if (covered) CoveredStageShape else StageShape)
            .background(shelf.stage)
            .padding(bottom = if (covered) 0.dp else 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/**
 * The text and buttons in front of the cases. With an [underlap] the stage ends here and the plain gap follows. Only this
 * part has the gap's colour under it: anywhere else it would show through along the stage's round top corners.
 */
@Composable
private fun StageFront(underlap: Dp, content: @Composable ColumnScope.() -> Unit) {
    val shelf = currentShelfColors()
    val covered = underlap > 0.dp
    Box(if (covered) Modifier.fillMaxWidth().background(shelf.gap).padding(bottom = StageGap + underlap) else Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth()
                .then(if (covered) Modifier.background(shelf.stage, StageEndShape) else Modifier)
                .shelfFloor()
                .padding(bottom = if (covered) 14.dp else 0.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

/** The light on the wall behind the cases: it starts as the stage and changes only on its way down to the floor. */
@Composable
private fun Modifier.shelfWall(): Modifier {
    val shelf = currentShelfColors()
    return background(Brush.verticalGradient(listOf(shelf.stage, shelf.glow)))
}

/** The floor in front of the cases, from edge to edge: the light from the wall running out, or a short shade. */
@Composable
private fun Modifier.shelfFloor(): Modifier {
    val shelf = currentShelfColors()
    val colors = if (shelf.lightRunsOn) FloorSteps.map { lerp(shelf.floor, shelf.stage, it) } else listOf(shelf.floor, shelf.stage)
    val reach = if (shelf.lightRunsOn) LightDepth else FloorDepth
    return drawBehind {
        val depth = reach.toPx().coerceAtMost(size.height)
        drawRect(Brush.verticalGradient(colors, endY = depth), size = size.copy(height = depth))
    }
}

/** Slow at both ends (t²(3 - 2t) at even steps), so the light shows neither where it starts to fade nor where it is gone. */
private val FloorSteps = List(9) { i -> (i / 8f).let { it * it * (3f - 2f * it) } }

/** A case is two flat faces hinged on one edge; both read [position] while drawing, never while composing. */
@Composable
private fun ShelfCase(
    item: ShelfItem,
    index: Int,
    count: Int,
    selected: Boolean,
    position: () -> Float,
    caseSize: ShelfSize,
    coverModifier: Modifier,
    spineModifier: Modifier,
    spineLength: Dp,
    onSelect: () -> Unit,
    onOpen: () -> Unit,
) {
    val livePosition by rememberUpdatedState(position)
    // Covers far from the front are edge-on; skipping them keeps their images out of memory.
    val near by remember(index, count) { derivedStateOf { abs(shelfSlot(count, index, livePosition()) - livePosition()) < 1.6f } }
    val coverPress = remember { MutableInteractionSource() }

    if (near) {
        Box(
            coverModifier
                .graphicsLayer {
                    val slot = shelfSlot(count, index, livePosition())
                    val angle = shelfAngle(slot, livePosition())
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    cameraDistance = 14f
                    rotationY = angle
                    translationX = shelfJoint(slot, livePosition(), caseSize) + caseSize.cover / 2f
                    alpha = if (angle > 89f) 0f else 1f
                    shadowElevation = 14.dp.toPx() * shelfFront(slot, livePosition())
                    shape = CoverShape
                }
                .then(
                    if (selected) {
                        Modifier
                            .pressScale(coverPress)
                            .clickable(coverPress, indication = null, onClickLabel = item.action, role = Role.Button, onClick = onOpen)
                            .semantics { contentDescription = "${item.label}, ${item.title}" }
                    } else {
                        Modifier.clearAndSetSemantics {}
                    },
                ),
        ) {
            NetImage(
                url = item.poster,
                modifier = Modifier
                    .fillMaxSize()
                    .sharedKey(item.sharedKey.takeIf { selected })
                    .clip(CoverShape)
                    // The cover falls into shade as it turns away.
                    .drawWithContent {
                        drawContent()
                        drawRect(Color.Black, alpha = 0.45f * shelfAngle(shelfSlot(count, index, livePosition()), livePosition()) / 90f)
                    },
                contentDescription = null,
                contentScale = ContentScale.Crop,
            )
            CoverMarks(item)
        }
    }

    val (spineTop, spineBottom) = spineColors(item.poster)
    val onSpine = if (spineTextIsDark(lerp(spineTop, spineBottom, 0.5f).luminance())) Color.Black else Color.White
    Box(
        spineModifier
            .graphicsLayer {
                val slot = shelfSlot(count, index, livePosition())
                val angle = shelfAngle(slot, livePosition())
                transformOrigin = TransformOrigin(1f, 0.5f)
                cameraDistance = 14f
                rotationY = angle - 90f
                translationX = shelfJoint(slot, livePosition(), caseSize) - caseSize.spine / 2f
                alpha = if (angle < 1f) 0f else shelfEdge(count, slot, livePosition())
            }
            .clip(SpineShape)
            .background(Brush.verticalGradient(listOf(spineTop, spineBottom)))
            .then(
                if (selected) {
                    Modifier.clearAndSetSemantics {}
                } else {
                    Modifier
                        .selectable(selected = false, role = Role.Tab, onClick = onSelect)
                        .semantics(mergeDescendants = true) { contentDescription = item.title }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            item.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = onSpine,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // Laid out along the spine, then turned to read top to bottom.
            modifier = Modifier
                .requiredSize(width = spineLength, height = SpineWidth)
                .graphicsLayer { rotationZ = 90f }
                .padding(horizontal = 20.dp)
                .wrapContentHeight(),
        )
    }
}

/** The shelf's spine, top and bottom, with a hint of the poster: every spine differs but the shelf stays one colour family. */
@Composable
private fun spineColors(poster: String): Pair<Color, Color> {
    val seed by rememberAnimeSeed(poster)
    val shelf = currentShelfColors()
    fun tinted(base: Color) = seed?.let { lerp(base, it, shelf.spineTint) } ?: base
    return tinted(shelf.spineTop) to tinted(shelf.spineBottom)
}

/** What the cover itself tells: its label in the corner and, for a started episode, how far it was watched. */
@Composable
private fun BoxScope.CoverMarks(item: ShelfItem) {
    val colors = MaterialTheme.colorScheme
    Text(
        item.label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = colors.onPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = 10.dp, top = 10.dp, end = 28.dp)
            .clip(CircleShape)
            .background(colors.primary)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            // Already part of what the cover says as a whole.
            .clearAndSetSemantics {},
    )
    if (item.progress != null) {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(CoverShape)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                .padding(start = 12.dp, end = 24.dp, top = 28.dp, bottom = 14.dp),
        ) {
            ProgressLine(item.progress, Color.White.copy(alpha = 0.3f), Modifier.fillMaxWidth().height(4.dp).clip(CircleShape))
        }
    }
}

@Composable
private fun ShelfInfo(item: ShelfItem, reserveNote: Boolean, onOpen: () -> Unit, onToggleFavorite: () -> Unit) {
    val shelf = currentShelfColors()
    val titleStyle = MaterialTheme.typography.titleLarge.copy(lineHeight = 25.sp)
    val metaStyle = MaterialTheme.typography.bodySmall
    val noteStyle = MaterialTheme.typography.labelLarge
    // Room for a two-line title is always kept, so the feed below never jumps when the shelf moves on; a shorter
    // text sits in the middle of it.
    val textHeight = with(LocalDensity.current) {
        (titleStyle.lineHeight * 2).toDp() + metaStyle.lineHeight.toDp() + if (reserveNote) noteStyle.lineHeight.toDp() + 4.dp else 0.dp
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.heightIn(min = textHeight),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                item.title,
                style = titleStyle,
                fontWeight = FontWeight.ExtraBold,
                color = shelf.onStage,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.meta,
                style = metaStyle,
                color = shelf.onStageVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.note != null) {
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(6.dp).background(shelf.note, CircleShape))
                    Text(item.note, style = noteStyle, color = shelf.note, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(
            Modifier.padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onOpen,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(min = 176.dp)
                    .background(Brush.verticalGradient(listOf(shelf.button, shelf.buttonEnd)), CircleShape),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = shelf.onButton),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 10.dp),
            ) {
                Icon(item.actionIcon, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(item.action, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (item.favorite != null) {
                FilledTonalIconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = shelf.onStage.copy(alpha = 0.14f)),
                ) {
                    Icon(
                        if (item.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        stringResource(if (item.favorite) R.string.manga_favorite_remove else R.string.manga_favorite_add),
                        tint = shelf.onStage,
                    )
                }
            }
        }
    }
}

/** Placeholder with the shelf's own outline: one cover between spines, a title and a button. */
@Composable
fun ShelfHeroSkeleton(modifier: Modifier = Modifier, underlap: Dp = 0.dp) {
    val config = LocalConfiguration.current
    val coverWidth = shelfCoverWidthDp(config.screenWidthDp, config.screenHeightDp).dp
    val coverHeight = coverWidth / COVER_RATIO
    ShelfStage(modifier, underlap) {
        Box(Modifier.fillMaxWidth().shelfWall().padding(top = ShelfTop).height(coverHeight).clipToBounds(), contentAlignment = Alignment.Center) {
            Row(
                Modifier.requiredSize(coverWidth + (SpineWidth + CaseGap) * 4, coverHeight),
                horizontalArrangement = Arrangement.spacedBy(CaseGap),
            ) {
                repeat(2) { SkeletonBox(Modifier.size(SpineWidth, coverHeight), SpineShape) }
                SkeletonBox(Modifier.size(coverWidth, coverHeight), CoverShape)
                repeat(2) { SkeletonBox(Modifier.size(SpineWidth, coverHeight), SpineShape) }
            }
        }
        StageFront(underlap) {
            SkeletonBox(Modifier.padding(top = 22.dp).size(220.dp, 22.dp), CircleShape)
            SkeletonBox(Modifier.padding(top = 12.dp).size(140.dp, 12.dp), CircleShape)
            SkeletonBox(Modifier.padding(top = 28.dp).size(176.dp, 48.dp), CircleShape)
        }
    }
}
