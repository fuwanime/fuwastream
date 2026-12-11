package com.fuwanime.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.fuwanime.shared.PreviewTitle
import uk.co.caprica.vlcj.player.component.EmbeddedMediaPlayerComponent

/**
 * Native desktop playback slice. VLCJ is used because the Android player (Media3/ExoPlayer)
 * has no desktop implementation; VLC also handles HLS and provider headers far more reliably
 * than JavaFX Media. The URL is a public test asset until the real catalogue resolver is migrated.
 */
private const val DEMO_URL = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"

@Composable
fun PlayerScreen(title: PreviewTitle, onBack: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Demo VLC · ${title.episodeLabel} · HLS test stream",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(onClick = onBack) { Text("Kembali") }
            }
            VlcSurface(DEMO_URL, Modifier.fillMaxWidth().weight(1f))
        }
    }
}

@Composable
private fun VlcSurface(url: String, modifier: Modifier) {
    val init = remember {
        runCatching { EmbeddedMediaPlayerComponent() }
    }
    val component = init.getOrNull()
    LaunchedEffect(Unit) {
        init.exceptionOrNull()?.let { println("VLC_INIT_FAIL=" + it) }
    }
    if (component == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(
                "VLC tidak ditemukan. Jalankan task vlcProbe atau set FUWA_VLC_ROOT.\n" +
                    (init.exceptionOrNull()?.message.orEmpty()),
                color = MaterialTheme.colorScheme.error,
            )
        }
        return
    }
    LaunchedEffect(url) {
        component.mediaPlayer().media().play(url)
    }
    DisposableEffect(component) {
        onDispose { component.release() }
    }
    SwingPanel(
        factory = { component },
        modifier = modifier,
        background = Color.Black,
    )
}
