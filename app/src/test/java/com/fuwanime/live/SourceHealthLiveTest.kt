package com.fuwanime.live

import android.app.Application
import com.fuwanime.data.manga.KakaMangaSource
import com.fuwanime.data.manga.KomikuSource
import com.fuwanime.data.manga.MangaParkSource
import com.fuwanime.data.manga.RawkumaSource
import com.fuwanime.data.manga.ShinigamiApi
import com.fuwanime.data.manga.ShinigamiSource
import com.fuwanime.data.manga.WebtoonSource
import com.fuwanime.data.novel.NovelSource
import com.fuwanime.data.remote.AnimekompiSource
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Daily live check of every source with the production classes. Skipped unless LIVE_SOURCES=1, so
 * the normal unit-test run (and ci-test.sh) stays offline. Writes build/source-health/result.json.
 * Run by .github/workflows/source-health.yml.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SourceHealthLiveTest {
    /** One known, long-lived title per source (the novel source is probed through its catalogue page). */
    private val titles = mapOf(
        "sh" to "Solo Leveling", "km" to "Solo Leveling", "wt" to "Tower of God", "kk" to "One Piece",
        "mp" to "One Piece", "rk" to "One Piece", "ak" to "One Piece",
    )

    @Volatile private var last: HttpProbe? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .addInterceptor(Interceptor { chain ->
            // Same browser-like headers the app adds for Shinigami (FuwaApp.mangaHttpClient).
            val req = chain.request().let {
                if (it.url.host == "api.shinigami.io") {
                    it.newBuilder().header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36")
                        .header("Accept", "application/json").build()
                } else it
            }
            try {
                chain.proceed(req).also { r ->
                    val body = r.peekBody(4096).string()
                    last = HttpProbe(
                        code = r.code, bodyLength = body.length,
                        challenge = "Just a moment" in body || r.header("cf-mitigated") != null,
                        crossHostRedirect = r.request.url.host != req.url.host,
                        json = r.header("Content-Type")?.contains("json") == true,
                    )
                }
            } catch (e: java.io.IOException) {
                last = null
                throw e
            }
        })
        .build()

    /** Runs one step; null result means the step was not reached. */
    private fun <T> step(name: String, out: MutableList<Triple<String, Health, String>>, block: suspend () -> List<T>): List<T>? {
        last = null
        var failure: Exception? = null
        val list = try { runBlocking { block() } } catch (e: Exception) { failure = e; emptyList() }
        val health = classifyHealth(last, failure, emptyResult = list.isEmpty())
        out += Triple(name, health, sanitizeDetail(failure?.let { "${it::class.simpleName}: ${it.message}" } ?: "${list.size} items, http ${last?.code}"))
        return list.takeIf { health == Health.OK }
    }

    private fun probe(id: String, search: suspend () -> List<String>, chapters: suspend (String) -> List<String>, pages: suspend (String) -> List<String>): JSONObject {
        val log = mutableListOf<Triple<String, Health, String>>()
        val found = step("search", log) { search() }
        val chapterIds = found?.let { step("chapters", log) { chapters(it.first()) } }
        chapterIds?.let { step("pages", log) { pages(it.first()) } }
        val bad = log.last()
        return JSONObject().put("id", id).put("status", bad.second.name.lowercase())
            .put("step", bad.first).put("detail", bad.third)
    }

    @Test fun liveSources() {
        assumeTrue("LIVE_SOURCES=1 not set", System.getenv("LIVE_SOURCES") == "1")
        val sh = ShinigamiSource(ShinigamiApi.create(client)); val km = KomikuSource(client)
        val wt = WebtoonSource(client); val kk = KakaMangaSource(client)
        val mp = MangaParkSource(client); val rk = RawkumaSource(client); val ak = AnimekompiSource(client)
        val novel = NovelSource(client)
        // Mutable list: the novel probe is appended separately (see the note at its block).
        val results = mutableListOf(
            probe("sh", { sh.browse(null, titles["sh"]).items.map { it.id } }, { sh.chapters(it).map { c -> c.id } }, { sh.pages(it) }),
            probe("km", { km.search(titles["km"]!!).map { it.id } }, { km.chapters(it).map { c -> c.id } }, { km.pages(it) }),
            probe("wt", { wt.search(titles["wt"]!!).map { it.id } }, { wt.chapters(it).map { c -> c.id } }, { wt.pages(it) }),
            probe("kk", { kk.search(titles["kk"]!!).map { it.id } }, { kk.chapters(it).map { c -> c.id } }, { kk.pages(it) }),
            probe("mp", { mp.search(titles["mp"]!!).map { it.id } }, { mp.chapters(it).map { c -> c.id } }, { mp.pages(it) }),
            probe("rk", { rk.search(titles["rk"]!!).map { it.id } }, { rk.chapters(it).map { c -> c.id } }, { rk.pages(it) }),
            // probe() feeds the chapter step's value into the pages step, but for novels that value
            // is a chapter *number* while chapterText() needs the novel *slug* — the old lambda
            // therefore requested /novel/<number>/chapter-1 and got a 404. Probe one chapter of the
            // first browsed slug directly instead of chaining through the chapter number.
        )
        // Animekompi: search("One Piece") returns Movies first, and a movie's only sources are embed
        // hosts (short.icu, berkasdrive, terabox) that need JavaScript — 0 resolvable streams, which
        // reads as a broken source. The TV series resolves through its Blogger source, so probe that
        // instead of whatever ranks first.
        results += runBlocking {
            val hits = ak.search(titles["ak"]!!)
            val tv = hits.firstOrNull { it.type.equals("TV", ignoreCase = true) } ?: hits.firstOrNull()
            val eps = if (tv == null) emptyList() else runCatching { ak.episodes(tv.id) }.getOrDefault(emptyList())
            val ep = eps.firstOrNull()
            val sources = if (ep == null) emptyList() else runCatching { ak.stream(ep.id).sources }.getOrDefault(emptyList())
            JSONObject().put("id", "ak")
                .put("status", if (sources.isNotEmpty()) "ok" else "broken")
                .put("step", if (tv == null) "search" else if (eps.isEmpty()) "episodes" else "stream")
                .put(
                    "detail",
                    if (sources.isNotEmpty()) "${sources.size} sources from a ${tv?.type ?: "?"} title"
                    else "0 sources (${tv?.type ?: "no tv result"})",
                )
        }
        results += runBlocking {
            val slug = novel.browse().firstOrNull()?.slug
            val pages = if (slug == null) emptyList() else {
                val text = runCatching { novel.chapterText(slug, 1) }.getOrNull().orEmpty()
                listOf(text).filter { it.isNotBlank() }
            }
            JSONObject().put("id", "nv").put("status", if (pages.isNotEmpty()) "ok" else "broken")
                .put("step", "pages").put("detail", "${pages.size} item(s) from chapter-1 of the first browsed slug")
        }
        val dir = File("build/source-health").apply { mkdirs() }
        File(dir, "result.json").writeText(JSONArray(results).toString(2))
        println(results.joinToString("\n"))
    }
}
