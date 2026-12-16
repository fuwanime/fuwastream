package com.fuwanime.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.fuwanime.data.Anime
import com.fuwanime.desktop.theme.Fuwa

/** How far a picture may be enlarged before it turns soft. */
const val MAX_UPSCALE = 1.5f

/** Scale that fits a [source]-sized picture whole inside a [slot], never above [MAX_UPSCALE]. */
fun coverScale(slotWidth: Float, slotHeight: Float, sourceWidth: Float, sourceHeight: Float): Float =
    if (sourceWidth <= 0f || sourceHeight <= 0f) 1f else minOf(slotWidth / sourceWidth, slotHeight / sourceHeight, MAX_UPSCALE)

/** The whole picture, never cropped, and never a blurry upscale. */
val WholeNoBlur = object : ContentScale {
    override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor =
        coverScale(dstSize.width, dstSize.height, srcSize.width, srcSize.height).let { ScaleFactor(it, it) }
}

/** A 2:3 cover slot with crisp hairline border and zero crop. */
@Composable
fun Cover(url: String, modifier: Modifier = Modifier, ground: Color = Fuwa.card, borderColor: Color = Fuwa.border) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .aspectRatio(2f / 3f)
            .clip(shape)
            .background(ground)
            .border(1.dp, borderColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isNotBlank()) AsyncImage(model = url, contentDescription = null, contentScale = WholeNoBlur, modifier = Modifier.fillMaxSize())
    }
}

/** A 2:3 cover card with hover border highlight, optional single corner badge, title and metadata. */
@Composable
fun CoverCard(anime: Anime, meta: String, modifier: Modifier = Modifier, badge: String? = null, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(
        modifier
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.fillMaxWidth()) {
            Cover(
                url = anime.poster,
                modifier = Modifier.fillMaxWidth(),
                borderColor = if (hovered) Fuwa.lavender else Fuwa.border,
            )
            if (!badge.isNullOrBlank()) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xE60B0A0F))
                        .border(1.dp, Fuwa.borderStrong, RoundedCornerShape(6.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text(badge, color = Fuwa.lavender, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                anime.title,
                color = if (hovered) Fuwa.lavender else Fuwa.text,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (meta.isNotBlank()) {
                Text(meta, color = Fuwa.meta, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
