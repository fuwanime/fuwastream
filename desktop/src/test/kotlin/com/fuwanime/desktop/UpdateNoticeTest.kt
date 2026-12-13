package com.fuwanime.desktop

import com.fuwanime.data.remote.GitHubRelease
import com.fuwanime.desktop.player.useBundledVlc
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateNoticeTest {
    private val repo = "fuwanime/fuwastream"
    private fun release(tag: String) = GitHubRelease(tagName = tag, htmlUrl = "https://evil.example/x")

    @Test fun newerTagShowsNoticeWithOurOwnLink() =
        assertEquals(Update("3.8.0", "https://github.com/fuwanime/fuwastream/releases/tag/v3.8.0"), updateFor(release("v3.8.0"), "3.7.2", true, repo))

    @Test fun sameOrOlderTagHides() {
        assertNull(updateFor(release("v3.7.2"), "3.7.2", true, repo))
        assertNull(updateFor(release("v3.7.1"), "3.7.2", true, repo))
    }

    @Test fun ciBuildComparesAsItsBaseVersion() = assertNull(updateFor(release("v3.7.2"), "3.7.2-ci.5", true, repo))

    @Test fun updaterDisabledOrNoAnswerHides() {
        assertNull(updateFor(release("v9.0.0"), "3.7.2", false, repo))
        assertNull(updateFor(null, "3.7.2", true, repo))
        assertNull(updateFor(release(""), "3.7.2", true, repo))
    }

    @Test fun oddTagNeverBecomesALink() = assertNull(updateFor(release("v9.0.0/../../evil?x=1"), "3.7.2", true, repo))

    @Test fun bundledVlcIsUsedOnlyWhenTheLibraryIsThere() {
        val before = System.getProperty("jna.library.path")
        try {
            val empty = Files.createTempDirectory("fuwa-res").toFile()
            System.clearProperty("jna.library.path")
            useBundledVlc(empty.path); assertNull(System.getProperty("jna.library.path"))
            useBundledVlc(null); assertNull(System.getProperty("jna.library.path"))
            File(empty, "libvlc.dll").writeText("")
            useBundledVlc(empty.path); assertEquals(empty.path, System.getProperty("jna.library.path"))
        } finally {
            if (before == null) System.clearProperty("jna.library.path") else System.setProperty("jna.library.path", before)
        }
    }
}
