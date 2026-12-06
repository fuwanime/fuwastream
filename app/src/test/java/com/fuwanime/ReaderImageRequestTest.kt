package com.fuwanime

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fuwanime.ui.manga.readerImageRequest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReaderImageRequestTest {
    @Test fun keysAreTheUrl() {
        val r = readerImageRequest(ApplicationProvider.getApplicationContext<Context>(), "https://x/p.jpg")
        assertEquals("https://x/p.jpg", r.diskCacheKey)
        assertEquals(true, r.memoryCacheKey != null)
    }
}
