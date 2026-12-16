package com.fuwanime.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fuwanime.R
import com.fuwanime.data.manga.cleanGenreName

/** First chip of a filter row: "Genre", or "Genre · 2" while some are picked; opens [GenreSheet]. */
@Composable
fun GenreChip(selectedCount: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selectedCount > 0,
        onClick = onClick,
        shape = CircleShape,
        label = {
            Text(
                if (selectedCount > 0) stringResource(R.string.common_genre_count, selectedCount) else stringResource(R.string.common_genre),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selectedCount > 0) FontWeight.Bold else FontWeight.Medium,
            )
        },
        leadingIcon = { Icon(Icons.Rounded.Tune, null, Modifier.size(16.dp)) },
        trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(18.dp)) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surfaceContainerLow,
            labelColor = colors.onSurfaceVariant,
            iconColor = colors.onSurfaceVariant,
            selectedContainerColor = colors.primary,
            selectedLabelColor = colors.onPrimary,
            selectedLeadingIconColor = colors.onPrimary,
            selectedTrailingIconColor = colors.onPrimary,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selectedCount > 0,
            borderColor = colors.outlineVariant,
            selectedBorderColor = Color.Transparent,
            borderWidth = 1.dp,
            selectedBorderWidth = 0.dp,
        ),
    )
}

/**
 * Unified filter & genre bottom sheet: optional [extraSections] (sort, status, format) above a searchable,
 * progressive-disclosure genre list (top 8 + selected shown by default, expandable with "+N").
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GenreSheet(
    genres: List<Pair<String, String>>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    extraSections: (@Composable () -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val filtered = remember(genres, query) {
        val q = query.trim()
        if (q.isEmpty()) genres else genres.filter { cleanGenreName(it.second).contains(q, ignoreCase = true) }
    }
    val visibleGenres = remember(filtered, selected, expanded, query) {
        if (expanded || query.isNotBlank() || filtered.size <= 10) filtered
        else {
            val top = filtered.take(8)
            val extraSelected = filtered.drop(8).filter { it.first in selected }
            top + extraSelected
        }
    }
    val hiddenCount = (filtered.size - visibleGenres.size).coerceAtLeast(0)

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = colors.surfaceContainerLow) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.common_genre), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (selected.isNotEmpty()) TextButton(onClick = onClear) { Text(stringResource(R.string.common_genre_clear)) }
            }
            if (extraSections != null) {
                Spacer(Modifier.height(8.dp))
                extraSections()
                Spacer(Modifier.height(12.dp))
            }
            if (genres.size > 10) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.common_genre)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, stringResource(R.string.browse_clear), Modifier.size(16.dp)) }
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerHigh,
                        unfocusedContainerColor = colors.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = colors.primary,
                    ),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
                )
            }
            FlowRow(
                Modifier.padding(top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                visibleGenres.forEach { (id, name) ->
                    FuwaChip(
                        label = cleanGenreName(name),
                        selected = id in selected,
                        onClick = { onToggle(id) },
                    )
                }
                if (hiddenCount > 0) {
                    FuwaChip(
                        label = "+$hiddenCount",
                        selected = false,
                        onClick = { expanded = true },
                    )
                }
            }
        }
    }
}
