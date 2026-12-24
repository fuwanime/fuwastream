package com.fuwanime.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fuwanime.R
import com.fuwanime.data.Anime
import com.fuwanime.ui.components.NetImage
import com.fuwanime.ui.components.SkeletonBox
import com.fuwanime.ui.motion.pressScale
import com.fuwanime.ui.motion.sharedKey
import com.fuwanime.ui.motion.sharedPosterKey
import com.fuwanime.ui.theme.LocalMurasaki
import com.fuwanime.util.compactNumber
import com.fuwanime.util.typeLabel

/** Today's titles side by side with their air time; the one that comes next stands out. */
@Composable
fun TodayStrip(slots: List<TodaySlot>, onClick: (Anime) -> Unit, origin: String) {
    val colors = MaterialTheme.colorScheme
    val murasaki = LocalMurasaki.current
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(slots, key = { it.anime.id }) { slot ->
            val next = slot.phase == AirPhase.NEXT
            val accent = when {
                !murasaki -> if (next) colors.onPrimaryContainer else colors.primary
                next -> colors.primary
                else -> colors.onSurfaceVariant
            }
            val status = when (slot.phase) {
                AirPhase.NEXT -> stringResource(R.string.home_live_next)
                AirPhase.AIRED -> stringResource(R.string.home_live_aired)
                AirPhase.LATER, AirPhase.UNKNOWN -> null
            }
            val time = listOfNotNull(slot.time.takeIf { it.isNotBlank() }, status).joinToString(" · ")
            Row(
                Modifier
                    .width(236.dp)
                    .heightIn(min = StripHeight)
                    .clip(StripShape)
                    .background(if (next) colors.primaryContainer else colors.surfaceContainerLow)
                    .clickable(role = Role.Button, onClick = { onClick(slot.anime) }),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                NetImage(slot.anime.poster, Modifier.size(width = 54.dp, height = StripHeight).sharedKey(sharedPosterKey(slot.anime.id, origin)).clip(StripShape))
                Column(Modifier.weight(1f).padding(end = 14.dp, top = 6.dp, bottom = 6.dp)) {
                    if (time.isNotEmpty()) {
                        Text(time, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        slot.anime.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (next) colors.onPrimaryContainer else colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun TodayStripSkeleton() {
    Row(Modifier.padding(start = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SkeletonBox(Modifier.size(236.dp, StripHeight), StripShape)
        SkeletonBox(Modifier.weight(1f).height(StripHeight), StripShape)
    }
}

private val StripHeight = 76.dp
private val StripShape = RoundedCornerShape(20.dp)

/** Most watched titles as numbered capsules, with the view count each one earned. */
@Composable
fun PopularCapsules(items: List<Anime>, onClick: (Anime) -> Unit, origin: String) {
    val res = LocalContext.current.resources
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEachIndexed { index, anime ->
            val press = remember { MutableInteractionSource() }
            val caption = listOf(
                anime.type.takeIf { it.isNotBlank() }?.let { typeLabel(res, it) }.orEmpty(),
                stringResource(R.string.browse_views, compactNumber(res, anime.views)),
            ).filter { it.isNotBlank() }.joinToString(" · ")
            Row(
                Modifier
                    .fillMaxWidth()
                    .pressScale(press)
                    .clip(CircleShape)
                    .background(colors.surfaceContainerLow)
                    .clickable(interactionSource = press, indication = LocalIndication.current, role = Role.Button, onClick = { onClick(anime) })
                    .padding(start = 8.dp, end = 24.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(60.dp)) {
                    NetImage(anime.poster, Modifier.fillMaxSize().sharedKey(sharedPosterKey(anime.id, origin)).clip(CircleShape))
                }
                Column(Modifier.weight(1f)) {
                    Text(anime.title, style = MaterialTheme.typography.titleSmall, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(caption, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
                Text("${index + 1}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = colors.primary)
            }
        }
    }
}
