package com.fuwanime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** Fails on `Text("Letter...` literals under ui/: user-visible text must come from string resources. */
class HardcodedUiTextTest {
    private val ui = File(System.getProperty("user.dir"), "src/main/java/com/fuwanime/ui")
    private val literal = Regex("""\bText\("\p{L}""")

    // The FuwaStream wordmark is a brand name, never translated.
    private val allowed = listOf("""Text("Fuwa",""", """Text("Stream",""")

    @Test fun noHardcodedTextLiterals() {
        assertEquals("ui dir missing: $ui", true, ui.isDirectory)
        val hits = ui.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, l -> if (literal.containsMatchIn(l) && allowed.none { it in l }) "${f.relativeTo(ui)}:${i + 1}" else null }
        }.toList()
        assertEquals("Hard-coded Text(\"...\") literals", emptyList<String>(), hits)
    }
}
