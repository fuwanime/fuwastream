package com.fuwanime

import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Downloaded episodes live in external files; backing them up blows the 25 MB quota and skips the whole backup. */
class BackupRulesTest {
    private fun excludes(file: String, section: String, domain: String, path: String): Boolean {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/$file"))
        val sections = doc.getElementsByTagName(section)
        return (0 until sections.length).any { i ->
            val excludes = (sections.item(i) as Element).getElementsByTagName("exclude")
            (0 until excludes.length).any { j ->
                val e = excludes.item(j) as Element
                e.getAttribute("domain") == domain && e.getAttribute("path") == path
            }
        }
    }

    private fun excludesExternal(file: String, section: String) = excludes(file, section, "external", ".")

    // Translator account stores hold emails, passwords and API keys in plain text; they must never leave the device.
    private val credentialFiles = listOf("mangatranslate_accounts.json", "ismanga_accounts.json", "anilist_auth.json", "webdav_auth.json")
    private val sections = listOf(
        "backup_rules.xml" to "full-backup-content",
        "data_extraction_rules.xml" to "cloud-backup",
        "data_extraction_rules.xml" to "device-transfer",
    )

    @Test
    fun credentialFiles_areExcludedFromEveryBackupPath() {
        for ((file, section) in sections) for (name in credentialFiles) {
            assertTrue("$name not excluded in $file/$section", excludes(file, section, "file", name))
        }
    }

    @Test
    fun webViewCookiesAndFallbackMangaDownloads_areExcludedFromEveryBackupPath() {
        for ((file, section) in sections) {
            // Trailer WebView keeps YouTube/Dailymotion cookies under the app data root.
            assertTrue("app_webview not excluded in $file/$section", excludes(file, section, "root", "app_webview"))
            // Manga downloads fall back to filesDir/manga without external storage; they would blow the 25 MB quota.
            assertTrue("manga not excluded in $file/$section", excludes(file, section, "file", "manga"))
        }
    }

    @Test
    fun legacyFullBackup_excludesExternalFiles() {
        assertTrue(excludesExternal("backup_rules.xml", "full-backup-content"))
    }

    @Test
    fun cloudBackup_excludesExternalFiles() {
        assertTrue(excludesExternal("data_extraction_rules.xml", "cloud-backup"))
    }

    @Test
    fun deviceTransfer_excludesExternalFiles() {
        assertTrue(excludesExternal("data_extraction_rules.xml", "device-transfer"))
    }

    @Test
    fun appLockPrefs_areExcludedFromEveryBackupPath() {
        for ((file, section) in sections) assertTrue("applock.xml not excluded in $file/$section", excludes(file, section, "sharedpref", "applock.xml"))
    }
}
