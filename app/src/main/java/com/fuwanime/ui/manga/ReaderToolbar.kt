package com.fuwanime.ui.manga

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fuwanime.R

/** Bottom floating toolbar: previous chapter, page slider, next chapter, settings. */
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
            value = sliderValueForPage(page, pageCount),
            steps = (pageCount - 2).coerceAtLeast(0),
            valueRange = 0f..(pageCount - 1).coerceAtLeast(1).toFloat(),
        )
    }
    val interaction = remember { MutableInteractionSource() }
    val dragged by interaction.collectIsDraggedAsState()
    sliderState.onValueChange = {
        sliderState.value = it
        onInteract()
        onPage(pageFromSlider(it, pageCount))
    }
    // Follow the pager/list unless the finger is on the thumb.
    LaunchedEffect(page, pageCount, dragged) {
        if (!dragged) sliderState.value = sliderValueForPage(page, pageCount)
    }
    val pageCd = stringResource(R.string.manga_reader_slider_cd)
    HorizontalFloatingToolbar(expanded = true, modifier = modifier.widthIn(max = 480.dp)) {
        IconButton(onClick = onPrev, enabled = hasPrev) {
            Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.manga_reader_prev))
        }
        if (pageCount > 1) {
            CompositionLocalProvider(LocalLayoutDirection provides if (reversed) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                Slider(
                    state = sliderState,
                    interactionSource = interaction,
                    modifier = Modifier.width(140.dp).semantics { contentDescription = pageCd },
                )
            }
        }
        IconButton(onClick = onNext, enabled = hasNext) {
            Icon(Icons.Rounded.SkipNext, stringResource(R.string.manga_reader_next))
        }
        IconButton(onClick = onSettings) {
            Icon(Icons.Rounded.Settings, stringResource(R.string.ux_reader_settings))
        }
    }
}

/** Compact top pill: back, title, chapter + page (opens the picker), optional translate. Scrim alpha >= 0.6 behind white text. */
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
        modifier.widthIn(max = 480.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 4.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back), tint = Color.White) }
        Column(Modifier.weight(1f, fill = false)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = stringResource(R.string.manga_reader_pick), onClick = onPick),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Text(chapterInfo, color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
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
