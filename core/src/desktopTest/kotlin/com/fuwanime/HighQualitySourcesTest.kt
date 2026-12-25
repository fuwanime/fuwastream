package com.fuwanime

import com.fuwanime.data.remote.AnoboyId
import com.fuwanime.data.remote.AnoboySource
import com.fuwanime.data.remote.OploverzId
import com.fuwanime.data.remote.OploverzSource
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fixtures below are trimmed captures of the live pages (2026-12-24). Oploverz is the 1080p source:
 * its episode payload carries a stream entry per quality and filedon embeds resolve to signed mp4s.
 */
class HighQualitySourcesTest {
    private val opl = OploverzSource(OkHttpClient())
    private val ab = AnoboySource(OkHttpClient())

    // ---------------------------------------------------------------- Oploverz

    private val episodePayload = """
        episode:{content:null,createdAt:"2026-12-22T17:47:25.675Z",downloadUrl:[{format:"mp4",resolutions:[{quality:"1080p",download_links:[{host:"VIKING",url:"https://vikingfile.com/f/Wk1zX3Jdcb"},{host:"FILEDON",url:"https://filedon.co/view/JAYntmkbqu"}]}]}],episodeNumber:"24",id:46450,isDraft:false,releasedAt:"2026-12-22T17:47:25.675Z",streamUrl:[{source:"Nonton Online 1080p",url:"https://filedon.co/embed/RxhjSrinh6"},{source:"Nonton Online 720p",url:"https://filedon.co/embed/DsNOkogbL3"}],subbed:"Sub",title:null}
    """.trimIndent()

    @Test fun episodePayloadReadsEveryQualityAndTheDownloadRows() {
        val entry = opl.parseEpisodePayloadForTest(episodePayload)
        assertEquals("24", entry?.number)
        assertEquals(listOf("1080p", "720p"), entry?.streams?.map { it.label.removePrefix("Nonton Online ") })
        assertTrue(entry?.downloads?.any { it.quality == "1080p" && it.url.contains("filedon.co/view/JAYntmkbqu") } == true)
    }

    @Test fun oploverzIdKeepsTheEpisodeNumberTheSiteUrlNeeds() {
        val episode = OploverzId.episode("chitose-kun-wa-ramune-bin-no-naka", "24")
        assertEquals("opl:chitose-kun-wa-ramune-bin-no-naka:24", episode)
        assertEquals("chitose-kun-wa-ramune-bin-no-naka" to "24", OploverzId.parts(episode))
        assertEquals("chitose-kun-wa-ramune-bin-no-naka" to null, OploverzId.parts(OploverzId.anime("chitose-kun-wa-ramune-bin-no-naka")))
    }

    @Test fun seriesPayloadReadsTitlePosterGenresAndStatus() {
        val html = """
            series:{batchDownloadUrl:[],censored:false,description:"Chitose Is in the Ramune Bottle menceritakan kisah Saku Chitose.",duration:"23 min.",genres:[{id:100,name:"Comedy",slug:"comedy"},{id:118,name:"Harem",slug:"harem"}],poster:"https://backapi.oploverz.ac/uploads/posters/x.jpg",releaseDate:"2025-10-07T00:00:00.000Z",releaseType:"TV",slug:"chitose-kun-wa-ramune-bin-no-naka",status:"Completed",title:"Chitose-kun wa Ramune Bin no Naka",totalEpisodes:24},episodes:[{id:46450,episodeNumber:"24",title:null},{id:46211,episodeNumber:"23",title:null}]
        """.trimIndent()
        val anime = opl.parseSeriesPayloadForTest(html, "chitose-kun-wa-ramune-bin-no-naka")
        assertEquals("Chitose-kun wa Ramune Bin no Naka", anime?.title)
        assertEquals("COMPLETED", anime?.status)
        assertEquals("2025", anime?.year)
        assertEquals(listOf("Comedy", "Harem"), anime?.genres)
        assertEquals("https://backapi.oploverz.ac/uploads/posters/x.jpg", anime?.poster)
        assertTrue(anime?.synopsis?.startsWith("Chitose Is in the Ramune Bottle") == true)
    }

    @Test fun seriesPageEpisodeIdsBecomePlayableEpisodeIds() {
        val html = """episodes:[{id:46450,episodeNumber:"24",title:null},{id:46211,episodeNumber:"23",title:null}],seriesId:55526"""
        val eps = opl.parseEpisodeIdsForTest(html, "chitose-kun-wa-ramune-bin-no-naka")
        assertEquals(listOf("24", "23"), eps.map { it.number })
        assertEquals("opl:chitose-kun-wa-ramune-bin-no-naka:24", eps.first().id)
    }

    // ---------------------------------------------------------------- Anoboy

    @Test fun anoboyDownloadRowsYieldThePixelDrainDirectFile() {
        val html = """
            <div style="padding:8px 0"><strong>480p</strong>
            <a href="https://acefile.co/f/112568235/x">GDrive</a>
            <a href="https://pixeldrain.com/u/snMAafK4">PixelDrain</a></div>
            <div style="padding:8px 0"><strong>720p</strong>
            <a href="https://gofile.io/d/aOOBuptF">Gofile</a>
            <a href="https://pixeldrain.com/u/JMM7a8LZ">PixelDrain</a></div>
        """.trimIndent()
        val rows = ab.parseDownloadRows(html)
        assertEquals(listOf("480p" to "https://pixeldrain.com/api/file/snMAafK4", "720p" to "https://pixeldrain.com/api/file/JMM7a8LZ"), rows)
    }

    @Test fun anoboyEpisodeIdsCarryTheSlugAndSeries() {
        val id = AnoboyId.episode("psyren", "psyren-episode-9-subtitle-indonesia")
        assertEquals("ab:psyren|psyren-episode-9-subtitle-indonesia", id)
        assertEquals("psyren" to "psyren-episode-9-subtitle-indonesia", AnoboyId.parts(id))
        assertEquals("psyren" to null, AnoboyId.parts(AnoboyId.anime("psyren")))
    }

    @Test fun anoboySeriesPageListsEpisodesNewestFirst() {
        val html = """
            <a href="https://anoboy.id/psyren-episode-1-subtitle-indonesia/">1</a>
            <a href="https://anoboy.id/psyren-episode-9-subtitle-indonesia/">9</a>
            <a href="https://anoboy.id/psyren-episode-2-subtitle-indonesia/">2</a>
        """.trimIndent()
        val eps = ab.parseEpisodesForTest(html, "psyren")
        assertEquals(listOf("9", "2", "1"), eps.map { it.number })
        assertEquals("ab:psyren|psyren-episode-9-subtitle-indonesia", eps.first().id)
    }
}
