package com.fuwanime.data.remote.hosts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JsUnpackerTest {
    @Test fun unpacksKnownSampleKeepingEmptyDictionaryTokens() {
        val packed = """eval(function(p,a,c,k,e,d){}('0 1=2("3");1.4({5:[{6:"7://8.9/a/b.c?d=e"}],f:"g.jpg"});',62,18,'var|player|jwplayer|vp|setup|sources|file|https|cdn|test|hls|master|m3u8|t|1|image|x|'.split('|'),0,{}))"""
        assertEquals(
            """var player=jwplayer("vp");player.setup({sources:[{file:"https://cdn.test/hls/master.m3u8?t=1"}],image:"x.jpg"});""",
            JsUnpacker.unpack(packed),
        )
    }

    @Test fun base62UsesLowerThenUpperCase() {
        // index 10 = "a", 36 = "A", 62 = "10"
        val words = (0 until 63).joinToString("|") { "w$it" }
        val packed = "eval(function(p,a,c,k,e,d){}('a A 10 z',62,63,'$words'.split('|'),0,{}))"
        assertEquals("w10 w36 w62 w35", JsUnpacker.unpack(packed))
    }

    @Test fun notPackedReturnsNull() {
        assertNull(JsUnpacker.unpack("var a = 1;"))
    }
}
