package com.fuwanime.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.fuwanime.data.core.CoreConfig
import com.fuwanime.data.core.CoreConfigHolder
import com.fuwanime.data.remote.AnimeApiService
import com.fuwanime.desktop.store.appDataDir
import java.awt.Dimension

fun main() {
    val version = AppVersion.load()
    CoreConfigHolder.config = CoreConfig(
        userAgent = AnimeApiService.USER_AGENT,
        updateRepo = "fuwanime/fuwastream",
        debug = false,
        versionName = version.name,
        versionCode = version.code,
        updaterEnabled = true,
    )
    val graph = AppGraph(appDataDir())
    application {
        val windowState = rememberWindowState(size = DpSize(1280.dp, 800.dp))
        Window(onCloseRequest = ::exitApplication, title = "FuwaStream", state = windowState) {
            window.minimumSize = Dimension(1024, 640)
            App(
                graph,
                fullscreen = windowState.placement == WindowPlacement.Fullscreen,
                onFullscreen = { windowState.placement = if (it) WindowPlacement.Fullscreen else WindowPlacement.Floating },
            )
        }
    }
}
