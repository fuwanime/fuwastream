package com.fuwanime.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Walks the main path (cold start, Beranda, Detail, the tabs) so those code paths ship precompiled. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    /** Narrow cold start to Beranda only: a startup profile should stay within one DEX. */
    @Test
    fun startup() = rule.collect(packageName = PACKAGE, includeInStartupProfile = true) {
        device.executeShellCommand("pm grant $PACKAGE android.permission.POST_NOTIFICATIONS")
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.text("Episode Terbaru")), 15_000)
    }

    @Test
    fun generate() = rule.collect(packageName = PACKAGE) {
        // The runtime permission prompt would cover the app on first launch.
        device.executeShellCommand("pm grant $PACKAGE android.permission.POST_NOTIFICATIONS")
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.text("Episode Terbaru")), 15_000)

        val width = device.displayWidth
        val height = device.displayHeight
        // Coordinate gestures only: the auto-sliding hero recomposes the feed, so held UiObject2 references go stale.
        device.swipe(width * 4 / 5, height / 3, width / 5, height / 3, 20)
        repeat(2) { device.swipe(width / 2, height * 4 / 5, width / 2, height / 5, 15) }
        repeat(2) { device.swipe(width / 2, height / 5, width / 2, height * 4 / 5, 15) }
        device.waitForIdle()

        if (runCatching { device.findObject(By.text("Tonton"))?.click() }.getOrNull() != null) {
            device.wait(Until.hasObject(By.textStartsWith("Tonton EP")), 10_000)
            // Player journey: constructs ExoPlayer even if the stream host is blocked, so it fails soft.
            runCatching { device.findObject(By.textStartsWith("Tonton EP"))?.click() }
            device.waitForIdle()
            Thread.sleep(5_000)
            runCatching { device.pressBack() }
            device.pressBack()
            device.waitForIdle()
        }

        mangaJourney()

        for (tab in listOf("Jelajah", "Jadwal", "Koleksi", "Beranda")) {
            runCatching { device.findObject(By.text(tab))?.click() }
            device.waitForIdle()
            Thread.sleep(1_500)
        }
    }

    /** Manga browse, detail and reader. Every step is soft: a blocked source only makes the profile smaller. */
    private fun androidx.benchmark.macro.MacrobenchmarkScope.mangaJourney() {
        runCatching { device.findObject(By.text("Manga"))?.click() }
        device.waitForIdle()
        Thread.sleep(3_000)
        val width = device.displayWidth
        val height = device.displayHeight
        repeat(2) { device.swipe(width / 2, height * 4 / 5, width / 2, height / 5, 15) }
        repeat(2) { device.swipe(width / 2, height / 5, width / 2, height * 4 / 5, 15) }
        // Coordinate tap on the first card, as the cards have no stable text or resource id.
        device.click(width / 4, height / 2)
        device.wait(Until.hasObject(By.text("Chapter")), 10_000)
        if (runCatching { device.findObject(By.textStartsWith("Ch. "))?.click() }.getOrNull() != null) {
            Thread.sleep(3_000)
            repeat(5) { device.swipe(width / 2, height * 4 / 5, width / 2, height / 5, 15) }
            device.pressBack()
        }
        device.pressBack()
        device.waitForIdle()
    }

    private companion object {
        const val PACKAGE = "com.fuwanime.app"
    }
}
