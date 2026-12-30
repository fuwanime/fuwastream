package com.fuwanime.ui.stats

import com.fuwanime.util.shortMonth
import com.fuwanime.R
import android.content.res.Resources
import androidx.compose.foundation.layout.fillMaxHeight
import com.fuwanime.ui.components.readableWidth
import com.fuwanime.ui.components.frostedStyle
import dev.chrisbanes.haze.hazeSource
import com.fuwanime.ui.components.frosted
import dev.chrisbanes.haze.HazeState
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.fuwanime.ui.components.FuwaSnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fuwanime.data.LibraryRepository
import com.fuwanime.ui.components.MessageState
import com.fuwanime.ui.components.TagChip
import com.fuwanime.util.epochDay
import com.fuwanime.util.fuwaViewModel
import java.io.File
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StatsViewModel(library: LibraryRepository) : ViewModel() {
    /** Null while loading. */
    val stats: StateFlow<WatchStats?> =
        combine(library.allHistory, library.watchDaily, library.favoriteList) { history, daily, favorites ->
            computeStats(history, daily, favorites, epochDay(System.currentTimeMillis()))
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val week: StateFlow<List<DayBar>> =
        library.watchDaily.map { lastNDays(it, epochDay(System.currentTimeMillis())) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

/** Short weekday name ("Sen", "Mon") for an epoch day, in the app language. */
fun weekdayLabel(day: Int, locale: Locale): String {
    val dow = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = day * 86_400_000L }.get(Calendar.DAY_OF_WEEK)
    return DateFormatSymbols.getInstance(locale).shortWeekdays[dow]
}

/** "November 2026" for the recap card, in the app language. */
fun recapMonthYear(locale: Locale, now: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("LLLL yyyy", locale).format(Date(now))

/** "12 jam 5 mnt", or just minutes under an hour. */
fun watchTimeLabel(res: Resources, ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes >= 60) res.getString(R.string.stats_hours_minutes, minutes / 60, minutes % 60) else res.getString(R.string.stats_minutes, minutes)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StatsRoute(onBack: () -> Unit, onExplore: () -> Unit) {
    val vm: StatsViewModel = fuwaViewModel { c, _ -> StatsViewModel(c.libraryRepository) }
    val loaded by vm.stats.collectAsStateWithLifecycle()
    val week by vm.week.collectAsStateWithLifecycle()
    val columns = statColumns(LocalDensity.current.fontScale, LocalConfiguration.current.screenWidthDp)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val explain: (String) -> Unit = { msg -> scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(msg) } }
    val context = LocalContext.current
    val res = context.resources
    val locale = res.configuration.locales[0]
    val recapLayer = rememberGraphicsLayer()
    val monthYear = remember(locale) { recapMonthYear(locale) }

    val hazeState = remember { HazeState() }
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.mine_stats_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back)) } },
                scrollBehavior = scrollBehavior,
                // Transparent so the frosted layer shows the list scrolling underneath.
                colors = TopAppBarDefaults.largeTopAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                modifier = Modifier.frosted(hazeState),
            )
        },
        snackbarHost = { FuwaSnackbarHost(snackbar) },
    ) { padding ->
        val stats = loaded ?: return@Scaffold
        if (!stats.hasData) {
            Box(Modifier.fillMaxSize().padding(padding)) {
                MessageState(
                    Icons.Rounded.Insights,
                    stringResource(R.string.mine_stats_empty_title),
                    message = stringResource(R.string.mine_stats_empty_body),
                    actionLabel = stringResource(R.string.mine_stats_empty_action),
                    onAction = onExplore,
                )
            }
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxHeight().readableWidth().hazeSource(hazeState),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.mine_stats_total), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(watchTimeLabel(context.resources, stats.totalWatchedMs), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                    if (stats.isEstimated) Text(stringResource(R.string.mine_stats_estimated), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    maxItemsInEachRow = columns,
                ) {
                    val card = Modifier.weight(1f)
                    StatCard(stringResource(R.string.mine_stats_episodes_done), stats.episodesFinished.toString(), null, card) { explain(res.getString(R.string.mine_stats_episodes_done_info)) }
                    StatCard(stringResource(R.string.mine_stats_anime), stats.animeWatched.toString(), null, card) { explain(res.getString(R.string.mine_stats_anime_info)) }
                    StatCard(stringResource(R.string.mine_stats_active_weeks), stats.activeWeeks.toString(), stringResource(R.string.mine_stats_consecutive), card) { explain(res.getString(R.string.mine_stats_weeks_info)) }
                }
            }
            if (week.isNotEmpty()) item { BarChart(stringResource(R.string.mine_stats_last7), week.map { weekdayLabel(it.day, locale) }, week.map { it.minutes }) }
            item { BarChart(stringResource(R.string.mine_stats_last6m), stats.monthly.map { shortMonth(res, it.month) }, stats.monthly.map { it.minutes }) }
            if (stats.topGenres.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel(stringResource(R.string.mine_stats_top_genres))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            stats.topGenres.forEach { TagChip(it, onClick = {}) }
                        }
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionLabel(stringResource(R.string.mine_stats_recap))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .drawWithContent {
                                recapLayer.record { this@drawWithContent.drawContent() }
                                drawLayer(recapLayer)
                            },
                    ) { RecapCard(stats, monthYear) }
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                runCatching {
                                    val bitmap = recapLayer.toImageBitmap().asAndroidBitmap()
                                    shareRecap(context, bitmap, res.getString(R.string.mine_stats_share))
                                }.onFailure { snackbar.showSnackbar(res.getString(R.string.mine_stats_recap_failed)) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Share, null)
                        Spacer(Modifier.padding(4.dp))
                        Text(stringResource(R.string.mine_stats_share))
                    }
                }
            }
        }
    }
}

private suspend fun shareRecap(context: Context, bitmap: Bitmap, chooserTitle: String) {
    val file = withContext(Dispatchers.IO) {
        File(context.cacheDir, "share").apply { mkdirs() }.resolve("rekap.png").also { f ->
            f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, chooserTitle))
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun StatCard(label: String, value: String, caption: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
        if (caption != null) Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Rounded bars with the latest one highlighted and each non-zero value printed above its bar. */
@Composable
private fun BarChart(title: String, labels: List<String>, minutes: List<Int>) {
    val bar = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.outlineVariant
    val max = (minutes.maxOrNull() ?: 0).coerceAtLeast(1)
    val res = LocalContext.current.resources
    val valueStyle = MaterialTheme.typography.labelSmall
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(title)
        Row(Modifier.fillMaxWidth()) {
            minutes.forEach {
                Text(
                    if (it > 0) it.toString() else "",
                    style = valueStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(120.dp)
                .semantics { contentDescription = labels.zip(minutes).joinToString { (l, m) -> res.getString(R.string.mine_stats_chart_item, l, m) } },
        ) {
            val slot = size.width / minutes.size
            val barWidth = slot * 0.5f
            minutes.forEachIndexed { i, m ->
                val x = slot * i + (slot - barWidth) / 2
                drawRoundRect(track, Offset(x, 0f), Size(barWidth, size.height), CornerRadius(barWidth / 2))
                val h = size.height * m / max
                val color = if (i == minutes.lastIndex) bar else bar.copy(alpha = 0.45f)
                if (h > 0) drawRoundRect(color, Offset(x, size.height - h), Size(barWidth, h), CornerRadius(barWidth / 2))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEach {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

private val RecapBg: Color @Composable get() = MaterialTheme.colorScheme.surface
private val RecapBgEnd: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh
private val RecapPrimary: Color @Composable get() = MaterialTheme.colorScheme.primary
private val RecapPink: Color @Composable get() = MaterialTheme.colorScheme.tertiary
private val RecapText: Color @Composable get() = MaterialTheme.colorScheme.onSurface
private val RecapMuted: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

/** Shareable 4:5 card in the banner style; fixed palette so it looks the same in light mode. */
@Composable
private fun RecapCard(stats: WatchStats, monthYear: String) {
    val glowPrimary = RecapPrimary
    val glowPink = RecapPink
    val res = LocalContext.current.resources
    val locale = res.configuration.locales[0]
    // Best day and best week come from the same arrays the charts use, so the card never disagrees
    // with the numbers printed further up the screen.
    val bestMonth = stats.monthly.maxByOrNull { it.minutes }
    val totalDays = stats.monthly.count { it.minutes > 0 }
    val averageMinutes = if (totalDays > 0) stats.monthly.sumOf { it.minutes } / totalDays else 0
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.verticalGradient(listOf(RecapBg, RecapBgEnd)))
            .drawWithContent {
                drawCircle(Brush.radialGradient(listOf(glowPrimary.copy(alpha = 0.22f), Color.Transparent), Offset(size.width * 0.82f, size.height * 0.18f), size.width * 0.62f), size.width * 0.62f, Offset(size.width * 0.82f, size.height * 0.18f))
                drawCircle(Brush.radialGradient(listOf(glowPink.copy(alpha = 0.15f), Color.Transparent), Offset(size.width * 0.12f, size.height * 0.92f), size.width * 0.55f), size.width * 0.55f, Offset(size.width * 0.12f, size.height * 0.92f))
                drawContent()
            }
            .padding(24.dp),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = RecapPrimary)) { append("fuwa") }
                        withStyle(SpanStyle(color = RecapText)) { append("stream") }
                    },
                    fontFamily = FontFamily.Default,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                )
                Text(
                    monthYear,
                    color = RecapMuted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Default,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            // Headline number: the whole point of the card.
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    watchTimeLabel(res, stats.totalWatchedMs),
                    color = RecapPrimary,
                    fontSize = 44.sp,
                    lineHeight = 46.sp,
                    fontFamily = FontFamily.Default,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    stringResource(R.string.mine_recap_watch_time),
                    color = RecapMuted,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Default,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            // Two-column fact grid: fills the card with numbers instead of three loose lines.
            RecapFacts(
                left = listOf(
                    pluralStringResource(R.plurals.mine_recap_episodes, stats.episodesFinished, stats.episodesFinished) to stringResource(R.string.mine_stats_episodes_done),
                    pluralStringResource(R.plurals.mine_recap_anime, stats.animeWatched, stats.animeWatched) to stringResource(R.string.mine_stats_anime),
                ),
                right = listOf(
                    stringResource(R.string.mine_recap_active_weeks, stats.activeWeeks) to stringResource(R.string.mine_stats_active_weeks),
                    stringResource(R.string.mine_recap_daily_avg, averageMinutes) to stringResource(R.string.mine_recap_per_day),
                ),
            )
            if (stats.topGenres.isNotEmpty()) {
                // Genre "chips" drawn as text so the card has no interactive parts.
                Text(
                    stats.topGenres.take(3).joinToString("  ·  "),
                    color = RecapText.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    maxLines = 2,
                    fontFamily = FontFamily.Default,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            bestMonth?.takeIf { it.minutes > 0 }?.let {
                Text(
                    stringResource(R.string.mine_recap_busiest, shortMonth(res, it.month), it.minutes),
                    color = RecapMuted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Default,
                    fontWeight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                "stream.fuwanime.cyou",
                color = RecapMuted.copy(alpha = 0.75f),
                fontSize = 11.sp,
                fontFamily = FontFamily.Default,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.End),
            )
        }
    }
}

/** Two columns of value/label facts; the card had room for numbers that were never shown. */
@Composable
private fun RecapFacts(
    left: List<Pair<String, String>>,
    right: List<Pair<String, String>>,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            left.forEach { (value, label) -> RecapFact(value, label) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            right.forEach { (value, label) -> RecapFact(value, label) }
        }
    }
}

@Composable
private fun RecapFact(value: String, label: String) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(value, color = RecapText, fontSize = 17.sp, fontFamily = FontFamily.Default, fontWeight = FontWeight.ExtraBold)
        Text(label, color = RecapMuted, fontSize = 11.sp, fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun RecapLine(text: String) {
    Text(text, color = RecapText, fontSize = 17.sp, fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold)
}
