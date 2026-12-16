package com.fuwanime.ui.manga

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fuwanime.R

private val ReaderHudBg = Color(0xD9141418)
private val ReaderHudBorder = Color.White.copy(alpha = 0.14f)
private val ReaderHudAccent = Color(0xFFFFB0C9)

// The slider runs 0..1 (the SliderState default range); steps keep it on whole pages.
private fun fraction(page: Int, pageCount: Int): Float =
    if (pageCount <= 1) 0f else sliderValueForPage(page, pageCount) / (pageCount - 1)

/** Bottom floating HUD toolbar: prev chapter, flexible page slider + live page count, next chapter, settings. */
@Composable
fun ReaderToolbar(
    page: Int,
    pageCount: Int,
    reversed: Boolean,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPage: (Int) -> Unit,
    onInteract: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sliderState = remember(pageCount) {
        SliderState(
            value = fraction(page, pageCount),
            steps = (pageCount - 2).coerceAtLeast(0),
        )
    }
    val interaction = remember { MutableInteractionSource() }
    val dragged by interaction.collectIsDraggedAsState()
    val onChange = { v: Float ->
        sliderState.value = v
        onInteract()
        onPage(pageFromSlider(v * (pageCount - 1), pageCount))
    }
    // Follow the pager/list unless the finger is on the thumb.
    LaunchedEffect(page, pageCount, dragged) {
        if (!dragged) sliderState.value = fraction(page, pageCount)
    }
    val pageCd = stringResource(R.string.manga_reader_slider_cd)
    Row(
        modifier
            .padding(horizontal = 12.dp)
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .clip(CircleShape)
            .background(ReaderHudBg)
            .border(0.5.dp, ReaderHudBorder, CircleShape)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onPrev, enabled = hasPrev) {
            Icon(
                Icons.Rounded.SkipPrevious,
                stringResource(R.string.manga_reader_prev),
                tint = if (hasPrev) Color.White else Color.White.copy(alpha = 0.35f),
            )
        }
        if (pageCount > 1) {
            CompositionLocalProvider(LocalLayoutDirection provides if (reversed) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                Slider(
                    state = sliderState,
                    onValueChange = onChange,
                    interactionSource = interaction,
                    colors = SliderDefaults.colors(
                        thumbColor = ReaderHudAccent,
                        activeTrackColor = ReaderHudAccent,
                        inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                    ),
                    modifier = Modifier.weight(1f).semantics { contentDescription = pageCd },
                )
            }
            Text(
                "${(page + 1).coerceIn(1, pageCount)}/$pageCount",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
        IconButton(onClick = onNext, enabled = hasNext) {
            Icon(
                Icons.Rounded.SkipNext,
                stringResource(R.string.manga_reader_next),
                tint = if (hasNext) Color.White else Color.White.copy(alpha = 0.35f),
            )
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Rounded.Settings, stringResource(R.string.ux_reader_settings), tint = Color.White)
        }
    }
}

/** Compact top pill: back, title, chapter + page (opens the picker), optional translate. Always high-contrast dark obsidian. */
@Composable
fun ReaderInfoPill(
    title: String,
    chapterInfo: String,
    onBack: () -> Unit,
    onPick: () -> Unit,
    translateTint: Color?,
    translateEnabled: Boolean,
    onTranslate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .widthIn(max = 480.dp)
            .clip(CircleShape)
            .background(ReaderHudBg)
            .border(0.5.dp, ReaderHudBorder, CircleShape)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back), tint = Color.White) }
        Column(Modifier.weight(1f, fill = false)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = stringResource(R.string.manga_reader_pick), onClick = onPick),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(chapterInfo, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.Rounded.ArrowDropDown, null, tint = Color.White)
            }
        }
        if (translateTint != null) {
            IconButton(onClick = onTranslate, enabled = translateEnabled) {
                Icon(Icons.Rounded.Translate, stringResource(R.string.manga_reader_translate), tint = translateTint)
            }
        }
    }
}
