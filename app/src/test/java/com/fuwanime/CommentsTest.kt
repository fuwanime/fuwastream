package com.fuwanime

import com.fuwanime.data.comments.CommentDto
import com.fuwanime.data.comments.CommentUser
import com.fuwanime.data.comments.CommentsPage
import com.fuwanime.data.comments.chapterCommentKey
import com.fuwanime.data.comments.episodeCommentKey
import com.fuwanime.data.comments.resolveAvatarUrl
import com.fuwanime.data.comments.seriesCommentKey
import com.fuwanime.ui.comments.groupComments
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Thread keys, reply grouping and DTO parsing for the comments feature. */
class CommentsTest {
    @Test fun seriesKeyMatchesAcrossSourceSpellings() {
        assertEquals("sousounofrieren", seriesCommentKey("Sousou no Frieren"))
        assertEquals(seriesCommentKey("Sousou no Frieren"), seriesCommentKey("  SOUSOU NO FRIEREN  "))
        // Season markers keep different seasons apart, like the source matcher does.
        assertTrue(seriesCommentKey("Mushoku Tensei Season 2") != seriesCommentKey("Mushoku Tensei"))
    }

    @Test fun episodeAndChapterKeysCarryTheUnitNumber() {
        assertEquals("frieren#ep12", episodeCommentKey("Frieren", "12"))
        assertEquals("frieren#ep12.5", episodeCommentKey("Frieren", " 12.5 "))
        assertEquals("frieren#ep0", episodeCommentKey("Frieren", ""))
        assertEquals("chainsawman#ch45", chapterCommentKey("Chainsaw Man", "45"))
        assertEquals("chainsawman#ch0", chapterCommentKey("Chainsaw Man", null))
    }

    @Test fun repliesAttachToTheirParentOldestFirstAndOrphansStayVisible() {
        val root = CommentDto("r1", null, "root", createdAt = 100)
        val older = CommentDto("p1", "r1", "older", createdAt = 110)
        val newer = CommentDto("p2", "r1", "newer", createdAt = 120)
        val orphan = CommentDto("p3", "missing", "orphan", createdAt = 90)
        val threads = groupComments(listOf(older, root, orphan, newer))
        assertEquals(listOf("r1", "p3"), threads.map { it.root.id })
        assertEquals(listOf("p1", "p2"), threads.first().replies.map { it.id })
        assertTrue(threads.last().replies.isEmpty())
    }

    @Test fun displayNameFallsBackToUsername() {
        assertEquals("ciel", CommentUser("ciel", null).displayName)
        assertEquals("ciel", CommentUser("ciel", "  ").displayName)
        assertEquals("Pino", CommentUser("ciel", "Pino").displayName)
    }

    @Test fun commentPageParsesTheServerJson() {
        val json = """{"items":[{"id":"c1","parentId":null,"body":"hai","createdAt":1766000000000,"deleted":false,"mine":true,"user":{"username":"ciel","name":"Pino","avatarUrl":"/api/v1/avatars/u1?v=5"}},{"id":"c2","body":"","createdAt":1,"deleted":true,"mine":false,"user":null}],"hasMore":true,"nextCursor":"2026-12-21 07:00:00.123456+00|c1"}"""
        val page = Moshi.Builder().build().adapter(CommentsPage::class.java).fromJson(json)!!
        assertEquals(2, page.items.size)
        assertEquals("Pino", page.items[0].user?.displayName)
        assertEquals("/api/v1/avatars/u1?v=5", page.items[0].user?.avatarUrl)
        assertEquals(true, page.items[0].mine)
        assertEquals(true, page.items[1].deleted)
        assertEquals(null, page.items[1].user)
        assertEquals(true, page.hasMore)
    }

    @Test fun avatarUrlsResolveAgainstTheServerBase() {
        assertNull(resolveAvatarUrl("https://api.fuwanime.cyou", null))
        assertNull(resolveAvatarUrl("https://api.fuwanime.cyou", "  "))
        assertEquals(
            "https://api.fuwanime.cyou/api/v1/avatars/u1?v=123",
            resolveAvatarUrl("https://api.fuwanime.cyou/", "/api/v1/avatars/u1?v=123"),
        )
        assertEquals(
            "http://10.0.0.5:4000/api/v1/avatars/u1",
            resolveAvatarUrl("http://10.0.0.5:4000", "api/v1/avatars/u1"),
        )
        assertEquals(
            "https://cdn.example/a.png",
            resolveAvatarUrl("https://api.fuwanime.cyou", "https://cdn.example/a.png"),
        )
    }
}
