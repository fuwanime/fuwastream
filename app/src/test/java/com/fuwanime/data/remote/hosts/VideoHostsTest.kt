package com.fuwanime.data.remote.hosts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoHostsTest {
    private val noFetch: (String) -> String? = { error("no fetch expected") }

    @Test fun pixeldrainPageAndApiUrlsBecomeDirect() {
        assertEquals("https://pixeldrain.com/api/file/Ab12", VideoHosts.pixeldrainDirect("https://pixeldrain.com/u/Ab12"))
        assertEquals("https://pixeldrain.com/api/file/Ab12", VideoHosts.pixeldrainDirect("https://pixeldrain.com/api/file/Ab12?download"))
        assertEquals("https://x.test/a", VideoHosts.pixeldrainDirect("https://x.test/a"))
    }

    @Test fun pixeldrainResolveNeedsNoFetch() {
        val out = VideoHosts.resolve("https://pixeldrain.com/u/Ab12", "Pixel 720p", noFetch)
        assertEquals(1, out.size)
        assertEquals("https://pixeldrain.com/api/file/Ab12", out[0].url)
        assertEquals("720p", out[0].quality)
        assertEquals("Pixel 720p", out[0].server)
    }

    @Test fun filedonReadsUrlFromEscapedDataPage() {
        val html = """<div id="app" data-page="{&quot;component&quot;:&quot;Embed&quot;,&quot;props&quot;:{&quot;url&quot;:&quot;https:\/\/cdn.filedon.test\/v\/ep_1080p.mp4?x=1&amp;y=2&quot;}}"></div>"""
        assertEquals("https://cdn.filedon.test/v/ep_1080p.mp4?x=1&y=2", VideoHosts.parseFiledon(html))
        val out = VideoHosts.resolve("https://filedon.co/embed/abc", "FD", { html })
        assertEquals("1080p", out.single().quality)
    }

    // Real Filedon view pages only carry the app's route table (ziggy url) and a storage path; never emit those.
    @Test fun filedonIgnoresNonVideoUrls() {
        val html = """<div id="app" data-page="{&quot;props&quot;:{&quot;ziggy&quot;:{&quot;url&quot;:&quot;https:\/\/filedon.co&quot;},&quot;files&quot;:{&quot;path&quot;:&quot;uploads\/x.mp4&quot;}}}"></div>"""
        assertEquals(null, VideoHosts.parseFiledon(html))
        assertTrue(VideoHosts.resolve("https://filedon.co/view/abc", "FD", { html }).isEmpty())
    }

    @Test fun krakenfilesSourceTagAndDataSrcUrl() {
        assertEquals("https://s1.kraken.test/a.mp4", VideoHosts.parseKrakenfiles("""<video><source src="//s1.kraken.test/a.mp4" type="video/mp4"></video>"""))
        assertEquals("https://s1.kraken.test/b.mp4", VideoHosts.parseKrakenfiles("""<div data-src-url="https://s1.kraken.test/b.mp4"></div>"""))
        assertEquals(null, VideoHosts.parseKrakenfiles("<html></html>"))
    }

    @Test fun qualityFromLabelThenUrlElseAuto() {
        assertEquals("480p", VideoHosts.quality("Server 480p", "https://a/b.mp4"))
        assertEquals("360p", VideoHosts.quality("Server", "https://a/b_360p.mp4"))
        assertEquals("Auto", VideoHosts.quality("Server", "https://a/b.mp4"))
    }

    @Test fun unknownHostAndFailedFetchGiveEmpty() {
        assertTrue(VideoHosts.resolve("https://unknown.test/e/1", "X", noFetch).isEmpty())
        assertTrue(VideoHosts.resolve("https://filedon.co/embed/abc", "X", { null }).isEmpty())
    }

    private val packedPage = """<script>eval(function(p,a,c,k,e,d){}('0 1=2("3");1.4({5:[{6:"7://8.9/a/b.c?d=e"}],f:"g.jpg"});',62,18,'var|player|jwplayer|vp|setup|sources|file|https|cdn|test|hls|master|m3u8|t|1|image|x|'.split('|'),0,{}))</script>"""

    @Test fun packedPlayerYieldsM3u8() {
        val out = VideoHosts.resolve("https://vidhide.test/e/abc", "AK VH", { packedPage })
        assertEquals("https://cdn.test/hls/master.m3u8?t=1", out.single().url)
        assertEquals("Auto", out.single().quality)
        assertEquals("AK VH", out.single().server)
    }

    @Test fun m3u8FromSourcesArrayAndPlainFile() {
        assertEquals("https://a.test/x.m3u8", VideoHosts.parseUnpacked("""sources:[{file:"https://a.test/x.m3u8"}]"""))
        assertEquals("https://a.test/y.m3u8", VideoHosts.parseUnpacked("""player({file:'https://a.test/y.m3u8'})"""))
        assertEquals(null, VideoHosts.parseUnpacked("nothing here"))
    }

    @Test fun unknownHostWithPackedEvalStillResolves() {
        assertEquals(1, VideoHosts.resolve("https://some.test/e/1", "X", { packedPage }).size)
    }
}
