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

    @Test
    fun changeUsernameSendsPatchAndReturnsUpdatedUser() = runBlocking {
        val file = File(tempDir, "auth.json")
        val store = AccountAuthStore(file)
        val baseUrl = server.url("/").toString().trimEnd('/')
        store.save(
            com.fuwanime.data.account.AccountAuthState(
                user = com.fuwanime.data.account.AccountUser("u1", "old_name", null, 1000L),
                accessToken = "acc-1",
                refreshToken = "ref-1",
                serverUrl = baseUrl,
            ),
        )
        val nextAt = 1_700_604_800_000L
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"user":{"id":"u1","username":"new_name","email":null,"createdAt":1000,"usernameNextChangeAt":$nextAt}}"""),
        )

        val client = AccountApiClient(OkHttpClient(), store)
        val res = client.changeUsername("new_name")
        assertTrue(res is AccountResult.Ok)
        val user = (res as AccountResult.Ok).data
        assertEquals("new_name", user.username)
        assertEquals(nextAt, user.usernameNextChangeAt)

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/v1/auth/username", req.path)
        assertEquals("Bearer acc-1", req.getHeader("Authorization"))
        assertTrue(req.body.readUtf8().contains("\"username\":\"new_name\""))

        store.updateUser(user)
        assertEquals("new_name", store.current()?.user?.username)
        assertEquals(nextAt, store.current()?.user?.usernameNextChangeAt)
    }

    @Test
    fun changeUsernameSurfacesCooldownAndConflictCodes() = runBlocking {
        val file = File(tempDir, "auth.json")
        val store = AccountAuthStore(file)
        val baseUrl = server.url("/").toString().trimEnd('/')
        store.save(
            com.fuwanime.data.account.AccountAuthState(
                user = com.fuwanime.data.account.AccountUser("u1", "old_name", null, 1000L),
                accessToken = "acc-1",
                refreshToken = "ref-1",
                serverUrl = baseUrl,
            ),
        )
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":"username_cooldown","nextChangeAt":1}"""))
        server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":"username_taken","message":"Username already taken"}"""))

        val client = AccountApiClient(OkHttpClient(), store)
        val cooldown = client.changeUsername("next_name")
        assertTrue(cooldown is AccountResult.Error)
        assertEquals(429, (cooldown as AccountResult.Error).code)
        val taken = client.changeUsername("taken_name")
        assertEquals(409, (taken as AccountResult.Error).code)
        assertEquals("Username already taken", taken.message)
    }

    @Test
    fun uploadAndDeleteAvatarUseTheProfileAvatarRoute() = runBlocking {
        val file = File(tempDir, "auth.json")
        val store = AccountAuthStore(file)
        val baseUrl = server.url("/").toString().trimEnd('/')
        store.save(
            com.fuwanime.data.account.AccountAuthState(
                user = com.fuwanime.data.account.AccountUser("u1", "old_name", null, 1000L),
                accessToken = "acc-1",
                refreshToken = "ref-1",
                serverUrl = baseUrl,
            ),
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"avatarUrl":"/api/v1/avatars/u1?v=123"}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))

        val client = AccountApiClient(OkHttpClient(), store)
        val up = client.uploadAvatar("image/jpeg", "AAAA")
        assertTrue(up is AccountResult.Ok)
        assertEquals("/api/v1/avatars/u1?v=123", (up as AccountResult.Ok).data)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/v1/profile/avatar", req.path)
        assertEquals("Bearer acc-1", req.getHeader("Authorization"))
        assertTrue(req.body.readUtf8().contains("\"mime\":\"image/jpeg\""))

        val del = client.deleteAvatar()
        assertTrue(del is AccountResult.Ok)
        val req2 = server.takeRequest()
        assertEquals("DELETE", req2.method)
        assertEquals("/api/v1/profile/avatar", req2.path)
        assertEquals(baseUrl, client.serverBaseUrl())
    }
}

