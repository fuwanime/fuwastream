package com.fuwanime.ui.profile

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.times
import coil3.compose.AsyncImage
import com.fuwanime.R
import com.fuwanime.data.BorderDef
import com.fuwanime.data.ProfileRules
import java.io.File

/** Default avatar; kept as a legacy constant for tests. */
internal const val AVATAR = "😺"

/**
 * The local avatar with its equipped border, at any size (top bar, sheet, profile).
 * Supports both a user-picked [avatarPath] (falls back to the FuwaStream mascot) and a user-picked
 * [customBorderPath] rendered as an outer circular frame ring around the avatar.
 */
@Composable
fun AvatarWithBorder(
    border: BorderDef?,
    size: Dp,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    avatarPath: String? = null,
    customBorderPath: String? = null,
) {
    val customBorderFile = remember(customBorderPath) {
        customBorderPath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
    }
    val customAvatarFile = remember(avatarPath) {
        avatarPath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
    }
    val ringWidth = max(3.dp, (if (customBorderFile != null) 0.11f else 0.09f) * size)
    val gap = 1.dp
    val surface = MaterialTheme.colorScheme.surface
    val fallback = MaterialTheme.colorScheme.outlineVariant
    val colors = border?.let { b -> ProfileRules.ringColors(b).map { Color(it) } } ?: listOf(fallback, fallback)
    val angle = ringAngle(customBorderFile == null && ProfileRules.ringAnimates(border, reduceMotion))
    Box(
        modifier.size(size).then(
            if (customBorderFile != null) Modifier
            else Modifier.drawBehind {
                val w = ringWidth.toPx()
                // Read the angle here, in the draw phase, so a turning ring never recomposes.
                rotate(angle.value) {
                    drawCircle(Brush.sweepGradient(colors, center), radius = (this.size.minDimension - w) / 2f, style = Stroke(w))
                }
                val g = gap.toPx()
                drawCircle(surface, radius = this.size.minDimension / 2f - w - g / 2f, style = Stroke(g))
            },
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (customBorderFile != null) {
            AsyncImage(
                model = customBorderFile,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(ringWidth)
                    .clip(CircleShape)
                    .background(surface),
            )
        }
        Box(
            Modifier.fillMaxSize().padding(ringWidth + gap).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (customAvatarFile != null) {
                AsyncImage(
                    model = customAvatarFile,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Image(
                    painter = painterResource(R.drawable.fuwa_avatar_mascot),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun ringAngle(animate: Boolean): State<Float> {
    if (!animate) return remember { mutableFloatStateOf(0f) }
    return rememberInfiniteTransition(label = "ring").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(8_000, easing = LinearEasing), RepeatMode.Restart),
        label = "ringAngle",
    )
}
