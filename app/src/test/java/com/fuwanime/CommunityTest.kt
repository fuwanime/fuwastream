package com.fuwanime

import com.fuwanime.data.account.AccountApiClient
import com.fuwanime.data.account.AccountAuthState
import com.fuwanime.data.account.AccountAuthStore
import com.fuwanime.data.account.AccountResult
import com.fuwanime.data.account.AccountUser
import com.fuwanime.data.community.CommunityListResponse
import com.fuwanime.data.community.CommunityPage
import com.fuwanime.data.community.CreateListRequest
import com.fuwanime.data.community.PICKS_DESCRIPTION_MAX
import com.fuwanime.data.community.PICKS_TITLE_MAX
import com.fuwanime.data.community.PicksDraftItem
import com.fuwanime.data.community.PicksIssue
import com.fuwanime.data.community.PublishedListsCodec
import com.fuwanime.data.community.PublishedRef
import com.fuwanime.data.community.picksClientRef
import com.fuwanime.data.community.picksDraftItemToInput
import com.fuwanime.data.community.picksIssue
import com.fuwanime.data.community.picksShareUrl
import com.fuwanime.data.matchKey
import com.fuwanime.ui.community.picksSubmitErrorRes
import com.squareup.moshi.Moshi
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Fuwa Picks validation, local→API mapping, published-list storage and API parsing. */
class CommunityTest {
    @get:Rule val tempDir = TemporaryFolder()

    private lateinit var server: MockWebServer

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After fun tearDown() {
        server.shutdown()
    }

    @Test fun publishErrorReasonsAreSpecific() {
        assertEquals(R.string.picks_err_duplicate_item, picksSubmitErrorRes(400, "Duplicate canonicalKey in items"))
        assertEquals(R.string.picks_err_validation, picksSubmitErrorRes(400, "validation_error"))
        assertEquals(R.string.picks_login_required, picksSubmitErrorRes(401, "unauthorized"))
        assertEquals(R.string.picks_err_forbidden, picksSubmitErrorRes(403, "forbidden"))
        assertEquals(R.string.picks_not_found, picksSubmitErrorRes(404, "not_found"))
        assertEquals(R.string.picks_version_conflict, picksSubmitErrorRes(409, "version_conflict"))
        assertEquals(R.string.picks_rate_limited, picksSubmitErrorRes(429, "rate_limited"))
        assertEquals(R.string.picks_err_community_disabled, picksSubmitErrorRes(503, "community_disabled"))
        assertEquals(R.string.picks_err_network, picksSubmitErrorRes(0, "network"))
    }

    @Test fun issueMirrorsServerBounds() {
        assertEquals(PicksIssue.TITLE_LENGTH, picksIssue("ab", "", 1))
        assertEquals(PicksIssue.TITLE_LENGTH, picksIssue("  ab  ", "", 1))
        assertEquals(PicksIssue.TITLE_LENGTH, picksIssue("x".repeat(PICKS_TITLE_MAX + 1), "", 1))
        assertNull(picksIssue("abc", "", 1))
        assertEquals(PicksIssue.DESCRIPTION_LENGTH, picksIssue("abc", "x".repeat(PICKS_DESCRIPTION_MAX + 1), 1))
        assertNull(picksIssue("abc", "x".repeat(PICKS_DESCRIPTION_MAX), 1))
        assertEquals(PicksIssue.ITEMS_COUNT, picksIssue("abc", "", 0))
        assertEquals(PicksIssue.ITEMS_COUNT, picksIssue("abc", "", 101))
        assertNull(picksIssue("abc", "", 100))
    }

    @Test fun draftItemMapsMediaTypeCanonicalKeyAndHttpsPoster() {
        val anime = picksDraftItemToInput(
            PicksDraftItem("Mushoku Tensei Season 2", "https://cdn.example/p.jpg", "ANIME", "id-1"),
        )
        assertEquals("anime", anime.mediaType)
        assertEquals(matchKey("Mushoku Tensei Season 2"), anime.canonicalKey)
        assertEquals("https://cdn.example/p.jpg", anime.posterUrl)
        assertEquals("id-1", anime.sourceId)
        assertNull(anime.note)

        val manga = picksDraftItemToInput(PicksDraftItem("  One Piece  ", "http://insecure.example/p.jpg", "MANGA", ""))
        assertEquals("manga", manga.mediaType)
        assertEquals("One Piece", manga.title)
        assertNull(manga.posterUrl)
        assertNull(manga.sourceId)
    }

    @Test fun shareUrlAndClientRefAreStable() {
        assertEquals("https://stream.fuwanime.cyou/picks/best-fantasy-ab12", picksShareUrl("best-fantasy-ab12"))
        assertEquals("local-list-42", picksClientRef(42L))
    }

    @Test fun publishedCodecRoundTripsAndDropsGarbage() {
        val encoded = PublishedListsCodec.encode(mapOf(7L to PublishedRef("lid", "slug-1"), 9L to PublishedRef("lid2", "slug-2")))
        val decoded = PublishedListsCodec.decode(encoded)
        assertEquals(2, decoded.size)
        assertEquals(PublishedRef("lid", "slug-1"), decoded[7L])
        assertEquals(PublishedRef("lid2", "slug-2"), decoded[9L])
        assertTrue(PublishedListsCodec.decode(null).isEmpty())
        assertTrue(PublishedListsCodec.decode("not json").isEmpty())
        assertTrue(PublishedListsCodec.decode("""{"x":"y","1":{"id":"a","slug":"b"}}""").isEmpty())
    }

    @Test fun feedAndDetailJsonParseIntoModels() {
        val moshi = Moshi.Builder().build()
        val feedJson = """{"items":[{"id":"l1","slug":"best-fantasy-ab12","title":"Best Fantasy","description":"Picks","category":"fantasy","itemCount":2,"previewPosters":["https://cdn/p.jpg"],"mediaTypes":["anime","manga"],"likeCount":3,"saveCount":5,"liked":true,"saved":false,"creator":{"username":"ciel","name":"Pino","avatarUrl":"/api/v1/avatars/u1?v=5"},"publishedAt":1766000000000}],"hasMore":true,"nextCursor":"c1"}"""
        val page = moshi.adapter(CommunityPage::class.java).fromJson(feedJson)!!
        assertEquals(1, page.items.size)
        val card = page.items[0]
        assertEquals("best-fantasy-ab12", card.slug)
        assertEquals("Pino", card.creator?.displayName)
        assertTrue(card.liked)
        assertNull(card.version)
        assertTrue(page.hasMore)

        val detailJson = """{"list":{"id":"l1","slug":"best-fantasy-ab12","title":"Best Fantasy","description":"","category":"fantasy","visibility":"public","status":"published","version":3,"itemCount":1,"previewPosters":[],"mediaTypes":["anime"],"likeCount":0,"saveCount":0,"liked":false,"saved":false,"creator":{"username":"ciel"},"publishedAt":1766000000000,"updatedAt":1766000001000,"items":[{"id":"i1","mediaType":"anime","canonicalKey":"frieren","title":"Frieren","posterUrl":null,"note":"Start here","position":0}]}}"""
        val detail = moshi.adapter(CommunityListResponse::class.java).fromJson(detailJson)!!.list
        assertEquals(3, detail.version)
        assertEquals("published", detail.status)
        assertEquals("frieren", detail.items[0].canonicalKey)
        assertEquals("Start here", detail.items[0].note)
        assertEquals("ciel", detail.creator?.displayName)
    }

    @Test fun apiClientFeedSendsParamsAndParsesPage() = runBlocking {
        val store = AccountAuthStore(File(tempDir.root, "auth.json"))
        store.save(
            AccountAuthState(
                user = AccountUser("u1", "viewer", null, 1000L),
                accessToken = "viewer-token",
                refreshToken = "viewer-refresh",
                serverUrl = server.url("/").toString().trimEnd('/'),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"items":[{"id":"l1","slug":"s","title":"T","description":"","category":"comedy","itemCount":1,"previewPosters":[],"mediaTypes":["manga"],"likeCount":2,"saveCount":1,"liked":true,"saved":true,"creator":{"username":"u"},"publishedAt":1}],"hasMore":false,"nextCursor":null}""",
            ),
        )
        val client = AccountApiClient(OkHttpClient(), store)
        val res = client.communityFeed(sort = "most_saved", category = "comedy", mediaType = "manga", query = "frieren", limit = 10)
        assertTrue(res is AccountResult.Ok)
        val page = (res as AccountResult.Ok).data
        assertEquals("s", page.items[0].slug)
        assertTrue(page.items[0].liked)
        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertTrue(req.path!!.startsWith("/api/v1/community/lists?"))
        assertTrue(req.path!!.contains("sort=most_saved"))
        assertTrue(req.path!!.contains("category=comedy"))
        assertTrue(req.path!!.contains("mediaType=manga"))
        assertTrue(req.path!!.contains("q=frieren"))
        assertTrue(req.path!!.contains("limit=10"))
        assertEquals("Bearer viewer-token", req.getHeader("Authorization"))
    }

    @Test fun apiClientDetailLikePublishAndConflict() = runBlocking {
        val store = AccountAuthStore(File(tempDir.root, "auth.json"))
        val baseUrl = server.url("/").toString().trimEnd('/')
        store.save(
            AccountAuthState(
                user = AccountUser("u1", "ciel", null, 1000L),
                accessToken = "acc-1",
                refreshToken = "ref-1",
                serverUrl = baseUrl,
            ),
        )
        val client = AccountApiClient(OkHttpClient(), store)

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"list":{"id":"l1","slug":"s","title":"T","description":"","category":"fantasy","visibility":"public","status":"published","version":2,"itemCount":1,"previewPosters":[],"mediaTypes":["anime"],"likeCount":0,"saveCount":0,"liked":false,"saved":false,"creator":{"username":"ciel"},"publishedAt":1,"updatedAt":1,"items":[]}}"""))
        val detail = client.communityDetail("s")
        assertTrue(detail is AccountResult.Ok)
        assertEquals(2, (detail as AccountResult.Ok).data.version)
        assertEquals("/api/v1/community/lists/s", server.takeRequest().path)

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"liked":true,"likeCount":4}"""))
        val like = client.likeCommunityList("l1", like = true)
        assertEquals(4, (like as AccountResult.Ok).data.likeCount)
        val likeReq = server.takeRequest()
        assertEquals("POST", likeReq.method)
        assertEquals("/api/v1/community/lists/l1/like", likeReq.path)
        assertEquals("Bearer acc-1", likeReq.getHeader("Authorization"))

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"liked":false,"likeCount":3}"""))
        val unlike = client.likeCommunityList("l1", like = false)
        assertEquals(false, (unlike as AccountResult.Ok).data.liked)
        assertEquals("DELETE", server.takeRequest().method)

        server.enqueue(MockResponse().setResponseCode(201).setBody("""{"list":{"id":"new","slug":"my-list-ab12","title":"My List","description":"","category":"fantasy","visibility":"public","status":"published","version":1,"itemCount":1,"previewPosters":[],"mediaTypes":["anime"],"likeCount":0,"saveCount":0,"liked":false,"saved":false,"creator":{"username":"ciel"},"publishedAt":1,"updatedAt":1,"items":[]}}"""))
        val publish = client.publishCommunityList(
            CreateListRequest(
                title = "My List",
                description = "",
                category = "fantasy",
                visibility = "public",
                clientRef = "local-list-1",
                items = listOf(picksDraftItemToInput(PicksDraftItem("Frieren", "https://cdn/p.jpg", "ANIME", ""))),
            ),
        )
        assertEquals("my-list-ab12", (publish as AccountResult.Ok).data.slug)
        val pubReq = server.takeRequest()
        assertEquals("POST", pubReq.method)
        assertEquals("/api/v1/community/lists", pubReq.path)
        assertTrue(pubReq.body.readUtf8().contains("\"clientRef\":\"local-list-1\""))

        server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":"version_conflict","version":3}"""))
        val conflict = client.deleteCommunityList("new")
        // Any error path surfaces the status code; conflict expiry is mapped by the UI layer.
        assertEquals(409, (conflict as AccountResult.Error).code)
        assertEquals("DELETE", server.takeRequest().method)
    }
}
