package com.fuwanime.ui.manga

import android.content.Context
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade

/**
 * One builder for every reader page request, so a preload and the displayed page share cache keys.
 * Tall webtoon strips (Shinigami pages are often 690×5,600–7,000) exceed the GPU's maximum texture
 * size on older phones, which renders them as a blank black page when hardware bitmaps are used.
 * Reader pages therefore always decode to a software bitmap.
 */
internal fun readerImageRequest(ctx: Context, url: String): ImageRequest =
    ImageRequest.Builder(ctx).data(url).diskCacheKey(url).memoryCacheKey(url).crossfade(false).allowHardware(false).build()
