package com.fuwanime.desktop.store

import com.fuwanime.data.backup.BackupTree
import com.fuwanime.data.backup.TreeResult
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/**
 * The app's one state file. It has the shape of a backup file (plus a "desktop" block), so history, favorites and
 * settings use Android's field names and an imported backup's other sections ride along untouched.
 * shortcut: one JSON file rewritten on every change is fine below a few thousand history rows; move to a database
 * when manga history arrives.
 */
class StateStore(private val file: File, private val now: () -> Long = System::currentTimeMillis) {
    private val backup = File(file.path + ".bak")

    /** The saved state; a damaged file falls back to the previous good copy, then to an empty state. Never throws. */
    fun load(): BackupTree {
        read(file)?.let { return it }
        // A file from a newer version of the app is not ours to overwrite: set it aside before starting over.
        runCatching {
            if (file.exists() && BackupTree.parse(file.readText()) == TreeResult.TooNew) Files.copy(file.toPath(), File(file.path + ".newer").toPath(), REPLACE_EXISTING)
        }
        return read(backup) ?: BackupTree.empty(now())
    }

    private fun read(f: File): BackupTree? =
        runCatching { (BackupTree.parse(f.readText()) as? TreeResult.Ok)?.tree }.getOrNull()

    /** Writes beside the file and renames over it, so a crash mid-write leaves the old file whole. */
    @Synchronized
    fun save(tree: BackupTree) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(tree.toJson())
        if (read(file) != null) Files.copy(file.toPath(), backup.toPath(), REPLACE_EXISTING)
        runCatching { Files.move(tmp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING) }
            .onFailure { Files.move(tmp.toPath(), file.toPath(), REPLACE_EXISTING) }
    }
}
