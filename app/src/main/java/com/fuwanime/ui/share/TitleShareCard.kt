package com.fuwanime.ui.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.fuwanime.R
import com.fuwanime.ui.components.NetImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * What the 4:5 share card shows for one title.
 *
 * The card is built from [Anime] rather than the watch payload: sharing belongs to the detail screen,
 * where the user is deciding what to watch, not to the player where they are already watching.
 */
data class ShareCardContent(
    val title: String,
    val poster: String,
    val genres: List<String>,
    val metaLine: String,
    val episodeLine: String?,
    /** Public web URL the caption links to; also printed on the card as text. */
    val link: String,
    val linkLabel: String,
)

/** Host shown both in the caption and printed on the card. */
const val SHARE_HOST = "stream.fuwanime.cyou"

/**
 * Builds the share content for [anime].
 *
 * The web app serves `/anime/<id>`, and the id is already percent-encoded in the catalog, so the
 * link uses it verbatim — re-encoding would double the `%` and break the route.
 */
fun shareCardFor(
    title: String,
    poster: String,
    genres: List<String>,
    id: String,
    metaLine: String,
    episodeLine: String?,
): ShareCardContent {
    val link = "https://$SHARE_HOST/anime/${id.trim()}"
    return ShareCardContent(
        title = title,
        poster = poster,
        genres = genres.take(3),
        metaLine = metaLine,
        episodeLine = episodeLine,
        link = link,
        linkLabel = SHARE_HOST,
    )
}

/** Caption that travels with the image: a readable sentence plus the deep link. */
fun shareCaption(context: Context, content: ShareCardContent): String =
    context.getString(R.string.share_caption, content.title, content.link)

/**
 * The shareable card. Fixed dark palette on purpose: the shared file must look the same whatever
 * theme the sender uses and whatever the receiving app does to the image.
 */
@Composable
fun TitleShareCard(content: ShareCardContent, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(4f / 5f)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.verticalGradient(listOf(CardBg, CardBgEnd))),
    ) {
        NetImage(content.poster, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        // Scrim: keeps the text readable over bright artwork.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to CardBg.copy(alpha = 0.50f),
                        0.42f to CardBgEnd.copy(alpha = 0.88f),
                        1f to CardBgEnd,
                    ),
                ),
        )
        Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = CardAccent)) { append("fuwa") }
                    withStyle(SpanStyle(color = Color.White)) { append("stream") }
                },
                fontFamily = FontFamily.Default,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 20.sp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    content.title,
                    color = Color.White,
                    fontFamily = FontFamily.Default,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 28.sp,
                    lineHeight = 32.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                content.episodeLine?.let {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        it,
                        color = CardAccent,
                        fontFamily = FontFamily.Default,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                    )
                }
                if (content.metaLine.isNotBlank()) {
                    Text(
                        content.metaLine,
                        color = Color.White.copy(alpha = 0.78f),
                        fontFamily = FontFamily.Default,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (content.genres.isNotEmpty()) {
                    Text(
                        content.genres.joinToString(" · "),
                        color = Color.White.copy(alpha = 0.60f),
                        fontFamily = FontFamily.Default,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                content.linkLabel,
                color = Color.White.copy(alpha = 0.62f),
                fontFamily = FontFamily.Default,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.End),
            )
        }
    }
}

private val CardBg = Color(0xFF14121A)
private val CardBgEnd = Color(0xFF201C29)

/** Purple accent, fixed so the card does not change with the app theme. */
private val CardAccent = Color(0xFFB69CFF)

/**
 * Writes [bitmap] into the shared cache dir and opens the system chooser with [caption].
 *
 * Returns false when no app can receive an image, so the caller can show a message instead of
 * crashing on devices without a share target.
 */
suspend fun shareBitmap(context: Context, bitmap: Bitmap, fileName: String, caption: String): Boolean {
    val file = withContext(Dispatchers.IO) {
        File(context.cacheDir, "share").apply { mkdirs() }.resolve(fileName).also { target ->
            target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        // The caption carries the deep link so a share into WhatsApp keeps the tappable URL.
        putExtra(Intent.EXTRA_TEXT, caption)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return runCatching {
        context.startActivity(Intent.createChooser(send, caption))
        true
    }.getOrDefault(false)
}

/** Filesystem-safe name derived from the title. */
internal fun ShareCardContent.fileName(): String =
    "fuwa-" + title.lowercase()
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')
        .take(32)
        .ifBlank { "title" } + ".png"
