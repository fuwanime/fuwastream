package com.fuwanime.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** The downloaded APK failed a check and was deleted; [signer] tells which one. */
class UpdateVerificationException(val signer: Boolean) : IOException(if (signer) "signer mismatch" else "sha256 mismatch")

private fun sha256Hex(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/**
 * Downloads a release APK and hands it to the system installer, so an update is one tap inside the app.
 * Android still shows its own "Update this app?" confirmation; an app outside the Play Store cannot skip it.
 */
class AppInstaller(private val context: Context, private val client: OkHttpClient) {

    /**
     * Streams [url] to the cache, reporting 0..1 through [onProgress] (-1 when the size is unknown).
     * Throws [UpdateVerificationException] (and deletes the file) when [expectedSha256] is given and differs.
     */
    suspend fun download(url: String, expectedSha256: String?, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val target = File(context.cacheDir, "update/fuwastream-update.apk").apply { parentFile?.mkdirs(); delete() }
        val digest = MessageDigest.getInstance("SHA-256")
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body ?: throw IOException("empty body")
            val total = body.contentLength()
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        done += read
                        onProgress(if (total > 0) done.toFloat() / total else -1f)
                    }
                }
            }
        }
        if (!digestMatches(digest.digest().joinToString("") { "%02x".format(it) }, expectedSha256)) {
            target.delete()
            throw UpdateVerificationException(signer = false)
        }
        target
    }

    private fun signerDigests(info: PackageInfo?): Set<String> {
        var sigs: Array<Signature>? = null
        if (Build.VERSION.SDK_INT >= 28) {
            val s = info?.signingInfo
            if (s != null) sigs = if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory
        }
        // Android 9 can return no signingInfo for archives, so fall back to the legacy signatures.
        @Suppress("DEPRECATION")
        if (sigs == null) sigs = info?.signatures
        return sigs?.mapTo(HashSet()) { sha256Hex(it.toByteArray()) } ?: emptySet()
    }

    /**
     * Refuses an APK for another package or signed by another key than the installed app (the OS would
     * reject it silently). On API 24-27 an unreadable archive signature is skipped: the OS still enforces it.
     */
    @Suppress("DEPRECATION")
    private fun verifySigner(apk: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES else PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(apk.path, flags)
        if (archive?.packageName != context.packageName) throw UpdateVerificationException(signer = true)
        val archiveSigners = signerDigests(archive)
        if (archiveSigners.isEmpty() && Build.VERSION.SDK_INT < 28) return
        if (archiveSigners.none { it in signerDigests(pm.getPackageInfo(context.packageName, flags)) }) {
            throw UpdateVerificationException(signer = true)
        }
    }

    /** Whether the user has allowed this app to install packages (Android 8+ asks once per app). */
    fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** The system screen where the user allows installs from this app. */
    fun installPermissionIntent(): Intent =
        Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:${context.packageName}"))

    /** Starts a system install session for [apk]; the system takes over with its confirmation dialog. */
    suspend fun install(apk: File) = withContext(Dispatchers.IO) {
        try {
            verifySigner(apk)
            commit(apk)
        } finally {
            // The session already holds its own copy of the bytes.
            apk.delete()
        }
    }

    private fun commit(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("base.apk", 0, apk.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            val status = PendingIntent.getBroadcast(context, sessionId, Intent(context, InstallStatusReceiver::class.java), flags)
            session.commit(status.intentSender)
        }
    }
}

/** Shows the system confirmation the installer asks for; other results need no action from the app. */
class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE) != PackageInstaller.STATUS_PENDING_USER_ACTION) return
        @Suppress("DEPRECATION")
        val confirm = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else intent.getParcelableExtra(Intent.EXTRA_INTENT))
            ?: return
        context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
