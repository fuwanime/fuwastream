package com.fuwanime.ui.library

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.fuwanime.R
import com.fuwanime.data.local.CollectionListEntity
import com.fuwanime.data.local.CollectionStatus
import com.fuwanime.ui.components.TagChip
import com.fuwanime.ui.components.displayLabel
import com.fuwanime.ui.home.LAYER_TODAY
import com.fuwanime.ui.motion.Motion
import com.fuwanime.ui.stats.WeekSummary
import com.fuwanime.ui.stats.watchTimeLabel
import com.fuwanime.ui.theme.LocalShelfColors
import com.fuwanime.ui.theme.ShelfColors
import com.fuwanime.ui.theme.lightRunsOn
import com.fuwanime.ui.theme.layerScheme
import com.fuwanime.ui.theme.shelfColors
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
private fun libraryShelfColors(): ShelfColors = LocalShelfColors.current ?: MaterialTheme.colorScheme.shelfColors()

/** Where the header may rest, in pixels: all shown (0), only the title gone ([titleGone]) or as short as it gets ([min]). */
internal data class HeaderStops(val min: Float, val titleGone: Float)

/** [title] always scrolls away; [switch] too, unless the page has no tabs of its own ([keepSwitch]). [pinned] holds everything. */
internal fun headerStops(title: Float, switch: Float, keepSwitch: Boolean, pinned: Boolean): HeaderStops = when {
    pinned -> HeaderStops(0f, 0f)
    keepSwitch -> HeaderStops(-title, -title)
    else -> HeaderStops(-(title + switch), -title)
}

/** Before the list moves: scrolling down shortens the header first, scrolling up brings back the switch but not the title. */
internal fun headerBeforeList(offset: Float, dy: Float, stops: HeaderStops): Float = when {
    dy < 0f -> (offset + dy).coerceAtLeast(stops.min).coerceAtMost(offset)
    dy > 0f && offset < stops.titleGone -> (offset + dy).coerceAtMost(stops.titleGone)
    else -> offset
}

/** The nearest stop, so the header never rests with a control cut in half. */
internal fun headerRest(offset: Float, stops: HeaderStops): Float =
    listOf(0f, stops.titleGone, stops.min).minBy { abs(it - offset) }

/** How far the Library header is scrolled away; see [headerBeforeList] for which part leaves and returns when. */
@Stable
internal class LibraryHeaderState(initial: Float = 0f) {
    var offset by mutableFloatStateOf(initial)
        private set
    var stops = HeaderStops(0f, 0f)
        private set
    private var settling = false

    /** Called while measuring; returns the offset to place the header at. */
    fun measured(newStops: HeaderStops): Float {
        stops = newStops
        return offset.coerceIn(newStops.min, 0f)
    }

    suspend fun settle(target: Float, reduceMotion: Boolean) {
        val from = offset.coerceIn(stops.min, 0f)
        if (from == target || reduceMotion) {
            offset = target
            return
        }
        settling = true
        animate(from, target, animationSpec = tween(Motion.Short, easing = Motion.Emphasized)) { value, _ -> if (settling) offset = value }
        settling = false
    }

    fun connection(reduceMotion: () -> Boolean) = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y == 0f) return Offset.Zero
            settling = false
            return moveTo(headerBeforeList(offset.coerceIn(stops.min, 0f), available.y, stops))
        }

        // The list is at its top and there is still scroll left: now the title comes back too.
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (available.y <= 0f) return Offset.Zero
            return moveTo((offset.coerceIn(stops.min, 0f) + available.y).coerceAtMost(0f))
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            settle(headerRest(offset.coerceIn(stops.min, 0f), stops), reduceMotion())
            return Velocity.Zero
        }
    }

    private fun moveTo(target: Float): Offset {
        val from = offset.coerceIn(stops.min, 0f)
        offset = target
        return Offset(0f, target - from)
    }

    companion object {
        val Saver: Saver<LibraryHeaderState, Float> = Saver({ it.offset }, { LibraryHeaderState(it) })
    }
}

@Composable
internal fun rememberLibraryHeaderState(): LibraryHeaderState = rememberSaveable(saver = LibraryHeaderState.Saver) { LibraryHeaderState() }

/**
 * Library's frame: [title] and [switch] scroll away with the list, [shelf] stays under the top bar and [body] fills the rest.
 * [keepSwitch] is for pages without tabs on the shelf; [pinned] keeps the whole header, e.g. while titles are being selected.
 */
@Composable
internal fun LibraryFrame(
    state: LibraryHeaderState,
    keepSwitch: Boolean,
    pinned: Boolean,
    reduceMotion: Boolean,
    title: @Composable () -> Unit,
    switch: @Composable () -> Unit,
    shelf: @Composable () -> Unit,
    body: @Composable () -> Unit,
) {
    val calm by rememberUpdatedState(reduceMotion)
    val connection = remember(state) { state.connection { calm } }
    Layout(
        contents = listOf(title, switch, shelf, body),
        modifier = Modifier.clipToBounds().nestedScroll(connection),
    ) { (titles, switches, shelves, bodies), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val top = titles.map { it.measure(loose) }
        val middle = switches.map { it.measure(loose) }
        val board = shelves.map { it.measure(loose) }
        val topHeight = top.sumOf { it.height }
        val middleHeight = middle.sumOf { it.height }
        val offset = state.measured(headerStops(topHeight.toFloat(), middleHeight.toFloat(), keepSwitch, pinned)).roundToInt()
        val shown = topHeight + middleHeight + offset + board.sumOf { it.height }
        val rest = (constraints.maxHeight - shown).coerceAtLeast(0)
        val main = bodies.map { it.measure(constraints.copy(minHeight = rest, maxHeight = rest)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            var y = offset
            (top + middle + board + main).forEach { part ->
                part.place(0, y)
                y += part.height
            }
        }
    }
}

/** What stands under the board: Home's first box, with its cards, so the collection reads as one block. */
@Composable
internal fun LibraryBody(content: @Composable () -> Unit) {
    val shelf = libraryShelfColors()
    val scheme = MaterialTheme.colorScheme
    val inside = remember(scheme, shelf) {
        // The app's own accent instead of the light blue, and a picked row that stands out from the cards.
        scheme.layerScheme(shelf, LAYER_TODAY).copy(
            primary = scheme.primary,
            onPrimary = scheme.onPrimary,
            secondaryContainer = shelf.nextCard,
            onSecondaryContainer = scheme.onSurface,
        )
    }
    MaterialTheme(colorScheme = inside, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        Box(Modifier.background(inside.background)) { content() }
    }
}

/** This week in one line under the title; the whole line opens Statistik. */
@Composable
internal fun WeekLine(week: WeekSummary, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val watchedAny = week.watchedMs > 0 || week.episodes > 0
    val summary = pluralStringResource(R.plurals.mine_week_summary, week.episodes, watchTimeLabel(LocalContext.current.resources, week.watchedMs), week.episodes)
    val cd = if (watchedAny) stringResource(R.string.mine_week_cd_watched, summary) else stringResource(R.string.mine_week_cd_empty)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = cd }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (watchedAny) {
            val max = (week.days.maxOfOrNull { it.minutes } ?: 0).coerceAtLeast(1)
            Canvas(Modifier.width(35.dp).height(14.dp)) {
                val slot = size.width / week.days.size
                val w = slot * 0.6f
                week.days.forEachIndexed { i, d ->
                    val h = (size.height * d.minutes / max).coerceAtLeast(3.dp.toPx())
                    val color = if (i == week.days.lastIndex) colors.onBackground else colors.onBackground.copy(alpha = 0.5f)
                    drawRoundRect(color, Offset(slot * i, size.height - h), Size(w, h), CornerRadius(w / 2))
                }
            }
            Text(stringResource(R.string.mine_this_week), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
        }
        Text(
            if (watchedAny) summary else stringResource(R.string.mine_week_start),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(Icons.Rounded.ArrowForward, null, Modifier.size(16.dp), tint = colors.onBackground)
    }
}

/** Collection, Manga or Downloads: one rounded track, the open one in the same purple as the open tab of the bottom bar. */
@Composable
internal fun LibrarySwitch(titles: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shelf = libraryShelfColors()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(CircleShape)
            .background(colors.surfaceContainerLow)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        titles.forEachIndexed { i, title ->
            val on = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(i) })
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(if (on) shelf.navPill else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (on) shelf.onNavPill else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                )
            }
        }
    }
}

/**
 * The page sinking into the colour of the list under it, for what stands on the edge between the two. Parts one below the
 * other share the way down: [from] and [to] say which stretch of it is theirs.
 */
@Composable
internal fun Modifier.sinkIntoList(from: Float = 0f, to: Float = 1f): Modifier {
    val shelf = libraryShelfColors()
    if (!shelf.lightRunsOn) return this
    val list = shelf.layers[LAYER_TODAY]
    return background(Brush.verticalGradient(listOf(list.copy(alpha = from), list.copy(alpha = to))))
}

/** A thin board that closes the header; not needed where the header already ends in the colour of the list. */
@Composable
internal fun LibraryBoard() {
    if (libraryShelfColors().lightRunsOn) return
    Box(Modifier.fillMaxWidth().height(3.dp).background(libraryShelfColors().floor))
}

private val DividerShape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)

/**
 * The lists as dividers standing on the board, like the index cards between tapes: Riwayat first and permanent, then "Semua",
 * one per custom list and a ＋ for a new one. The open divider is taller and pale. [onFilter] shows the filter button at the
 * end of the row, which stays put while the dividers scroll sideways.
 */
@Composable
internal fun LibraryDividers(
    lists: List<CollectionListEntity>,
    selectedTab: Long,
    status: CollectionStatus?,
    onSelect: (Long) -> Unit,
    onCreate: () -> Unit,
    onFilter: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().sinkIntoList().padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 16.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            LibraryDivider(stringResource(R.string.mine_tab_history), selectedTab == TAB_HISTORY) { onSelect(TAB_HISTORY) }
            val all = stringResource(R.string.ux_status_all)
            // A filter that hides titles is named on the divider itself, so nothing goes missing without a reason.
            LibraryDivider(status?.let { "$all · ${stringResource(it.collectionLabel())}" } ?: all, selectedTab == TAB_ALL) { onSelect(TAB_ALL) }
            lists.forEach { list -> LibraryDivider(list.displayLabel(), selectedTab == list.id) { onSelect(list.id) } }
            IconButton(onClick = onCreate) { Icon(Icons.Rounded.Add, stringResource(R.string.mine_list_new), Modifier.size(20.dp), tint = colors.primary) }
        }
        if (onFilter != null) {
            IconButton(onClick = onFilter, modifier = Modifier.padding(end = 8.dp)) {
                BadgedBox(badge = { if (status != null) Badge(containerColor = colors.primary) }) {
                    Icon(Icons.Rounded.Tune, stringResource(R.string.mine_filter_sort), tint = colors.onBackground)
                }
            }
        }
    }
}

@Composable
private fun LibraryDivider(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .height(48.dp)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(top = if (selected) 0.dp else 8.dp)
            .clip(DividerShape)
            .background(if (selected) colors.primary else colors.surfaceContainerLow),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 200.dp).padding(horizontal = 16.dp),
        )
    }
}

/** Status and order of "Semua" in one sheet; each tap applies at once, so both can be set before closing it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun LibraryFilterSheet(
    status: CollectionStatus?,
    /** Titles per status name; a status without titles shows no number. */
    counts: Map<String, Int>,
    sort: FavoriteSort,
    onStatus: (CollectionStatus?) -> Unit,
    onSort: (FavoriteSort) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(),
        ) {
            SheetHeading(stringResource(R.string.browse_status_menu))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TagChip(stringResource(R.string.ux_status_all), onClick = { onStatus(null) }, selected = status == null)
                CollectionStatus.entries.forEach { option ->
                    val label = stringResource(option.collectionLabel())
                    val count = counts[option.name] ?: 0
                    TagChip(
                        if (count > 0) stringResource(R.string.mine_tab_with_count, label, count) else label,
                        onClick = { onStatus(option) },
                        selected = option == status,
                    )
                }
            }
            SheetHeading(stringResource(R.string.browse_sort_menu), Modifier.padding(top = 20.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FavoriteSort.entries.forEach { option ->
                    TagChip(stringResource(option.label), onClick = { onSort(option) }, selected = option == sort)
                }
            }
        }
    }
}

@Composable
private fun SheetHeading(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = modifier.padding(bottom = 8.dp))
}
