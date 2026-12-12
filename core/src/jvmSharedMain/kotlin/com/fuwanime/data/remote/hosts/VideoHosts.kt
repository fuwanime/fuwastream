package com.fuwanime.data.remote.hosts

import com.fuwanime.data.StreamSource

/** Resolvers for video hosts whose stream URL is readable without running JavaScript. */
object VideoHosts {
    private val VIDEO_EXT = listOf(".mp4", ".mkv", ".webm", ".m3u8")

    /** [fetch] returns the page body or null on failure; any failure yields an empty list. */
    fun resolve(url: String, label: String, fetch: (String) -> String?): List<StreamSource> = runCatching {
        val direct = when {
            "pixeldrain.com" in url -> pixeldrainDirect(url)
            "filedon." in url -> fetch(url)?.let(::parseFiledon)
            "krakenfiles.com" in url -> fetch(url)?.let(::parseKrakenfiles)
            // Vidhide/StreamWish/FileLions-style players and any other embed: only a packed eval yields a stream.
            else -> fetch(url)?.let(JsUnpacker::unpack)?.let(::parseUnpacked)
        }
        listOfNotNull(direct?.let { StreamSource(it, quality(label, it), label) })
    }.getOrDefault(emptyList())

    /** First `file:"...m3u8..."` (also inside `sources:[{file:...}]`) of an unpacked player script. */
    fun parseUnpacked(script: String): String? =
        Regex("""file\s*:\s*["'](https?://[^"']*\.m3u8[^"']*)["']""").find(script)?.groupValues?.get(1)

    /** https://pixeldrain.com/u/<id> (page) -> https://pixeldrain.com/api/file/<id> (direct file). */
    fun pixeldrainDirect(url: String): String {
        val id = Regex("""pixeldrain\.com/(?:u|api/file)/([A-Za-z0-9]+)""").find(url)?.groupValues?.get(1)
        return id?.let { "https://pixeldrain.com/api/file/$it" } ?: url
    }

    /** Filedon is an Inertia page: the props JSON sits HTML-escaped in div#app[data-page]. */
    fun parseFiledon(html: String): String? {
        val page = Regex("""data-page="([^"]*)"""").find(html)?.groupValues?.get(1) ?: return null
        val json = page.replace("&quot;", "\"").replace("&amp;", "&").replace("\\/", "/")
        // Only a url that points at a video file; the page also carries non-media urls (ziggy routes).
        return Regex(""""url"\s*:\s*"(https?://[^"]+)"""").findAll(json).map { it.groupValues[1] }
            .firstOrNull { u -> VIDEO_EXT.any { u.substringBefore('?').lowercase().endsWith(it) } }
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
