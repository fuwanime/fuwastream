package com.fuwanime.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "FuwaStream", state = rememberWindowState(size = DpSize(1280.dp, 800.dp))) {
        window.minimumSize = Dimension(1024, 640)
        App()
    }
}
