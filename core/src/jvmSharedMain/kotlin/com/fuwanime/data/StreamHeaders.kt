package com.fuwanime.data

import com.fuwanime.data.remote.AnimekompiSource
import com.fuwanime.data.remote.refererBaseFor
import okhttp3.HttpUrl

/**
 * Headers a video request needs besides the app's defaults: the catalogue [userAgent] always, plus Referer and Origin
 * for Animekompi's stream proxy, which refuses requests that do not look like they come from its own page.
 * [akBase] is the remote override of Animekompi's base URL, when sources.json has one.
 */
fun streamHeaders(url: HttpUrl, userAgent: String, akBase: String?): Map<String, String> {
    val ak = refererBaseFor(url, AnimekompiSource.BASE, akBase)
    return buildMap {
        put("User-Agent", userAgent)
        if (ak != null) { put("Referer", "$ak/"); put("Origin", ak) }
    }
}
