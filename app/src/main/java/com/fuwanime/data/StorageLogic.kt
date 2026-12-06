package com.fuwanime.data

import java.io.File

/** Bytes under [file], 0 when it is missing or unreadable. */
fun dirSize(file: File): Long = runCatching { file.walkTopDown().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L)

/** Removes the translated-page caches only; the account files that hold credentials live in filesDir and stay. */
fun clearTranslatedPages(cacheDir: File) {
    TRANSLATED_CACHE_DIRS.forEach { File(cacheDir, it).deleteRecursively() }
}

/** A file that lives in a folder the user picked (SAF); the storage screen never measures or deletes those. */
fun isUserPickedDocument(path: String?): Boolean = path?.startsWith("content://") == true
