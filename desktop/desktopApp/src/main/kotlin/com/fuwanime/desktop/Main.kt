package com.fuwanime.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.fuwanime.shared.PreviewCatalog
import com.fuwanime.shared.PreviewTitle

private enum class DesktopTab(val label: String) {
    HOME("Beranda"),
    EXPLORE("Jelajah"),
    SCHEDULE("Jadwal"),
    LIBRARY("Koleksi"),
}

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "FuwaStream Desktop",
        state = rememberWindowState(width = 1220.dp, height = 820.dp),
    ) {
        FuwaTheme {
            DesktopApp()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DesktopApp() {
    var tab by remember { mutableStateOf(DesktopTab.HOME) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<PreviewTitle?>(null) }
    var playing by remember {
        mutableStateOf(if (System.getenv("FUWA_PLAYER_DEMO") == "1") PreviewCatalog.hero else null)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Wordmark() },
                actions = {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.width(300.dp),
                        singleLine = true,
                        placeholder = { Text("Cari anime, manga, donghua…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    )
                    IconButton(onClick = {}) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Pengaturan")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
            NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                Spacer(Modifier.height(16.dp))
                NavigationRailItem(
                    selected = tab == DesktopTab.HOME,
                    onClick = { tab = DesktopTab.HOME },
                    icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                    label = { Text(DesktopTab.HOME.label) },
                )
                NavigationRailItem(
                    selected = tab == DesktopTab.EXPLORE,
                    onClick = { tab = DesktopTab.EXPLORE },
                    icon = { Icon(Icons.Rounded.Explore, contentDescription = null) },
                    label = { Text(DesktopTab.EXPLORE.label) },
                )
                NavigationRailItem(
                    selected = tab == DesktopTab.SCHEDULE,
                    onClick = { tab = DesktopTab.SCHEDULE },
                    icon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null) },
                    label = { Text(DesktopTab.SCHEDULE.label) },
                )
                NavigationRailItem(
                    selected = tab == DesktopTab.LIBRARY,
                    onClick = { tab = DesktopTab.LIBRARY },
                    icon = { Icon(Icons.Rounded.CollectionsBookmark, contentDescription = null) },
                    label = { Text(DesktopTab.LIBRARY.label) },
                )
                Spacer(Modifier.fillMaxHeight().weight(1f))
                NavigationRailItem(
                    selected = false,
                    onClick = {},
                    icon = { Icon(Icons.Rounded.BookmarkBorder, contentDescription = null) },
                    label = { Text("Donasi") },
                )
                Spacer(Modifier.height(8.dp))
            }

            when {
                playing != null -> PlayerScreen(playing!!) { playing = null }
                selected != null -> DetailScreen(selected!!, onBack = { selected = null }, onPlay = { playing = selected })
                tab == DesktopTab.HOME -> HomeContent(query = query, onOpen = { selected = it })
                else -> PlaceholderTab(tab)
            }
        }
    }
}

@Composable
private fun Wordmark() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Fuwa",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            "Stream",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Light,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun HomeContent(query: String, onOpen: (PreviewTitle) -> Unit) {
    val needle = query.trim()
    val continueItems = PreviewCatalog.continueWatching.filter {
        needle.isBlank() || it.title.contains(needle, ignoreCase = true)
    }
    val latestItems = PreviewCatalog.latest.filter {
        needle.isBlank() || it.title.contains(needle, ignoreCase = true)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        if (needle.isBlank()) item { HeroCard(onOpen = { onOpen(PreviewCatalog.hero) }) }
        item {
            SectionHeader(
                title = if (needle.isBlank()) "Lanjutkan Nonton" else "Hasil Pencarian",
                subtitle = if (needle.isBlank()) "Langsung lanjut dari episode terakhir" else "Untuk “$needle”",
                action = if (needle.isBlank()) "Lihat semua" else null,
            )
        }
        if (continueItems.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(continueItems, key = { it.id }) { title ->
                        ContinueCard(title) { onOpen(title) }
                    }
                }
            }
        }
        item {
            SectionHeader(
                title = "Episode Terbaru",
                subtitle = "Rilisan baru dari katalog FuwaStream",
                action = "Jelajah",
            )
        }
        if (latestItems.isEmpty()) {
            item {
                Text(
                    "Tidak ada hasil untuk “$needle”.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(latestItems.chunked(4)) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { title ->
                        LatestCard(title, Modifier.weight(1f)) { onOpen(title) }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Bantu FuwaStream tetap hidup",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            "Donasi lewat Trakteer untuk biaya domain, server, dan pengembangan.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    }
                    Button(onClick = {}) { Text("Trakteer") }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String? = null, action: String? = null) {
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (action != null) {
            TextButton(onClick = {}) { Text(action) }
        }
    }
}

@Composable
private fun HeroCard(onOpen: () -> Unit) {
    val hero = PreviewCatalog.hero
    Card(
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth().height(300.dp),
    ) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.linearGradient(
                    listOf(Color(0xFF0B57D0), Color(0xFF6EA8FF), Color(0xFFC7DBFF)),
                ),
            ),
        ) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(28.dp).size(180.dp)
                    .clip(CircleShape).background(Color.White.copy(alpha = 0.12f)),
            )
            Box(
                Modifier.align(Alignment.BottomEnd).padding(80.dp).size(120.dp)
                    .clip(CircleShape).background(Color.White.copy(alpha = 0.10f)),
            )
            Column(
                Modifier.align(Alignment.BottomStart).padding(30.dp),
            ) {
                Surface(
                    color = Color.White.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        hero.badge.orEmpty(),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    hero.title,
                    style = MaterialTheme.typography.displaySmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    hero.meta,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.9f),
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = onOpen) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Tonton ${hero.episodeLabel}")
                }
            }
        }
    }
}

@Composable
private fun ContinueCard(title: PreviewTitle, onOpen: () -> Unit) {
    Card(
        onClick = onOpen,
        modifier = Modifier.width(310.dp).height(132.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(Modifier.fillMaxSize()) {
            Poster(title, Modifier.width(96.dp).fillMaxHeight(), showBadge = false)
            Column(Modifier.fillMaxHeight().padding(14.dp), verticalArrangement = Arrangement.Center) {
                Text(title.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(5.dp))
                Text(
                    title.meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
                Spacer(Modifier.height(9.dp))
                ProgressBar(title.progress)
            }
        }
    }
}

@Composable
private fun LatestCard(title: PreviewTitle, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    Card(
        onClick = onOpen,
        modifier = modifier.height(188.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.fillMaxSize()) {
            Poster(title, Modifier.fillMaxWidth().weight(1f), showBadge = true)
            Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                Text(
                    title.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    title.meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Poster(title: PreviewTitle, modifier: Modifier, showBadge: Boolean) {
    val base = Color(title.posterColor)
    Box(modifier.background(Brush.linearGradient(listOf(base, base.copy(alpha = 0.66f))))) {
        Text(
            title.title.take(1).uppercase(),
            modifier = Modifier.align(Alignment.Center),
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
        )
        val badge = title.badge
        if (showBadge && badge != null) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.padding(8.dp),
            ) {
                Text(
                    badge,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Text(
            title.episodeLabel,
            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun ProgressBar(progress: Float) {
    Box(
        Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(
            Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
private fun DetailScreen(title: PreviewTitle, onBack: () -> Unit, onPlay: () -> Unit) {
    var notice by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        TextButton(onClick = onBack) { Text("← Kembali") }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Poster(title, Modifier.width(220.dp).height(300.dp), showBadge = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title.title, style = MaterialTheme.typography.headlineLarge)
                Text(title.meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    title.synopsis.ifBlank {
                        "Detail katalog desktop sedang disiapkan. Data ini masih memakai preview lokal."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = onPlay) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Tonton sekarang")
                }
                TextButton(onClick = { notice = true }) { Text("Tambah ke koleksi") }
            }
        }
    }
    if (notice) {
        AlertDialog(
            onDismissRequest = { notice = false },
            title = { Text("Koleksi desktop belum aktif") },
            text = { Text("Shell KMP sudah jalan. Langkah berikutnya adalah menyambungkan database koleksi dan sinkronisasi lintas platform.") },
            confirmButton = { TextButton(onClick = { notice = false }) { Text("Mengerti") } },
        )
    }
}

@Composable
private fun PlaceholderTab(tab: DesktopTab) {
    Column(
        modifier = Modifier.fillMaxSize().padding(48.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(tab.label, style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            "Layar ${tab.label} sedang dipindahkan ke Compose Multiplatform. " +
                "Tahap ini fokus pada shell desktop dan komponen home.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
