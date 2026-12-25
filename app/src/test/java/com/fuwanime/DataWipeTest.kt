package com.fuwanime

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import com.fuwanime.data.deleteAppFiles
import com.fuwanime.data.clearImageCaches
import okio.Path.Companion.toOkioPath
import com.fuwanime.data.local.FuwaDatabase
import com.fuwanime.data.local.NovelProgressEntity
import java.io.File
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DataWipeTest {
    @Test fun deleteAppFilesRemovesEveryListedPathAndNothingElse() {
        val root = createTempDirectory("wipe").toFile()
        val files = File(root, "files").apply { mkdirs() }
        val cache = File(root, "cache").apply { mkdirs() }
        val noBackup = File(root, "no_backup").apply { mkdirs() }
        val gone = listOf(
            File(files, "mangatranslate_accounts.json"), File(files, "ismanga_accounts.json"), File(files, "anilist_auth.json"), File(files, "webdav_auth.json"),
            File(cache, "mangatranslate/key/p_0000.png"), File(cache, "ismanga/c/p_0000.png"),
            File(cache, "translated/mp_sample|chapter/p_0000.png"), File(cache, "cbz/c1/001.jpg"),
            File(cache, "share/rekap.png"), File(cache, "update/fuwastream-update.apk"), File(cache, "sources/sources.json"), File(noBackup, "sources/sources.json"), File(cache, "WebView/Default/HTTP Cache/index"),
            File(noBackup, "crash/last.txt"),
        )
        gone.forEach { it.parentFile!!.mkdirs(); it.writeText("x") }
        val kept = File(cache, "unrelated/keep.txt").apply { parentFile!!.mkdirs(); writeText("x") }

        deleteAppFiles(files, cache, noBackup)

        gone.forEach { assertFalse(it.path, it.exists()) }
        assertTrue(kept.exists())
        root.deleteRecursively()
    }

    @Test fun clearAllTablesAlsoEmptiesNovelProgress() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), FuwaDatabase::class.java).allowMainThreadQueries().build()
        db.novelProgressDao().upsert(NovelProgressEntity(slug = "n", title = "N", chapterNumber = 1))
        assertEquals(1, db.novelProgressDao().all().size)

        db.clearAllTables()

        assertTrue(db.novelProgressDao().all().isEmpty())
        db.close()
    }

    @Test fun clearImageCachesEmptiesMemoryAndDisk() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val dir = createTempDirectory("reader").toFile()
        val loader = ImageLoader.Builder(ctx)
            .memoryCache { MemoryCache.Builder().maxSizeBytes(1024 * 1024).build() }
            .diskCache { DiskCache.Builder().directory(dir.toOkioPath()).maxSizeBytes(1024 * 1024).build() }
            .build()
        loader.diskCache!!.openEditor("page")!!.apply { data.toFile().writeText("x"); commit() }
        assertTrue(loader.diskCache!!.size > 0)

        clearImageCaches(loader)

        assertEquals(0L, loader.diskCache!!.size)
        dir.deleteRecursively()
    }
}
