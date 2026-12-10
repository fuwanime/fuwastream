package com.fuwanime.data.remote.hosts

import com.fuwanime.data.StreamSource

/** Resolvers for video hosts whose stream URL is readable without running JavaScript. */
object VideoHosts {
    /** [fetch] returns the page body or null on failure; unknown hosts and failures yield an empty list. */
    fun resolve(url: String, label: String, fetch: (String) -> String?): List<StreamSource> {
        val direct = when {
            "pixeldrain.com" in url -> pixeldrainDirect(url)
            "filedon." in url -> fetch(url)?.let(::parseFiledon)
            "krakenfiles.com" in url -> fetch(url)?.let(::parseKrakenfiles)
            else -> null
        }
        return listOfNotNull(direct?.let { StreamSource(it, quality(label, it), label) })
    }

    /** https://pixeldrain.com/u/<id> (page) -> https://pixeldrain.com/api/file/<id> (direct file). */
    fun pixeldrainDirect(url: String): String {
        val id = Regex("""pixeldrain\.com/(?:u|api/file)/([A-Za-z0-9]+)""").find(url)?.groupValues?.get(1)
        return id?.let { "https://pixeldrain.com/api/file/$it" } ?: url
    }

    /** Filedon is an Inertia page: the props JSON sits HTML-escaped in div#app[data-page]. */
    fun parseFiledon(html: String): String? {
        val page = Regex("""data-page="([^"]*)"""").find(html)?.groupValues?.get(1) ?: return null
        val json = page.replace("&quot;", "\"").replace("&amp;", "&").replace("\\/", "/")
        return Regex(""""url"\s*:\s*"(https?://[^"]+)"""").find(json)?.groupValues?.get(1)
    }

    fun parseKrakenfiles(html: String): String? {
        val raw = Regex("""<source[^>]+src="([^"]+)"""").find(html)?.groupValues?.get(1)
            ?: Regex("""data-src-url="([^"]+)"""").find(html)?.groupValues?.get(1)
            ?: return null
        return (if (raw.startsWith("//")) "https:$raw" else raw).replace("&amp;", "&")
    }

    /** Height from the label, then the URL (1080/720/480/360), else "Auto". */
    fun quality(label: String, url: String): String {
        val h = Regex("""(1080|720|480|360)""").find(label)?.value ?: Regex("""(1080|720|480|360)""").find(url.substringAfterLast('/'))?.value
        return h?.let { "${it}p" } ?: "Auto"
    }
}
