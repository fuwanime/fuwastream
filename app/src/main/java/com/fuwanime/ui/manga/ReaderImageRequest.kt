package com.fuwanime.ui.manga

import android.content.Context
import coil3.request.ImageRequest
import coil3.request.crossfade

/** One builder for every reader page request, so a preload and the displayed page share cache keys. */
internal fun readerImageRequest(ctx: Context, url: String): ImageRequest =
    ImageRequest.Builder(ctx).data(url).diskCacheKey(url).memoryCacheKey(url).crossfade(false).build()
