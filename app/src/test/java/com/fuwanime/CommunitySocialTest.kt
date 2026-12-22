package com.fuwanime

import com.fuwanime.data.community.ActivityPage
import com.fuwanime.data.community.FollowPage
import com.fuwanime.data.community.ProfileSettingsRequest
import com.fuwanime.data.community.PublicProfileResponse
import com.fuwanime.data.community.profileBioTooLong
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fuwa Social models, parsing and client-side validation. */
class CommunitySocialTest {
    @Test fun bioLimitMatchesServer() {
        assertFalse(profileBioTooLong(""))
        assertFalse(profileBioTooLong("  " + "a".repeat(200) + "  "))
        assertTrue(profileBioTooLong("a".repeat(201)))
    }

    @Test fun publicProfileJsonParsesWithHiddenCountsAndLists() {
        val json = """{"profile":{"user":{"username":"ciel","name":"Pino","avatarUrl":"/api/v1/avatars/u1?v=5"},"bio":"Anime fan","isPublic":true,"showFollowers":false,"showActivity":true,"followers":null,"following":null,"publicLists":1,"isFollowing":true,"isSelf":false,"joinedAt":1766000000000,"lists":[{"id":"l1","slug":"best-fantasy-ab12","title":"Best Fantasy","description":"","category":"fantasy","itemCount":2,"previewPosters":[],"mediaTypes":["anime"],"likeCount":3,"saveCount":4,"liked":false,"saved":false,"creator":{"username":"ciel"},"publishedAt":1,"updatedAt":2}]}}"""
        val profile = Moshi.Builder().build().adapter(PublicProfileResponse::class.java).fromJson(json)!!.profile
        assertEquals("Pino", profile.user.displayName)
        assertEquals("Anime fan", profile.bio)
        assertNull(profile.followers)
        assertNull(profile.following)
        assertTrue(profile.isFollowing)
        assertEquals("best-fantasy-ab12", profile.lists[0].slug)
    }

    @Test fun followPageAndActivityPageParse() {
        val moshi = Moshi.Builder().build()
        val follows = moshi.adapter(FollowPage::class.java).fromJson(
            """{"items":[{"user":{"username":"fan","name":null},"followedAt":10,"isFollowing":true}],"hasMore":true,"nextCursor":"ts|id"}""",
        )!!
        assertEquals("fan", follows.items[0].user.displayName)
        assertTrue(follows.items[0].isFollowing)
        assertTrue(follows.hasMore)

        val feed = moshi.adapter(ActivityPage::class.java).fromJson(
            """{"items":[{"id":"a1","type":"published_collection","createdAt":5,"actor":{"username":"ciel","name":"Pino"},"list":{"id":"l1","slug":"s","title":"T","description":"","category":"fantasy","itemCount":1,"previewPosters":[],"mediaTypes":["anime"],"likeCount":0,"saveCount":0,"liked":false,"saved":false,"creator":{"username":"ciel"},"publishedAt":1,"updatedAt":1},"targetUser":null},{"id":"a2","type":"followed_user","createdAt":6,"actor":{"username":"a"},"list":null,"targetUser":{"username":"b","name":"Bee"}}],"hasMore":false,"nextCursor":null}""",
        )!!
        assertEquals("published_collection", feed.items[0].type)
        assertEquals("s", feed.items[0].list?.slug)
        assertEquals("Bee", feed.items[1].targetUser?.displayName)
    }

    @Test fun settingsRequestSerializesAllFields() {
        val json = Moshi.Builder().build().adapter(ProfileSettingsRequest::class.java)
            .toJson(ProfileSettingsRequest("bio", true, false, true))
        assertTrue(json.contains("\"bio\":\"bio\""))
        assertTrue(json.contains("\"showFollowers\":false"))
        assertTrue(json.contains("\"isPublic\":true"))
        assertTrue(json.contains("\"showActivity\":true"))
    }
}
