package com.fuwanime

import com.fuwanime.data.backup.BackupCodec
import com.fuwanime.data.backup.BackupFile
import com.fuwanime.data.backup.DavException
import com.fuwanime.data.backup.WebDavClient
import com.fuwanime.data.backup.WebDavConfig
import com.fuwanime.data.backup.davUrl
import com.fuwanime.data.backup.isBackedUpSetting
import com.fuwanime.data.backup.planPut
import com.fuwanime.data.backup.syncWebDav
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class WebDavTest {
    private val server = MockWebServer().apply { start() }
    @After fun stop() = server.shutdown()

    private val http = OkHttpClient.Builder().followRedirects(false).build()
    private val client get() = WebDavClient(http, "Basic x", server.url("/dav/F/").toString(), server.url("/dav/F/fuwanime-backup.json").toString())
    private val empty = BackupFile(createdAt = 1, favorites = emptyList(), history = emptyList(), watchDaily = emptyList(), searches = emptyList(), settings = emptyList())
    private val remoteJson = BackupCodec.encode(empty)

    private fun sync(localEmpty: Boolean = false, merged: MutableList<BackupFile> = mutableListOf()) =
        runBlocking { syncWebDav(client, { localEmpty }, { merged += it }, { empty }) }

    @Test fun httpIsRejectedAndHttpsUrlIsBuilt() {
        assertNull(davUrl("http://nas.local/dav", "F"))
        assertNull(davUrl("not a url", "F"))
        assertEquals("https://h.example/dav/FuwaStream/", davUrl("https://h.example/dav/", "FuwaStream"))
        assertEquals("https://h.example/dav/My%20F/fuwanime-backup.json", davUrl("https://h.example/dav", "/My F/", "fuwanime-backup.json"))
        try { WebDavClient.from(http, WebDavConfig(baseUrl = "http://h.example/", user = "u")); fail() } catch (e: DavException) { assertEquals("https", e.code) }
    }

    @Test fun planPutNeverOverwritesRemoteWithEmptyPhone() {
        assertFalse(planPut(localEmpty = true, remoteExists = true))
        assertTrue(planPut(localEmpty = true, remoteExists = false))
        assertTrue(planPut(localEmpty = false, remoteExists = true))
    }

    @Test fun webdavKeysNeverLeaveInTheBackup() {
        assertFalse(isBackedUpSetting("webdav_password"))
    }

    @Test fun getMergesRemoteThenPutsWithIfMatch() {
        server.enqueue(MockResponse().setBody(remoteJson).setHeader("ETag", "\"e1\""))
        server.enqueue(MockResponse().setResponseCode(204))
        val merged = mutableListOf<BackupFile>()
        assertNull(sync(merged = merged))
        assertEquals(1, merged.size)
        assertEquals("GET", server.takeRequest().method)
        val put = server.takeRequest()
        assertEquals("PUT", put.method)
        assertEquals("\"e1\"", put.getHeader("If-Match"))
    }

    @Test fun missingRemoteIsCreatedWithIfNoneMatch() {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(201))
        assertNull(sync())
        server.takeRequest()
        assertEquals("*", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test fun conflictRetriesOnceFromTheGet() {
        server.enqueue(MockResponse().setBody(remoteJson).setHeader("ETag", "\"e1\""))
        server.enqueue(MockResponse().setResponseCode(412))
        server.enqueue(MockResponse().setBody(remoteJson).setHeader("ETag", "\"e2\""))
        server.enqueue(MockResponse().setResponseCode(204))
        assertNull(sync())
        assertEquals(4, server.requestCount)
        repeat(3) { server.takeRequest() }
        assertEquals("\"e2\"", server.takeRequest().getHeader("If-Match"))
    }

    @Test fun secondConflictGivesUp() {
        repeat(2) {
            server.enqueue(MockResponse().setBody(remoteJson).setHeader("ETag", "\"e\""))
            server.enqueue(MockResponse().setResponseCode(412))
        }
        assertEquals("conflict", sync())
        assertEquals(4, server.requestCount)
    }

    @Test fun emptyPhoneOnlyMergesAndDoesNotPut() {
        server.enqueue(MockResponse().setBody(remoteJson))
        assertNull(sync(localEmpty = true))
        assertEquals(1, server.requestCount)
    }

    @Test fun wrongCredentialsAre401() {
        server.enqueue(MockResponse().setResponseCode(401))
        assertEquals("auth", sync())
    }

    @Test fun redirectsAreRefused() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://evil.example/"))
        assertEquals("redirect", sync())
        assertEquals(1, server.requestCount)
    }

    @Test fun connectionTestUsesPropfindDepth0AndCreatesMissingFolder() {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(201))
        client.test()
        val r = server.takeRequest()
        assertEquals("PROPFIND", r.method)
        assertEquals("0", r.getHeader("Depth"))
        assertEquals("MKCOL", server.takeRequest().method)
    }

    @Test fun connectionTest207IsOk() {
        server.enqueue(MockResponse().setResponseCode(207))
        client.test()
    }
}
