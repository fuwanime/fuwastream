package com.fuwanime.ui.profile

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Copies a user-picked image into app-private storage under a unique timestamped filename so Coil never serves a
 * stale cached bitmap, and removes older files with the same [prefix].
 */
internal suspend fun copyPickedProfileImage(context: Context, uri: Uri, prefix: String): String? =
    withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "profile").apply { mkdirs() }
            val target = File(dir, "${prefix}_${System.currentTimeMillis()}.img")
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: return@runCatching null
            if (target.length() == 0L) {
                target.delete()
                return@runCatching null
            }
            dir.listFiles()?.filter { it.name.startsWith("${prefix}_") && it.absolutePath != target.absolutePath }
                ?.forEach { runCatching { it.delete() } }
            target.absolutePath
        }.getOrNull()
    }

internal suspend fun deleteProfileImage(path: String?) = withContext(Dispatchers.IO) {
    if (!path.isNullOrBlank()) runCatching { File(path).delete() }
}
