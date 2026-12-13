package com.fuwanime.desktop

import org.junit.Assert.assertTrue
import org.junit.Test

class ShellScreenshotTest {
    @Test fun shellRendersAt1280And1920() {
        for ((w, h) in listOf(1280 to 800, 1920 to 1080)) {
            val file = screenshot("shell", w, h) { App() }
            assertTrue(file.length() > 2_000)
        }
    }
}
