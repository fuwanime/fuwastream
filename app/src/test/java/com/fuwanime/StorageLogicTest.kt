package com.fuwanime

import com.fuwanime.data.clearTranslatedPages
import com.fuwanime.data.dirSize
import com.fuwanime.data.isUserPickedDocument
import java.io.File
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageLogicTest {
    @Test fun dirSizeSumsNestedFilesAndToleratesMissing() {
        val root = createTempDirectory("size").toFile()
        File(root, "a/b").mkdirs()
        File(root, "a/one").writeBytes(ByteArray(10))
        File(root, "a/b/two").writeBytes(ByteArray(5))
        assertEquals(15L, dirSize(root))
        assertEquals(0L, dirSize(File(root, "missing")))
        assertEquals(10L, dirSize(File(root, "a/one")))
        root.deleteRecursively()
    }

    @Test fun clearingTranslatedPagesKeepsCredentialFilesAndOtherCaches() {
        val root = createTempDirectory("tr").toFile()
        val files = File(root, "files").apply { mkdirs() }
        val cache = File(root, "cache").apply { mkdirs() }
        val accounts = listOf(File(files, "mangatranslate_accounts.json"), File(files, "ismanga_accounts.json"))
        accounts.forEach { it.writeText("secret") }
        val gone = listOf(
            File(cache, "mangatranslate/k/p.png"),
            File(cache, "ismanga/c/p.png"),
            File(cache, "translated/mp_sample|chapter/p_0000.png"),
        )
        gone.forEach { it.parentFile!!.mkdirs(); it.writeText("x") }
        val other = File(cache, "cbz/c/1.jpg").apply { parentFile!!.mkdirs(); writeText("x") }

        clearTranslatedPages(cache)

        gone.forEach { assertFalse(it.exists()) }
        accounts.forEach { assertTrue(it.exists()) }
        assertTrue(other.exists())
        root.deleteRecursively()
    }

    @Test fun pickedFolderDocumentsAreRecognised() {
        assertTrue(isUserPickedDocument("content://com.android.externalstorage.documents/tree/x"))
        assertFalse(isUserPickedDocument("/storage/emulated/0/Android/data/app/files/x.mkv"))
        assertFalse(isUserPickedDocument("file:///data/x.cbz"))
        assertFalse(isUserPickedDocument(null))
    }
}
