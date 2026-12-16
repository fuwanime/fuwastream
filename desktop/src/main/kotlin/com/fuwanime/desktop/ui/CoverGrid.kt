package com.fuwanime.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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

/** Placeholder rows matching real cover cards so nothing jumps when data lands. */
@Composable
fun SkeletonGrid(rows: Int = 2, columns: Int = GRID_COLUMNS) {
    val coverShape = RoundedCornerShape(10.dp)
    val lineShape = RoundedCornerShape(4.dp)
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        repeat(rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(columns) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(coverShape).background(Fuwa.card).border(1.dp, Fuwa.border, coverShape))
                        Box(Modifier.fillMaxWidth(0.82f).height(12.dp).clip(lineShape).background(Fuwa.card))
                        Box(Modifier.fillMaxWidth(0.45f).height(10.dp).clip(lineShape).background(Fuwa.card))
                    }
                }
            }
        }
    }
}
