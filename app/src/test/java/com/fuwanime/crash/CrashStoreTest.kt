package com.fuwanime.crash

import java.io.File
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashStoreTest {
    private val root = createTempDirectory("nobackup").toFile()

    @Test fun pendingUntilSeen() {
        val s = CrashStore(root)
        assertNull(s.pending())
        s.write("one")
        assertEquals("one", s.pending())
        s.markSeen()
        assertNull(s.pending())
    }

    @Test fun newestCrashWinsAndSizeCapped() {
        val s = CrashStore(root)
        s.write("one"); s.write("two")
        assertEquals("two", s.pending())
        s.write("x".repeat(100_000))
        assertTrue(s.pending()!!.length <= CRASH_MAX_CHARS)
    }

    @Test fun lives_outsideFilesDir() {
        val files = File(root.parentFile, "files_x")
        assertTrue(!CrashStore(root).file.path.startsWith(files.path))
        assertEquals(File(root, "crash/last.txt"), CrashStore(root).file)
    }
}
