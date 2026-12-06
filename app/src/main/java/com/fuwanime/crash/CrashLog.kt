package com.fuwanime.crash

import android.content.Context
import android.os.Build
import com.fuwanime.BuildConfig
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicBoolean

const val CRASH_MAX_CHARS = 16 * 1024
const val ISSUE_URL_MAX = 5500
const val CRASH_DIR = "crash"
const val ISSUE_TRUNCATED_MARKER = "\n\n[truncated: the full report was copied to the clipboard, paste it here]"
private const val MAX_FRAMES = 60
private const val MAX_CAUSES = 3

class CrashReport(
    val time: Long, val appVersion: String, val versionCode: Int, val androidSdk: Int,
    val device: String, val abi: String, val thread: String, val stack: String,
) {
    fun format(): String = buildString {
        appendLine("Time: ${java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(time))}")
        appendLine("App: $appVersion ($versionCode)")
        appendLine("Android: $androidSdk")
        appendLine("Device: $device")
        appendLine("ABI: $abi")
        appendLine("Thread: $thread")
        appendLine()
        append(stack)
    }.take(CRASH_MAX_CHARS)
}

/** Stack text for a throwable: at most [MAX_CAUSES] causes with [MAX_FRAMES] frames each. */
fun stackText(e: Throwable): String = buildString {
    var t: Throwable? = e
    var n = 0
    while (t != null && n < MAX_CAUSES) {
        appendLine(if (n == 0) t.toString() else "Caused by: $t")
        t.stackTrace.take(MAX_FRAMES).forEach { appendLine("\tat $it") }
        if (t.stackTrace.size > MAX_FRAMES) appendLine("\t... ${t.stackTrace.size - MAX_FRAMES} more")
        t = t.cause?.takeIf { it !== t }
        n++
    }
}

private val URL = Regex("""(https?)://(?:[^/\s@"'<>]*@)?([^/\s:?#"'()<>]+)(?::\d+)?[^\s"'()<>]*""")
private val CONTENT = Regex("""content://[^\s"'()<>]*""")
private val STORAGE = Regex("""/(?:storage|sdcard)/[^\s"'()<>]*""")
private val EMAIL = Regex("""[\w.+-]+@[\w-]+(?:\.[\w-]+)+""")
private val IPV4 = Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b""")
private const val H = "[0-9A-Fa-f]{1,4}"
private val IPV6 = Regex("""(?<![\w:])(?:(?:$H:){7}$H|(?:$H:){1,6}:(?:$H(?::$H){0,5})?|::$H(?::$H){0,6})(?!\w)""")
private val CREDENTIAL_HEADER = Regex("""(?i)\b(cookie|set-cookie|authorization)\s*:[^\r\n]*""")
private val CREDENTIAL_PAIR = Regex("""(?i)\b(api[_-]?key|access[_-]?token|password)\s*[=:]\s*[^\s&]+""")
private val TOKEN = Regex("""(?=[A-Za-z0-9_-]*\d)[A-Za-z0-9_-]{24,}""")

/** Removes personal data before a report is stored, shown or shared. Idempotent. */
fun redact(text: String): String = text.lines().joinToString("\n") { line ->
    var s = CREDENTIAL_HEADER.replace(line) { "${it.groupValues[1]}: <removed>" }
    s = CREDENTIAL_PAIR.replace(s) { "${it.groupValues[1]}=<removed>" }
    s = URL.replace(s) { "${it.groupValues[1]}://${it.groupValues[2]}" }
    s = CONTENT.replace(s, "<path>")
    s = STORAGE.replace(s, "<path>")
    s = EMAIL.replace(s, "<email>")
    s = IPV4.replace(s, "<ip>")
    s = IPV6.replace(s, "<ip>")
    // Stack frames hold long class names, never secrets.
    if (!line.trimStart().startsWith("at ")) s = TOKEN.replace(s, "<token>")
    s
}

/** Chains to the previous default handler; the write can never mask the original crash. */
class GlobalExceptionHandler(
    private val prev: Thread.UncaughtExceptionHandler?,
    private val write: (Thread, Throwable) -> Unit,
) : Thread.UncaughtExceptionHandler {
    private val busy = AtomicBoolean(false)

    override fun uncaughtException(t: Thread, e: Throwable) {
        try {
            if (busy.compareAndSet(false, true)) runCatching { write(t, e) }
        } finally {
            prev?.uncaughtException(t, e)
        }
    }
}

/** One report, newest crash wins, in [noBackupDir] so Auto Backup never copies it. */
class CrashStore(noBackupDir: File) {
    val file = File(File(noBackupDir, CRASH_DIR), "last.txt")

    fun write(text: String) {
        file.parentFile?.mkdirs()
        file.writeText(text.take(CRASH_MAX_CHARS))
    }

    fun pending(): String? = runCatching { file.takeIf { it.isFile }?.readText() }.getOrNull()

    fun markSeen() { file.delete() }
}

class IssueLink(val url: String, val truncated: Boolean, val fullBody: String)

object IssueUrl {
    private const val BASE = "https://github.com/fuwanime/fuwastream/issues/new"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    fun build(title: String, body: String, extra: List<Pair<String, String>> = emptyList()): IssueLink {
        val head = extra.joinToString("") { "- ${it.first}: ${it.second}\n" }.let { if (it.isEmpty()) it else "$it\n" }
        val full = head + body
        fun url(b: String) = "$BASE?title=${enc(title)}&body=${enc(b)}"
        if (url(full).length <= ISSUE_URL_MAX) return IssueLink(url(full), false, full)
        // Longest prefix of the body that still fits with the marker (length grows monotonically with the prefix).
        var lo = 0
        var hi = body.length
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (url(head + body.take(mid) + ISSUE_TRUNCATED_MARKER).length <= ISSUE_URL_MAX) lo = mid else hi = mid - 1
        }
        return IssueLink(url(head + body.take(lo) + ISSUE_TRUNCATED_MARKER), true, full)
    }
}

fun deviceInfo(): List<Pair<String, String>> = listOf(
    "Version" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
    "Android" to Build.VERSION.SDK_INT.toString(),
    "Device" to "${Build.MANUFACTURER} ${Build.MODEL}",
    "ABI" to Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
)

/** Installs the handler in front of the system one; call first in Application.onCreate. */
fun installCrashHandler(context: Context, store: CrashStore) {
    Thread.setDefaultUncaughtExceptionHandler(GlobalExceptionHandler(Thread.getDefaultUncaughtExceptionHandler()) { t, e ->
        val report = CrashReport(
            System.currentTimeMillis(), BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT,
            "${Build.MANUFACTURER} ${Build.MODEL}", Build.SUPPORTED_ABIS.firstOrNull().orEmpty(), t.name, stackText(e),
        )
        store.write(redact(report.format()))
    })
}
