package com.fuwanime.data

import android.content.Context
import android.content.Intent
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.work.WorkManager
import coil3.SingletonImageLoader
import com.fuwanime.data.backup.BackupWorker
import com.fuwanime.data.local.FuwaDatabase
import com.fuwanime.data.manga.MangaDownloadRepository
import com.fuwanime.data.manga.MangaTranslateWorker
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cache

/** Private files that hold credentials or translated pages; the Coil and API caches are cleared through their own APIs. */
internal val WIPE_FILES = listOf("mangatranslate_accounts.json", "ismanga_accounts.json")
internal val WIPE_CACHE_DIRS = listOf("mangatranslate", "ismanga", "cbz", "share", "update")

/** Deletes the credential files and cache directories listed above. Never touches the user's own backup or picked folders. */
fun deleteAppFiles(filesDir: File, cacheDir: File) {
    WIPE_FILES.forEach { File(filesDir, it).delete() }
    WIPE_CACHE_DIRS.forEach { File(cacheDir, it).deleteRecursively() }
}

/**
 * The non-repository half of "Hapus semua data". Run after the download repositories were cleared (they read their
 * rows first) and the settings store was reset, because releasing folder grants must come last.
 */
suspend fun wipeLocalState(context: Context, db: FuwaDatabase, apiCache: Cache?) {
    withContext(Dispatchers.IO) { db.clearAllTables() }
    deleteAppFiles(context.filesDir, context.cacheDir)
    // Downloads the repositories no longer track, and manga left under the other storage root.
    File(context.filesDir, "manga").deleteRecursively()
    context.getExternalFilesDir(null)?.let { File(it, "manga").deleteRecursively() }
    context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)?.let { File(it, "fuwanime").deleteRecursively() }
    runCatching { apiCache?.evictAll() }
    SingletonImageLoader.get(context).let { it.memoryCache?.clear(); it.diskCache?.clear() }
    withContext(Dispatchers.Main) {
        // WebView APIs need the main thread; a missing WebView provider must not abort the wipe.
        runCatching { WebStorage.getInstance().deleteAllData() }
        runCatching { CookieManager.getInstance().removeAllCookies(null) }
    }
    context.contentResolver.persistedUriPermissions.forEach {
        runCatching { context.contentResolver.releasePersistableUriPermission(it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
    }
}

/** Stops every job that could write data back after the wipe. */
fun cancelDataJobs(context: Context) {
    val wm = WorkManager.getInstance(context)
    wm.cancelAllWorkByTag(MangaTranslateWorker.TAG_ALL)
    wm.cancelUniqueWork(MangaDownloadRepository.WORK_NAME)
    BackupWorker.cancel(context)
}
