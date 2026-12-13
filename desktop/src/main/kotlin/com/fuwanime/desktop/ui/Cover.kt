package com.fuwanime.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.fuwanime.data.Anime
import com.fuwanime.desktop.theme.Fuwa

/** How far a picture may be enlarged before it turns to mush. */
const val MAX_UPSCALE = 1.5f

/** Scale that fits a [source]-sized picture whole inside a [slot], never above [MAX_UPSCALE]. */
fun coverScale(slotWidth: Float, slotHeight: Float, sourceWidth: Float, sourceHeight: Float): Float =
    if (sourceWidth <= 0f || sourceHeight <= 0f) 1f else minOf(slotWidth / sourceWidth, slotHeight / sourceHeight, MAX_UPSCALE)

/** The whole picture, never cropped, and never a blurry upscale: a small source stays small on the card ground. */
val WholeNoBlur = object : ContentScale {
    override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor =
        coverScale(dstSize.width, dstSize.height, srcSize.width, srcSize.height).let { ScaleFactor(it, it) }
}

/** A 2:3 cover slot. [ground] shows while loading and around a picture of another shape; pass the next lightness step when the slot sits on a card. */
@Composable
fun Cover(url: String, modifier: Modifier = Modifier, ground: Color = Fuwa.card) {
    Box(modifier.aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(ground), contentAlignment = Alignment.Center) {
        if (url.isNotBlank()) AsyncImage(model = url, contentDescription = null, contentScale = WholeNoBlur, modifier = Modifier.fillMaxSize())
    }
}

/** A cover with its title and one line of meta under it: the unit of every grid. */
@Composable
fun CoverCard(anime: Anime, meta: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Cover(anime.poster, Modifier.fillMaxWidth())
        Text(anime.title, color = Fuwa.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        if (meta.isNotBlank()) Text(meta, color = Fuwa.meta, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
    }
}
