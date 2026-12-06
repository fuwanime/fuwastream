package com.fuwanime.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CrashRedactTest {
    @Test fun urlKeepsOnlySchemeAndHost() {
        assertEquals("failed https://api.shngm.io now", redact("failed https://api.shngm.io/v1/x?token=abc#f now"))
        assertEquals("https://h.example", redact("https://user:pw@h.example:8443/p"))
    }

    @Test fun twoUrls() = assertEquals("a http://x.io b https://y.io", redact("a http://x.io/1?q=2 b https://y.io/z"))

    @Test fun email() = assertEquals("mail <email> end", redact("mail someone.name+tag@example.co.id end"))

    @Test fun ipv4() = assertEquals("peer <ip>:443", redact("peer 192.168.1.20:443"))

    @Test fun ipv6() {
        assertEquals("at <ip> and <ip>", redact("at 2001:db8::1 and fe80::1ff:fe23:4567:890a"))
        assertEquals("time 12:30:45 ok", redact("time 12:30:45 ok"))
    }

    @Test fun longTokenButNotClassNames() {
        assertEquals("id <token>", redact("id " + "aB3dE5gH7jK9mN1pQ3sT5vW7yZ9bC1dE3fG5hJ7k"))
        assertEquals("id <token>", redact("id " + "aBcDeFgHiJkLmNoPqRsTuVwXyZ"))
        assertEquals("java.lang.IllegalArgumentException: boom", redact("java.lang.IllegalArgumentException: boom"))
        assertEquals("Caused by: kotlinx.coroutines.JobCancellationException: x", redact("Caused by: kotlinx.coroutines.JobCancellationException: x"))
        assertEquals("\tat com.fuwanime.data.manga.MangaTranslateV2ChapterTranslator.run(X.kt:1)", redact("\tat com.fuwanime.data.manga.MangaTranslateV2ChapterTranslator.run(X.kt:1)"))
        assertEquals("java.lang.IllegalStateException: boom", redact("java.lang.IllegalStateException: boom"))
    }

    @Test fun paths() {
        assertEquals("open <path> failed", redact("open /storage/emulated/0/Download/x.cbz failed"))
        assertEquals("tree <path>", redact("tree content://com.android.externalstorage.documents/tree/primary%3AManga"))
    }

    @Test fun credentialPairs() {
        assertFalse(redact("Cookie: a=b; c=d").contains("a=b"))
        assertFalse(redact("Authorization: Bearer xyz").contains("xyz"))
        assertFalse(redact("api_key=secret1").contains("secret1"))
    }

    @Test fun widerCredentialPairs() {
        listOf("token=abc1", "Session: abc1", "client_secret=abc1", "auth=abc1", "sid_key: abc1", "sig=abc1",
            "X-Signature=abc1", "cookie=abc1", "bearer=abc1", "SESSIONID=abc1", "\"token\":\"abc1\"", "?a=1&token=abc1&b=2").forEach {
            assertFalse(it, redact("err $it").contains("abc1"))
        }
        assertEquals("err Bearer <removed>", redact("err Bearer abc.def-1"))
        assertEquals("see https://h.io", redact("see https://h.io/p?x=1&access_token=abc1"))
        assertEquals("boom: ok=1 name=x", redact("boom: ok=1 name=x"))
    }

    @Test fun idempotent() {
        val raw = "x https://a.io/p?q=1 b@c.de 10.0.0.1 2001:db8::1 /storage/emulated/0/a Cookie: a=b api_key=zz Authorization: Bearer q token=zz Bearer abc " + "Q".repeat(30) + "1"
        assertEquals(redact(raw), redact(redact(raw)))
    }
}
