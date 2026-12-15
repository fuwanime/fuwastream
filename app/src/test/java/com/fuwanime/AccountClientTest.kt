package com.fuwanime

import com.fuwanime.data.account.AccountApiClient
import com.fuwanime.data.account.AccountAuthStore
import com.fuwanime.data.account.AccountResult
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AccountClientTest {
    private lateinit var tempDir: File
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("fuwa-account-test").toFile()
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun authStoreSaveAndClearRoundtrip() {
        val file = File(tempDir, "auth.json")
        val store = AccountAuthStore(file)
        assertNull(store.current())

        val state = com.fuwanime.data.account.AccountAuthState(
            user = com.fuwanime.data.account.AccountUser("u1", "sakamoto", "saka@example.com", 1000L),
            accessToken = "acc-1",
            refreshToken = "ref-1",
            serverUrl = "http://localhost",
            lastSyncedAt = 42L,
        )
        store.save(state)
        assertEquals(state, AccountAuthStore(file).current())

        store.updateTokens("acc-2", "ref-2")
        assertEquals("acc-2", store.current()?.accessToken)

        store.clear()
        assertNull(store.current())
    }

    @Test
    fun apiClientRefreshesTokenOn401() = runBlocking {
        val file = File(tempDir, "auth.json")
        val store = AccountAuthStore(file)
        val baseUrl = server.url("/").toString().trimEnd('/')
        store.save(
            com.fuwanime.data.account.AccountAuthState(
                user = com.fuwanime.data.account.AccountUser("u1", "sakamoto", "saka@example.com", 1000L),
                accessToken = "expired-token",
                refreshToken = "valid-refresh",
                serverUrl = baseUrl,
            ),
        )

        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"accessToken":"new-acc","refreshToken":"new-ref"}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"sessions":[]}"""))

        val client = AccountApiClient(OkHttpClient(), store)
        val res = client.sessions()
        assertTrue(res is AccountResult.Ok)
        assertEquals("new-acc", store.current()?.accessToken)
        assertEquals("new-ref", store.current()?.refreshToken)
    }
}

