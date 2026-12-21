package com.fuwanime.ui.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Longest edge of the avatar uploaded to the comment server. */
internal const val AVATAR_UPLOAD_MAX_EDGE = 512

/** Hard cap for the JPEG produced by [encodeAvatarUpload]; stays under the server's 400 KiB decoded limit. */
internal const val AVATAR_UPLOAD_MAX_BYTES = 380 * 1024

/** Ready-to-send avatar payload for POST /api/v1/profile/avatar. */
internal data class AvatarUpload(val mime: String, val base64: String)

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

/** Power-of-two subsampling so an image of [width] x [height] decodes just above [maxEdge] before scaling. */
internal fun avatarSampleSize(width: Int, height: Int, maxEdge: Int): Int {
    if (width <= 0 || height <= 0 || maxEdge <= 0) return 1
    val longest = maxOf(width, height)
    var sample = 1
    while (longest / (sample * 2) >= maxEdge) sample *= 2
    return sample
}

/**
 * Decodes [path], scales it to [AVATAR_UPLOAD_MAX_EDGE] and compresses to JPEG under [AVATAR_UPLOAD_MAX_BYTES].
 * Transparency is flattened onto white so JPEG cannot turn it black. Null when the file is unreadable.
 */
internal suspend fun encodeAvatarUpload(path: String): AvatarUpload? = withContext(Dispatchers.IO) {
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = avatarSampleSize(bounds.outWidth, bounds.outHeight, AVATAR_UPLOAD_MAX_EDGE)
        }
        val decoded = BitmapFactory.decodeFile(path, opts) ?: return@runCatching null
        val scaled = scaleAvatar(decoded, AVATAR_UPLOAD_MAX_EDGE)
        val flat = flattenOntoWhite(scaled)
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()
        try {
            val compressed = compressAvatar(flat) ?: return@runCatching null
            AvatarUpload("image/jpeg", Base64.encodeToString(compressed, Base64.NO_WRAP))
        } finally {
            flat.recycle()
        }
    }.getOrNull()
}

private fun scaleAvatar(src: Bitmap, maxEdge: Int): Bitmap {
    val longest = maxOf(src.width, src.height)
    if (longest <= maxEdge) return src
    val ratio = maxEdge.toFloat() / longest
    val w = (src.width * ratio).roundToInt().coerceAtLeast(1)
    val h = (src.height * ratio).roundToInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(src, w, h, true)
}

private fun flattenOntoWhite(src: Bitmap): Bitmap {
    val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(Color.WHITE)
    canvas.drawBitmap(src, 0f, 0f, null)
    return out
}

private fun compressAvatar(bmp: Bitmap): ByteArray? {
    for (quality in intArrayOf(85, 70, 55, 40, 30)) {
        val out = ByteArrayOutputStream()
        if (!bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)) continue
        val bytes = out.toByteArray()
        if (bytes.size <= AVATAR_UPLOAD_MAX_BYTES) return bytes
    }
    return null
}
