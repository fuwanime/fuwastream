package com.fuwanime.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.fuwanime.desktop.theme.Fuwa

const val GRID_COLUMNS = 6

/** One row of the cover grid; short rows keep their column width so covers never stretch. */
@Composable
fun <T> GridRow(items: List<T>, columns: Int = GRID_COLUMNS, cell: @Composable (T, Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items.forEach { cell(it, Modifier.weight(1f)) }
        repeat(columns - items.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** Placeholder rows with the size of real covers, so nothing jumps when the data lands. */
@Composable
fun SkeletonGrid(rows: Int = 2, columns: Int = GRID_COLUMNS) {
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        repeat(rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(columns) { Box(Modifier.weight(1f).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(Fuwa.card)) }
            }
        }
    }
}
