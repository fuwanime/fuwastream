package com.fuwanime.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fuwanime.desktop.shell.Navigator
import com.fuwanime.desktop.shell.Screen
import com.fuwanime.desktop.shell.TopBar
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.theme.FuwaTheme

@Composable
fun App(nav: Navigator = remember { Navigator() }) {
    FuwaTheme {
        var query by remember { mutableStateOf("") }
        Column(Modifier.fillMaxSize().background(Fuwa.ground)) {
            TopBar(active = nav.root, scrolled = false, query = query, onQuery = { query = it }, onOpen = nav::go)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = Fuwa.column).fillMaxWidth().padding(24.dp)) { ScreenBody(nav.current) }
            }
        }
    }
}

/** The screens arrive in the next changes; until then each destination shows its name. */
@Composable
private fun ScreenBody(screen: Screen) {
    Text(screen::class.simpleName.orEmpty(), color = Fuwa.meta, style = MaterialTheme.typography.bodyMedium)
}
