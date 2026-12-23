package com.fuwanime.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import com.fuwanime.ui.theme.PanelShape
import com.fuwanime.util.compactNumber
import com.fuwanime.util.typeLabel

/** Titles grouped in one rounded panel, a row each: poster, title and [caption]. */
@Composable
fun TitleList(items: List<Anime>, onClick: (Anime) -> Unit, origin: String, caption: @Composable (Anime) -> String?) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(PanelShape).background(colors.surfaceContainerLow)) {
        items.forEachIndexed { index, anime ->
            // Lines up with the text, not the poster, so the group reads as one list.
            if (index > 0) HorizontalDivider(Modifier.padding(start = 82.dp), color = colors.outlineVariant.copy(alpha = 0.5f))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = { onClick(anime) })
                    .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                NetImage(
                    anime.poster,
                    Modifier.size(width = 52.dp, height = 70.dp).sharedKey(sharedPosterKey(anime.id, origin)).clip(MaterialTheme.shapes.medium),
                )
                Column(Modifier.weight(1f)) {
                    Text(anime.title, style = MaterialTheme.typography.titleSmall, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    caption(anime)?.let {
                        Text(it, style = MaterialTheme.typography.labelMedium, color = colors.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                    }
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
fun TitleListSkeleton() {
    SkeletonBox(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(272.dp), PanelShape)
}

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
