package com.fuwanime.desktop.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuwanime.data.Anime
import com.fuwanime.data.AnimeRepository
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.browse_schedule_empty_title
import com.fuwanime.desktop.res.common_day_friday
import com.fuwanime.desktop.res.common_day_monday
import com.fuwanime.desktop.res.common_day_saturday
import com.fuwanime.desktop.res.common_day_sunday
import com.fuwanime.desktop.res.common_day_thursday
import com.fuwanime.desktop.res.common_day_tuesday
import com.fuwanime.desktop.res.common_day_wednesday
import com.fuwanime.desktop.res.common_tab_schedule
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.ui.Cover
import com.fuwanime.desktop.ui.EmptyState
import com.fuwanime.desktop.ui.ErrorState
import com.fuwanime.desktop.ui.GridRow
import com.fuwanime.desktop.ui.Load
import com.fuwanime.desktop.ui.LoadCache
import com.fuwanime.desktop.ui.QuietPill
import com.fuwanime.desktop.ui.SectionTitle
import com.fuwanime.desktop.ui.rememberLoad
import java.time.DayOfWeek
import java.time.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** A weekday as the catalogue's API names it, with its label. */
enum class ScheduleDay(val apiValue: String, val label: StringResource, val dayOfWeek: DayOfWeek) {
    MONDAY("senin", Res.string.common_day_monday, DayOfWeek.MONDAY),
    TUESDAY("selasa", Res.string.common_day_tuesday, DayOfWeek.TUESDAY),
    WEDNESDAY("rabu", Res.string.common_day_wednesday, DayOfWeek.WEDNESDAY),
    THURSDAY("kamis", Res.string.common_day_thursday, DayOfWeek.THURSDAY),
    FRIDAY("jumat", Res.string.common_day_friday, DayOfWeek.FRIDAY),
    SATURDAY("sabtu", Res.string.common_day_saturday, DayOfWeek.SATURDAY),
    SUNDAY("minggu", Res.string.common_day_sunday, DayOfWeek.SUNDAY),
}

/** The seven days starting with [today], so the first tab always answers "what airs today?". */
fun daysFrom(today: DayOfWeek): List<ScheduleDay> =
    ScheduleDay.entries.let { all -> val start = all.indexOfFirst { it.dayOfWeek == today }; all.drop(start) + all.take(start) }

@Composable
fun ScheduleScreen(repo: AnimeRepository, loads: LoadCache, favoriteIds: Set<String>, listState: LazyListState, onOpen: (Anime) -> Unit) {
    val days = remember { daysFrom(LocalDate.now().dayOfWeek) }
    var day by rememberSaveable { mutableStateOf(days.first()) }
    var retry by remember { mutableIntStateOf(0) }
    val titles by rememberLoad(loads, "schedule/${day.apiValue}", retry) { repo.schedule(day.apiValue) }
    ScheduleContent(days, day, titles, favoriteIds, listState, onDay = { day = it }, onRetry = { retry++ }, onOpen = onOpen)
}

@Composable
fun ScheduleContent(
    days: List<ScheduleDay>,
    selected: ScheduleDay,
    titles: Load<List<Anime>>,
    favoriteIds: Set<String> = emptySet(),
    listState: LazyListState = rememberLazyListState(),
    onDay: (ScheduleDay) -> Unit = {},
    onRetry: () -> Unit = {},
    onOpen: (Anime) -> Unit = {},
) {
    val countMeta = (titles as? Load.Ready)?.value?.size?.takeIf { it > 0 }?.toString()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().background(Fuwa.ground),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 28.dp),
    ) {
        item {
            Centered {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    SectionTitle(stringResource(Res.string.common_tab_schedule), meta = countMeta)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        days.forEach { d -> QuietPill(stringResource(d.label), selected = d == selected) { onDay(d) } }
                    }
                }
            }
        }
        when (titles) {
            Load.Loading -> items(4) {
                Centered {
                    GridRow(listOf(0, 1), columns = 2) { _, m ->
                        Box(m.height(84.dp).clip(RoundedCornerShape(Fuwa.radiusMd)).background(Fuwa.card).border(1.dp, Fuwa.border, RoundedCornerShape(Fuwa.radiusMd)))
                    }
                }
            }
            is Load.Failed -> item { Centered { ErrorState(titles.error, onRetry) } }
            is Load.Ready ->
                if (titles.value.isEmpty()) item { Centered { EmptyState(stringResource(Res.string.browse_schedule_empty_title)) } }
                else items(titles.value.chunked(2)) { row ->
                    Centered {
                        GridRow(row, columns = 2) { a, m ->
                            ScheduleRow(a, favorite = a.id in favoriteIds, modifier = m) { onOpen(a) }
                        }
                    }
                }
        }
    }
}

/** 2-column schedule tile with crisp border, hover highlight, and Lavender indicator for followed titles. */
@Composable
private fun ScheduleRow(anime: Anime, favorite: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(Fuwa.radiusMd)
    Row(
        modifier
            .height(84.dp)
            .clip(shape)
            .background(if (hovered) Fuwa.hover else Fuwa.card)
            .border(1.dp, if (hovered) Fuwa.lavender else if (favorite) Fuwa.lavender.copy(alpha = 0.4f) else Fuwa.border, shape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Cover(anime.poster, Modifier.height(64.dp), ground = Fuwa.nested)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(anime.title, color = Fuwa.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            val meta = listOf(anime.type, anime.nextAirTime).filter { it.isNotBlank() }.joinToString(" · ")
            if (meta.isNotBlank()) Text(meta, color = Fuwa.meta, fontSize = 13.sp, maxLines = 1, style = MaterialTheme.typography.bodySmall)
        }
        // Marks real favorite state only.
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (favorite) Fuwa.lavender else Color.Transparent))
    }
}
