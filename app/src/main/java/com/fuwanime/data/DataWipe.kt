package com.fuwanime.data

import android.content.Context
import android.content.Intent
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.fuwanime.data.backup.BackupWorker
import com.fuwanime.data.backup.WebDavSyncWorker
import com.fuwanime.data.local.FuwaDatabase
import com.fuwanime.data.manga.MangaDownloadRepository
import com.fuwanime.data.manga.MangaDownloadWorker
import com.fuwanime.data.manga.MangaTranslateWorker
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.Cache

/** Private files that hold credentials or translated pages; the Coil and API caches are cleared through their own APIs. */
internal val WIPE_FILES = listOf("mangatranslate_accounts.json", "ismanga_accounts.json", "anilist_auth.json", "webdav_auth.json")
/** Translated chapter pages; also cleared on their own from the storage screen. The first two are legacy translator caches. */
internal val TRANSLATED_CACHE_DIRS = listOf("mangatranslate", "ismanga", "translated")
internal val WIPE_CACHE_DIRS = TRANSLATED_CACHE_DIRS + listOf("cbz", "share", "update", "sources", "WebView") // "sources": copy from before it moved
/** Under noBackupFilesDir, so Android does not evict it under storage pressure. */
internal val WIPE_NO_BACKUP_DIRS = listOf("sources", com.fuwanime.crash.CRASH_DIR)

/** Deletes the credential files and cache directories listed above. Never touches the user's own backup or picked folders. */
fun deleteAppFiles(filesDir: File, cacheDir: File, noBackupDir: File) {
    WIPE_FILES.forEach { File(filesDir, it).delete() }
    WIPE_CACHE_DIRS.forEach { File(cacheDir, it).deleteRecursively() }
    WIPE_NO_BACKUP_DIRS.forEach { File(noBackupDir, it).deleteRecursively() }
}

internal fun clearImageCaches(loader: ImageLoader) {
    loader.memoryCache?.clear()
    loader.diskCache?.clear()
}

/**
 * The non-repository half of "Hapus semua data". Run after the download repositories were cleared (they read their
 * rows first) and the settings store was reset, because releasing folder grants must come last.
 */
suspend fun wipeLocalState(context: Context, db: FuwaDatabase, apiCache: Cache?, mangaCache: Cache?, readerImageLoader: ImageLoader? = null) {
    withContext(Dispatchers.IO) {
        db.clearAllTables()
        deleteAppFiles(context.filesDir, context.cacheDir, context.noBackupFilesDir)
        // Downloads the repositories no longer track, and manga left under the other storage root.
        File(context.filesDir, "manga").deleteRecursively()
        context.getExternalFilesDir(null)?.let { File(it, "manga").deleteRecursively() }
        context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)?.let { File(it, "fuwanime").deleteRecursively() }
        // evictAll, not deleting the directory: that would break the journal of the open Cache.
        runCatching { apiCache?.evictAll() }
        runCatching { mangaCache?.evictAll() }
        clearImageCaches(SingletonImageLoader.get(context))
        readerImageLoader?.let { clearImageCaches(it) }
    }
    withContext(Dispatchers.Main) {
        // WebView APIs need the main thread; a missing WebView provider must not abort the wipe.
        runCatching { WebStorage.getInstance().deleteAllData() }
        runCatching { CookieManager.getInstance().removeAllCookies(null) }
    }
    context.contentResolver.persistedUriPermissions.forEach {
        runCatching { context.contentResolver.releasePersistableUriPermission(it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
    }
}

/**
 * Stops every job that could write data back after the wipe and waits until they are gone. Besides the tag and unique
 * names of this version it cancels by worker class name, which also covers translate jobs enqueued by older versions.
 */
suspend fun cancelDataJobs(context: Context) {
    val wm = WorkManager.getInstance(context)
    val tags = listOf(MangaTranslateWorker.TAG_ALL, MangaTranslateWorker::class.java.name, MangaDownloadWorker::class.java.name)
    val names = listOf(MangaDownloadRepository.WORK_NAME, BackupWorker.DAILY, WebDavSyncWorker.NAME, com.fuwanime.data.sync.AniListSyncWorker.WORK_NAME)
    suspend fun anyRunning() =
        tags.any { t -> wm.getWorkInfosByTagFlow(t).first().any { it.state == WorkInfo.State.RUNNING } } ||
            names.any { n -> wm.getWorkInfosForUniqueWorkFlow(n).first().any { it.state == WorkInfo.State.RUNNING } }
    val wasRunning = anyRunning()
    tags.forEach { wm.cancelAllWorkByTag(it).await() }
    names.forEach { wm.cancelUniqueWork(it).await() }
    // shortcut: WorkManager marks a job CANCELLED at once while its coroutine may still be unwinding, so there is no
    // state to poll; give running workers a bounded grace to reach a cancellation point. Upgrade: a worker-side latch.
    if (wasRunning) delay(WORKER_STOP_GRACE_MS)
}

private const val WORKER_STOP_GRACE_MS = 3_000L
