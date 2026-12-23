package com.fuwanime.ui.community

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.fuwanime.R
import com.fuwanime.data.community.CommunityList
import com.fuwanime.data.community.PICKS_SORT_MOST_SAVED
import com.fuwanime.data.community.PICKS_SORT_NEWEST
import com.fuwanime.data.community.PICKS_VISIBILITY_PRIVATE
import com.fuwanime.data.community.PICKS_VISIBILITY_UNLISTED
import com.fuwanime.ui.donate.donorInitials

@StringRes
fun picksCategoryLabel(category: String): Int = when (category) {
    "action" -> R.string.picks_cat_action
    "adventure" -> R.string.picks_cat_adventure
    "comedy" -> R.string.picks_cat_comedy
    "drama" -> R.string.picks_cat_drama
    "fantasy" -> R.string.picks_cat_fantasy
    "romance" -> R.string.picks_cat_romance
    "sci-fi" -> R.string.picks_cat_scifi
    "slice_of_life" -> R.string.picks_cat_slice_of_life
    "sports" -> R.string.picks_cat_sports
    "mystery" -> R.string.picks_cat_mystery
    "thriller" -> R.string.picks_cat_thriller
    "horror" -> R.string.picks_cat_horror
    "music" -> R.string.picks_cat_music
    "isekai" -> R.string.picks_cat_isekai
    else -> R.string.picks_cat_other
}

@StringRes
fun picksSortLabel(sort: String): Int = when (sort) {
    PICKS_SORT_NEWEST -> R.string.picks_sort_newest
    PICKS_SORT_MOST_SAVED -> R.string.picks_sort_most_saved
    else -> R.string.picks_sort_trending
}

@StringRes
fun picksMediaLabel(mediaType: String): Int =
    if (mediaType.equals("manga", ignoreCase = true)) R.string.picks_media_manga else R.string.picks_media_anime

@StringRes
fun picksVisibilityLabel(visibility: String): Int = when (visibility) {
    PICKS_VISIBILITY_UNLISTED -> R.string.picks_visibility_unlisted
    PICKS_VISIBILITY_PRIVATE -> R.string.picks_visibility_private
    else -> R.string.picks_visibility_public
}

@StringRes
fun picksVisibilityDesc(visibility: String): Int = when (visibility) {
    PICKS_VISIBILITY_UNLISTED -> R.string.picks_visibility_unlisted_desc
    PICKS_VISIBILITY_PRIVATE -> R.string.picks_visibility_private_desc
    else -> R.string.picks_visibility_public_desc
}

@StringRes
fun picksStatusLabel(list: CommunityList): Int = when {
    list.status == "hidden" -> R.string.picks_status_hidden
    list.visibility == PICKS_VISIBILITY_PRIVATE -> R.string.picks_status_private
    list.visibility == PICKS_VISIBILITY_UNLISTED -> R.string.picks_status_unlisted
    else -> R.string.picks_status_public
}

@StringRes
fun picksReasonLabel(reason: String): Int = when (reason) {
    "spam" -> R.string.picks_reason_spam
    "harassment" -> R.string.picks_reason_harassment
    "inappropriate" -> R.string.picks_reason_inappropriate
    "misleading" -> R.string.picks_reason_misleading
    "copyright" -> R.string.picks_reason_copyright
    else -> R.string.picks_reason_other
}

/** Maps a failed publish/edit request to a specific reason shown under the submit button. */
@StringRes
fun picksSubmitErrorRes(code: Int, message: String): Int = when {
    code == 0 -> R.string.picks_err_network
    code == 400 && message.contains("duplicate", ignoreCase = true) -> R.string.picks_err_duplicate_item
    code == 400 -> R.string.picks_err_validation
    code == 401 -> R.string.picks_login_required
    code == 403 -> R.string.picks_err_forbidden
    code == 404 -> R.string.picks_not_found
    code == 409 -> R.string.picks_version_conflict
    code == 429 -> R.string.picks_rate_limited
    code == 503 -> R.string.picks_err_community_disabled
    else -> R.string.picks_action_failed
}

@StringRes
fun picksErrorRes(code: Int): Int = when (code) {
    0 -> R.string.picks_err_network
    401 -> R.string.picks_login_required
    403 -> R.string.picks_err_forbidden
    404 -> R.string.picks_not_found
    409 -> R.string.picks_version_conflict
    429 -> R.string.picks_rate_limited
    503 -> R.string.picks_err_community_disabled
    else -> R.string.picks_action_failed
}

/** Round creator avatar: uploaded photo over the initials circle (same idea as comments). */
@Composable
fun PicksAvatar(name: String, avatarUrl: String?, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Box(
        modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            donorInitials(name),
            style = if (size >= 32.dp) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        if (avatarUrl != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(avatarUrl).crossfade(120).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
