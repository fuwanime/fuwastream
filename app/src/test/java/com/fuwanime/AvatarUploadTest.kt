package com.fuwanime

import com.fuwanime.ui.profile.AVATAR_UPLOAD_MAX_BYTES
import com.fuwanime.ui.profile.AVATAR_UPLOAD_MAX_EDGE
import com.fuwanime.ui.profile.avatarSampleSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure helpers behind the profile avatar upload (scaling math and limits). */
class AvatarUploadTest {
    @Test fun sampleSizeIsPowerOfTwoKeepingDecodedAboveMaxEdge() {
        assertEquals(1, avatarSampleSize(512, 512, 512))
        assertEquals(1, avatarSampleSize(800, 600, 512))
        assertEquals(2, avatarSampleSize(1024, 1024, 512))
        assertEquals(4, avatarSampleSize(4000, 3000, 512))
        assertEquals(4, avatarSampleSize(1000, 4000, 512))
        assertEquals(1, avatarSampleSize(0, 100, 512))
        assertEquals(1, avatarSampleSize(100, 100, 0))
    }

    @Test fun uploadLimitsStayUnderTheServerContract() {
        assertEquals(512, AVATAR_UPLOAD_MAX_EDGE)
        assertTrue(AVATAR_UPLOAD_MAX_BYTES <= 400 * 1024)
    }
}
