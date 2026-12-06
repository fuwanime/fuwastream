package com.fuwanime

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import coil3.transition.Transition
import com.fuwanime.ui.manga.readerImageRequest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReaderImageRequestTest {
    @Test fun noCrossfadeAndKeysAreTheUrl() {
        val r = readerImageRequest(ApplicationProvider.getApplicationContext<Context>(), "https://x/p.jpg")
        assertEquals(Transition.Factory.NONE, r.transitionFactory)
        assertEquals("https://x/p.jpg", r.diskCacheKey)
        assertEquals("https://x/p.jpg", r.memoryCacheKey?.key)
    }
}
