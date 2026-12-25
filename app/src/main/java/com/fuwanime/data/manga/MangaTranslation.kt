package com.fuwanime.data.manga

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import com.fuwanime.util.UiText
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

// ============== Manga translation: on-device OCR + free Google Translate ==============
// The page image never leaves the device. ML Kit reads the text (the Latin and Japanese models are
// bundled in the APK), then only those strings are sent to Google's public translate endpoint: the
// same one the Chrome translate extension calls. No API key, no account, no credit balance.

/** Accepts many `q` values and answers with one string per block, in order. */
private const val TRANSLATE_BATCH_ENDPOINT = "https://clients5.google.com/translate_a/t"

/** One text in, one JSON array of segments out. Used for blocks too long for a single batch entry. */
private const val TRANSLATE_SINGLE_ENDPOINT = "https://translate.googleapis.com/translate_a/single"

private const val TRANSLATE_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"

private const val TRANSLATE_TARGET_LANGUAGE = "id"

/** One request stays well inside what the endpoint answers for a single GET. */
internal const val MAX_BLOCKS_PER_BATCH = 20
internal const val MAX_CHARS_PER_BATCH = 2_000
private const val MAX_QUERY_LENGTH = 4_000

/** Strips are OCRed one at a time so a long webtoon page never needs a second full-size bitmap. */
private const val STRIP_HEIGHT = 1_600
private const val STRIP_OVERLAP = 80
private const val MAX_PAGE_WIDTH = 1_600
private const val MAX_DECODE_ATTEMPTS = 4
private const val REQUEST_GAP_MS = 120L
private const val TAG = "MangaTranslator"
private const val TRANSLATION_FONT = "translation_font.ttf"


/**
 * One translated text block, positioned as fractions of the page (0..1). Keeping the position lets the
 * renderer paint the translation over the original lettering instead of listing it below the page.
 */
data class TranslatedBlock(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val text: String,
    /** Sampled bubble background, used to cover the original text. */
    val background: Int,
    /** Black or white, whichever is readable on [background]. */
    val foreground: Int,
)

/** Text recognised on one page and translated to Indonesian. */
data class PageTranslation(
    val text: String,
    val regions: List<TranslatedBlock> = emptyList(),
    val width: Int = 0,
    val height: Int = 0,
)

/** A recognised text block in page pixels, before normalising for the UI. */
internal data class RecognizedBlock(
    val text: String,
    val rect: Rect,
    val background: Int,
    val foreground: Int,
)

/** Rawkuma ids are Japanese raws; other sources declare their language explicitly. */
internal fun mangaTranslateSourceLanguage(chapterId: String, declaredLanguage: String?): String {
    val language = declaredLanguage
        ?.trim()
        ?.lowercase()
        ?.replace('_', '-')
        ?.substringBefore('-')
    return if (language in setOf("ja", "jp", "jpn") || isRawkumaId(chapterId)) "ja" else "en"
}

/**
 * Bumped whenever the OCR grouping or the lettering layout changes, so pages rendered by an older
 * (unreadable) pipeline are translated again instead of being served from the cache.
 */
internal const val TRANSLATION_LAYOUT_VERSION = 4

/** Rawkuma had briefly used the English OCR path; isolate Japanese results from that stale cache. */
internal fun mangaTranslateCacheKey(chapterId: String): String {
    val safeId = chapterId.replace(':', '_').replace('/', '_')
    val prefix = if (isRawkumaId(chapterId)) "ja_" else ""
    return "${prefix}v$TRANSLATION_LAYOUT_VERSION" + "_" + safeId
}

/**
 * Groups blocks into requests that stay under the block, character and URL-length limits.
 * Internal for unit tests: the split must never drop or reorder a block.
 */
internal fun translateBatches(texts: List<String>): List<List<String>> {
    val batches = ArrayList<List<String>>()
    var current = ArrayList<String>()
    var chars = 0
    var encoded = 0
    for (text in texts) {
        val size = text.length
        val cost = encodedLength(text)
        val full = current.size >= MAX_BLOCKS_PER_BATCH ||
            chars + size > MAX_CHARS_PER_BATCH ||
            encoded + cost > MAX_QUERY_LENGTH
        if (current.isNotEmpty() && full) {
            batches += current
            current = ArrayList()
            chars = 0
            encoded = 0
        }
        current += text
        chars += size
        encoded += cost
    }
    if (current.isNotEmpty()) batches += current
    return batches
}

private fun encodedLength(text: String): Int = URLEncoder.encode(text, Charsets.UTF_8.name()).length

/** Builds the batched request URL. Internal so tests can assert the parameter layout without network. */
internal fun translateBatchUrl(texts: List<String>, sourceLanguage: String): HttpUrl =
    TRANSLATE_BATCH_ENDPOINT.toHttpUrl().newBuilder()
        .addQueryParameter("client", "dict-chrome-ex")
        .addQueryParameter("sl", sourceLanguage)
        .addQueryParameter("tl", TRANSLATE_TARGET_LANGUAGE)
        .apply { texts.forEach { addQueryParameter("q", it) } }
        .build()

/** Parses the batched answer: one string per requested block, in order. */
internal fun parseTranslateBatch(body: String): List<String> {
    val array = JSONArray(body)
    val out = ArrayList<String>(array.length())
    for (i in 0 until array.length()) {
        when (val item = array.opt(i)) {
            is String -> out += item
            is JSONArray -> out += item.optString(0)
            is JSONObject -> throw IOException("Translate error: ${item.optString("error")}")
            else -> out += ""
        }
    }
    return out
}

/** Parses the single-text answer: the translated segments joined back into one string. */
internal fun parseTranslateSingle(body: String): String {
    val segments = JSONArray(body).optJSONArray(0) ?: return ""
    val text = StringBuilder()
    for (i in 0 until segments.length()) {
        val segment = segments.optJSONArray(i) ?: continue
        text.append(segment.optString(0))
    }
    return text.toString()
}

/** Thrown by the translator when the endpoint is busy so callers can retry or report it. */
class TranslatorBusyException(message: String? = null, cause: Throwable? = null) : Exception(message, cause)

/**
 * Manga chapter translator: ML Kit OCR runs on-device, the recognised strings are translated by
 * Google's free translate endpoint, and the translated lettering is drawn back onto the page.
 */
class MangaTranslator(
    context: Context,
    private val httpClient: OkHttpClient,
) : MangaChapterTranslator {
    private val appContext = context.applicationContext
    private val renderer = TranslationRenderer(appContext)
    private val recognizers = ConcurrentHashMap<String, TextRecognizer>()

    private fun recognizer(sourceLanguage: String): TextRecognizer =
        recognizers.getOrPut(sourceLanguage) {
            if (sourceLanguage == "ja") {
                TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
            } else {
                TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            }
        }

    /** Directory that holds translated PNGs for [chapterId]. */
    override fun chapterDir(cacheDir: File, chapterId: String): File =
        File(cacheDir, "translated/${mangaTranslateCacheKey(chapterId)}")

    /** `file://` URIs of cached translated pages when every page in the chapter is ready. */
    override fun cachedChapterPages(cacheDir: File, chapterId: String, pageCount: Int): List<String>? {
        val slots = cachedChapterPageSlots(cacheDir, chapterId, pageCount)
        return if (slots.isNotEmpty() && slots.all { it != null }) slots.filterNotNull() else null
    }

    override fun cachedChapterPageSlots(cacheDir: File, chapterId: String, pageCount: Int): List<String?> {
        if (pageCount <= 0) return emptyList()
        val dir = chapterDir(cacheDir, chapterId)
        return (0 until pageCount).map { index ->
            pageFile(dir, index).takeIf { it.exists() && it.length() > 0 }?.let { "file://${it.absolutePath}" }
        }
    }

    private fun pageFile(dir: File, index: Int): File = File(dir, "p_${index.toString().padStart(4, '0')}.png")

    override suspend fun translateChapter(
        chapterId: String,
        pageUrls: List<String>,
        cacheDir: File,
        sourceLanguage: String,
        onProgress: (done: Int, total: Int) -> Unit,
    ): List<String> = withContext(Dispatchers.IO) {
        val source = mangaTranslateSourceLanguage(chapterId, sourceLanguage)
        val outDir = chapterDir(cacheDir, chapterId)
        outDir.mkdirs()
        val outputFiles = pageUrls.indices.map { pageFile(outDir, it) }
        val pending = pageUrls.indices.filterNot { outputFiles[it].exists() && outputFiles[it].length() > 0 }
        var doneCount = pageUrls.size - pending.size
        if (doneCount > 0) onProgress(doneCount, pageUrls.size)

        // Pages go one at a time: OCR is CPU-bound and the public translate endpoint dislikes bursts.
        for (index in pending) {
            checkInterrupted()
            translatePageToFile(pageUrls[index], outputFiles[index], source)
            doneCount++
            onProgress(doneCount, pageUrls.size)
        }
        outputFiles.map { "file://${it.absolutePath}" }
    }

    /**
     * Translates one page and returns the positioned blocks. [onProgress] fires once before the first
     * request so the reader can show that the page is being worked on.
     */
    suspend fun translatePage(
        url: String,
        sourceLanguage: String = "en",
        onProgress: () -> Unit = {},
    ): PageTranslation = withContext(Dispatchers.IO) {
        onProgress()
        val page = decodePage(downloadPage(url))
        try {
            val blocks = recognize(page, sourceLanguage)
            if (blocks.isEmpty()) return@withContext PageTranslation("", emptyList(), page.width, page.height)
            val translated = translateBlocks(blocks.map { it.text }, sourceLanguage)
            val regions = blocks.mapIndexedNotNull { index, block ->
                val text = translated.getOrNull(index).orEmpty().trim()
                if (text.isEmpty()) null else TranslatedBlock(
                    left = block.rect.left.toFloat() / page.width,
                    top = block.rect.top.toFloat() / page.height,
                    right = block.rect.right.toFloat() / page.width,
                    bottom = block.rect.bottom.toFloat() / page.height,
                    text = text,
                    background = block.background,
                    foreground = block.foreground,
                )
            }
            PageTranslation(
                text = regions.joinToString("\n") { it.text },
                regions = regions,
                width = page.width,
                height = page.height,
            )
        } finally {
            page.recycle()
        }
    }

    private suspend fun translatePageToFile(url: String, out: File, sourceLanguage: String) {
        val page = decodePage(downloadPage(url))
        try {
            val blocks = recognize(page, sourceLanguage)
            val regions = if (blocks.isEmpty()) emptyList() else {
                val translated = translateBlocks(blocks.map { it.text }, sourceLanguage)
                blocks.mapIndexedNotNull { index, block ->
                    val text = translated.getOrNull(index).orEmpty().trim()
                    if (text.isEmpty()) null else TranslatedBlock(
                        left = block.rect.left.toFloat() / page.width,
                        top = block.rect.top.toFloat() / page.height,
                        right = block.rect.right.toFloat() / page.width,
                        bottom = block.rect.bottom.toFloat() / page.height,
                        text = text,
                        background = block.background,
                        foreground = block.foreground,
                    )
                }
            }
            val rendered = if (regions.isEmpty()) page else renderer.draw(page, regions)
            saveAsPng(rendered, out)
            if (rendered !== page) rendered.recycle()
        } finally {
            page.recycle()
        }
    }

    private suspend fun downloadPage(url: String): ByteArray = withContext(Dispatchers.IO) {
        val candidates = mangaPageCandidates(url).ifEmpty { listOf(url) }
        if (candidates.first().startsWith("file:")) {
            val path = Uri.parse(candidates.first()).path
                ?: throw IOException("Gagal mengunduh halaman: alamat lokal tidak valid")
            return@withContext File(path).readBytes()
        }
        var failure: IOException? = null
        for (candidate in candidates) {
            checkInterrupted()
            try {
                val request = Request.Builder()
                    .url(candidate)
                    .header("User-Agent", TRANSLATE_USER_AGENT)
                    // The MangaGoku CDN (and Webtoon's) answer 403 to a request without a Referer.
                    .apply { mangaImageReferer(candidate)?.let { header("Referer", it) } }
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("Gagal mengunduh halaman: HTTP ${response.code}")
                    return@withContext response.body?.bytes() ?: throw IOException("Halaman kosong")
                }
            } catch (e: IOException) {
                failure = e
            }
        }
        throw failure ?: IOException("Gagal mengunduh halaman: host tidak tersedia")
    }

    /** Decodes the page, sampling it down only when it is wider than [MAX_PAGE_WIDTH]. */
    private fun decodePage(bytes: ByteArray): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Gambar halaman ini tidak dapat dibaca untuk diterjemahkan")
        }
        var sample = 1
        while (bounds.outWidth / sample > MAX_PAGE_WIDTH) sample *= 2
        repeat(MAX_DECODE_ATTEMPTS) {
            try {
                val bitmap = BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                )
                if (bitmap != null) return bitmap
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "Ran out of memory decoding a ${bounds.outWidth}x${bounds.outHeight} page at sample $sample")
            }
            sample *= 2
        }
        throw IOException("Gambar halaman ini tidak dapat dibaca untuk diterjemahkan")
    }

    /** OCR for one page, strip by strip so a long webtoon page stays within memory limits. */
    private suspend fun recognize(page: Bitmap, sourceLanguage: String): List<RecognizedBlock> {
        val recognizer = recognizer(sourceLanguage)
        val blocks = ArrayList<RecognizedBlock>()
        var top = 0
        while (top < page.height) {
            checkInterrupted()
            val bottom = (top + STRIP_HEIGHT).coerceAtMost(page.height)
            val strip = if (top == 0 && bottom == page.height) page else
                Bitmap.createBitmap(page, 0, top, page.width, bottom - top)
            try {
                val result = recognizer.process(InputImage.fromBitmap(strip, 0)).await()
                for (block in result.textBlocks) {
                    val text = block.text.trim()
                    if (text.count(Char::isLetterOrDigit) < 2) continue
                    val box = block.boundingBox ?: continue
                    if (box.width() < 6 || box.height() < 6) continue
                    val rect = Rect(box.left, box.top + top, box.right, box.bottom + top)
                    val (background, foreground) = sampleColors(strip, box)
                    addBlock(blocks, RecognizedBlock(text, rect, background, foreground))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "OCR failed for strip at y=$top: ${e.message}")
            } finally {
                if (strip !== page) strip.recycle()
            }
            if (bottom >= page.height) break
            top = bottom - STRIP_OVERLAP
        }
        return groupBubbleBlocks(blocks, sourceLanguage)
    }

    /** Picks the most common colour around the text; that is the bubble fill, not the lettering. */
    private fun sampleColors(bitmap: Bitmap, box: Rect): Pair<Int, Int> {
        val left = box.left.coerceIn(0, bitmap.width - 1)
        val top = box.top.coerceIn(0, bitmap.height - 1)
        val right = box.right.coerceIn(left + 1, bitmap.width)
        val bottom = box.bottom.coerceIn(top + 1, bitmap.height)
        val stepX = max(1, (right - left) / 24)
        val stepY = max(1, (bottom - top) / 24)
        val buckets = HashMap<Int, IntArray>()
        var x = left
        while (x < right) {
            var y = top
            while (y < bottom) {
                var color = bitmap.getPixel(x, y)
                if (Color.alpha(color) < 128) color = Color.WHITE
                val r = Color.red(color)
                val g = Color.green(color)
                val b = Color.blue(color)
                val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
                val bucket = buckets.getOrPut(key) { IntArray(4) }
                bucket[0]++
                bucket[1] += r
                bucket[2] += g
                bucket[3] += b
                y += stepY
            }
            x += stepX
        }
        val best = buckets.values.maxByOrNull { it[0] } ?: return Color.WHITE to Color.BLACK
        val count = best[0].coerceAtLeast(1)
        val r = best[1] / count
        val g = best[2] / count
        val b = best[3] / count
        val background = Color.rgb(r, g, b)
        val luminance = 0.299f * r + 0.587f * g + 0.114f * b
        val foreground = if (luminance > 140f) Color.BLACK else Color.WHITE
        return background to foreground
    }

    /** Drops the duplicate block produced when a bubble sits on the overlap between two strips. */
    private fun addBlock(target: MutableList<RecognizedBlock>, block: RecognizedBlock) {
        if (target.any { duplicate(it, block) }) return
        target += block
    }

    private fun duplicate(a: RecognizedBlock, b: RecognizedBlock): Boolean {
        val left = max(a.rect.left, b.rect.left)
        val top = max(a.rect.top, b.rect.top)
        val right = min(a.rect.right, b.rect.right)
        val bottom = min(a.rect.bottom, b.rect.bottom)
        if (right <= left || bottom <= top) return false
        val overlap = (right - left).toLong() * (bottom - top)
        val areaA = a.rect.width().toLong() * a.rect.height()
        val areaB = b.rect.width().toLong() * b.rect.height()
        val union = (areaA + areaB - overlap).coerceAtLeast(1)
        val iou = overlap.toFloat() / union
        if (iou >= 0.7f) return true
        if (iou < 0.25f) return false
        return normalize(a.text) == normalize(b.text)
    }

    private fun normalize(text: String): String =
        text.lowercase().replace(WHITESPACE, " ").trim().trim('.', ',', '!', '?', '"', '\'')

    /** Translates every block, keeping the original order. */
    private suspend fun translateBlocks(texts: List<String>, sourceLanguage: String): List<String> =
        withContext(Dispatchers.IO) {
            val out = arrayOfNulls<String>(texts.size)
            val short = ArrayList<Int>()
            texts.forEachIndexed { index, text ->
                if (text.length <= MAX_CHARS_PER_BATCH) short += index
                else out[index] = translateLong(text, sourceLanguage)
            }
            var cursor = 0
            for (batch in translateBatches(short.map { texts[it] })) {
                val translated = translateBatch(batch, sourceLanguage)
                for (j in batch.indices) {
                    val target = short.getOrNull(cursor + j) ?: continue
                    out[target] = translated.getOrElse(j) { "" }
                }
                cursor += batch.size
            }
            out.map { it.orEmpty() }
        }

    /** A block longer than one request is split at line boundaries and translated piece by piece. */
    private suspend fun translateLong(text: String, sourceLanguage: String): String {
        val pieces = translationChunks(text, limit = MAX_CHARS_PER_BATCH)
        return pieces.map { translateSingle(it, sourceLanguage) }.joinToString(" ").trim()
    }

    private suspend fun translateBatch(texts: List<String>, sourceLanguage: String): List<String> {
        try {
            val parsed = parseTranslateBatch(request(translateBatchUrl(texts, sourceLanguage)))
            if (parsed.size == texts.size) {
                delay(REQUEST_GAP_MS)
                return parsed
            }
            Log.w(TAG, "Batch returned ${parsed.size} of ${texts.size} blocks; falling back")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Batch request failed: ${e.message}; falling back")
        }
        return texts.map { translateSingle(it, sourceLanguage) }
    }

    private suspend fun translateSingle(text: String, sourceLanguage: String): String {
        val url = TRANSLATE_SINGLE_ENDPOINT.toHttpUrl().newBuilder()
            .addQueryParameter("client", "gtx")
            .addQueryParameter("sl", sourceLanguage)
            .addQueryParameter("tl", TRANSLATE_TARGET_LANGUAGE)
            .addQueryParameter("dt", "t")
            .addQueryParameter("q", text)
            .build()
        val translated = parseTranslateSingle(request(url))
        delay(REQUEST_GAP_MS)
        return translated
    }

    private fun request(url: HttpUrl): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", TRANSLATE_USER_AGENT)
            .header("Accept", "*/*")
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                if (response.code == 429 || response.code >= 500) {
                    throw TranslatorBusyException("Layanan terjemahan sedang sibuk (HTTP ${response.code})")
                }
                throw IOException("Layanan terjemahan menolak permintaan (HTTP ${response.code})")
            }
            val body = response.body?.string() ?: throw IOException("Layanan terjemahan mengirim jawaban kosong")
            // Google answers a throttled caller with an HTML "sorry" page instead of JSON.
            if (body.trimStart().startsWith("<")) {
                throw TranslatorBusyException("Layanan terjemahan sedang sibuk")
            }
            return body
        }
    }

    private fun saveAsPng(bitmap: Bitmap, out: File) {
        out.parentFile?.mkdirs()
        val temp = File(out.parentFile, ".${out.name}.part")
        temp.delete()
        try {
            temp.outputStream().use { stream ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    throw IOException("Gagal menyimpan hasil terjemahan")
                }
            }
            if (out.exists() && !out.delete()) throw IOException("Gagal mengganti cache terjemahan")
            if (!temp.renameTo(out)) throw IOException("Gagal menyelesaikan cache terjemahan")
        } finally {
            temp.delete()
        }
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { continuation.resume(it) }
        addOnFailureListener { continuation.resumeWithException(it) }
        addOnCanceledListener { continuation.cancel() }
    }

    private fun checkInterrupted() {
        if (Thread.currentThread().isInterrupted) throw InterruptedException("Terjemahan dibatalkan")
    }

    /** Releases the ML Kit clients; the app-wide instance normally lives for the whole process. */
    fun close() {
        recognizers.values.forEach { runCatching { it.close() } }
        recognizers.clear()
    }

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }
}

/**
 * OCR returns one block per text column, so a single vertical-text bubble arrives as several tall,
 * narrow blocks. Translated separately they become a stack of one-word columns ("AKU / AKAN / AKU /
 * AKAN"), which is what made the rendered pages unreadable. Merge blocks that sit inside the same
 * bubble before translating: overlapping or vertically adjacent, and horizontally close.
 */
internal fun groupBubbleBlocks(blocks: List<RecognizedBlock>, sourceLanguage: String): List<RecognizedBlock> {
    if (blocks.size < 2) return blocks
    // Vertical Japanese reads right-to-left, so its columns must be joined in that order.
    val byPosition = if (sourceLanguage == "ja") compareBy<RecognizedBlock>({ it.rect.top }, { -it.rect.right })
    else compareBy<RecognizedBlock>({ it.rect.top }, { it.rect.left })
    val remaining = blocks.sortedWith(byPosition).toMutableList()
    val merged = ArrayList<RecognizedBlock>()
    while (remaining.isNotEmpty()) {
        val seed = remaining.removeAt(0)
        var current = seed
        val text = StringBuilder(seed.text)
        var changed = true
        while (changed) {
            changed = false
            val iterator = remaining.iterator()
            while (iterator.hasNext()) {
                val other = iterator.next()
                if (!sameBubble(current.rect, other.rect)) continue
                current = RecognizedBlock(
                    text = "",
                    rect = Rect(
                        min(current.rect.left, other.rect.left),
                        min(current.rect.top, other.rect.top),
                        max(current.rect.right, other.rect.right),
                        max(current.rect.bottom, other.rect.bottom),
                    ),
                    background = current.background,
                    foreground = current.foreground,
                )
                text.append(' ').append(other.text)
                iterator.remove()
                changed = true
            }
        }
        merged += RecognizedBlock(text.toString().trim(), current.rect, current.background, current.foreground)
    }
    return merged.sortedWith(byPosition)
}

/** Two OCR blocks belong to the same bubble when they are close and roughly aligned. */
internal fun sameBubble(a: Rect, b: Rect): Boolean {
    val horizontalGap = max(0, max(a.left, b.left) - min(a.right, b.right))
    val verticalGap = max(0, max(a.top, b.top) - min(a.bottom, b.bottom))
    val overlapX = min(a.right, b.right) - max(a.left, b.left)
    val overlapY = min(a.bottom, b.bottom) - max(a.top, b.top)
    val minWidth = min(a.width(), b.width()).coerceAtLeast(1)
    val minHeight = min(a.height(), b.height()).coerceAtLeast(1)
    // Stacked lines of one bubble: on top of each other with a small gap.
    if (verticalGap <= (minHeight * 0.55f) && overlapX >= minWidth * 0.6f) return true
    // Columns of one vertical-text bubble: both blocks are tall strips, side by side, same band.
    // Requiring tall blocks keeps two neighbouring horizontal bubbles from being merged.
    val tallA = a.height() > a.width() * 1.4f
    val tallB = b.height() > b.width() * 1.4f
    if (tallA && tallB && horizontalGap <= (minWidth * 0.3f) && overlapY >= minHeight * 0.5f) return true
    return false
}

/**
 * A vertical-text column is much taller than wide; drawn inside its own box the Indonesian text ends up
 * one word per line. Widen it around its centre, but only as far as the free space around it allows so a
 * neighbour block is never covered and nothing leaves the page.
 */
internal fun widenNarrowBlock(
    block: TranslatedBlock,
    all: List<TranslatedBlock>,
    pageWidth: Float,
    pageHeight: Float,
): TranslatedBlock {
    val left = block.left * pageWidth
    val right = block.right * pageWidth
    val top = block.top * pageHeight
    val bottom = block.bottom * pageHeight
    val width = right - left
    val height = bottom - top
    if (width <= 0f || height <= width * 1.6f) return block

    val center = (left + right) / 2f
    var limitLeft = 0f
    var limitRight = pageWidth
    for (other in all) {
        if (other === block) continue
        val oLeft = other.left * pageWidth
        val oRight = other.right * pageWidth
        val oTop = other.top * pageHeight
        val oBottom = other.bottom * pageHeight
        if (oBottom <= top || oTop >= bottom) continue
        if (oRight <= center) limitLeft = max(limitLeft, oRight)
        else if (oLeft >= center) limitRight = min(limitRight, oLeft)
    }
    // Only a modest widening: enough for a sentence per line, never a giant white box.
    val wanted = min(height * 0.55f, pageWidth * 0.5f)
    val half = max(width / 2f, wanted / 2f)
    val newLeft = max(limitLeft, center - half)
    val newRight = min(limitRight, center + half)
    if (newRight - newLeft <= width) return block
    return block.copy(left = newLeft / pageWidth, right = newRight / pageWidth)
}

/** Paints the translated lettering over the page, covering the original text with its bubble colour. */
private class TranslationRenderer(private val context: Context) {
    private val typeface: Typeface by lazy {
        runCatching { Typeface.createFromAsset(context.assets, TRANSLATION_FONT) }.getOrNull()
            ?: Typeface.DEFAULT_BOLD
    }

    fun draw(page: Bitmap, regions: List<TranslatedBlock>): Bitmap {
        val result = if (page.isMutable && page.config == Bitmap.Config.ARGB_8888) page
        else page.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        val width = result.width.toFloat()
        val height = result.height.toFloat()
        // Vertical-text columns are far too narrow for horizontal Indonesian; widen them where there is
        // free space, without ever covering a neighbouring block.
        val placed = regions.map { widenNarrowBlock(it, regions, width, height) }
        for (region in placed) {
            val text = region.text.trim()
            if (text.isEmpty()) continue
            var left = region.left * width
            var top = region.top * height
            var right = region.right * width
            var bottom = region.bottom * height
            val boxWidth = max(1f, right - left)
            val boxHeight = max(1f, bottom - top)

            val pad = max(4f, min(boxWidth, boxHeight) * 0.16f)
            val maskLeft = (left - pad).coerceAtLeast(0f)
            val maskTop = (top - pad).coerceAtLeast(0f)
            val maskRight = (right + pad).coerceAtMost(width)
            val maskBottom = (bottom + pad).coerceAtMost(height)
            val radius = min(maskRight - maskLeft, maskBottom - maskTop) * 0.16f
            val bubble = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = region.background
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(maskLeft, maskTop, maskRight, maskBottom, radius, radius, bubble)

            val innerWidth = max(1f, maskRight - maskLeft)
            val innerHeight = max(1f, maskBottom - maskTop)
            val layout = fit(text, innerWidth, innerHeight, region.foreground)
            val x = maskLeft + (innerWidth - layout.width) / 2f
            val y = maskTop + (innerHeight - layout.height) / 2f
            canvas.save()
            canvas.translate(x, y)
            layout.draw(canvas)
            canvas.restore()
        }
        return result
    }

    /**
     * Picks the largest text size that fits the bubble. The starting size is derived from the bubble
     * area rather than its height, so a wide short bubble does not get one giant letter per line.
     */
    private fun fit(text: String, maxWidth: Float, maxHeight: Float, color: Int): StaticLayout {
        val minSize = 9f
        var size = min(maxWidth * 0.22f, maxHeight * 0.85f).coerceIn(minSize, 120f)
        var chosen = buildLayout(text, newPaint(color, minSize), maxWidth)
        while (size >= minSize) {
            val layout = buildLayout(text, newPaint(color, size), maxWidth)
            chosen = layout
            val paint = newPaint(color, size)
            if (layout.height <= maxHeight &&
                layout.lineCount <= maxLines(maxHeight, size) &&
                fitsLongestWord(text, paint, maxWidth)
            ) break
            size -= 0.5f
        }
        return chosen
    }

    /** A line is ~1.15× the text size tall; never accept more lines than the bubble can hold. */
    private fun maxLines(maxHeight: Float, size: Float): Int =
        (maxHeight / (size * 1.15f)).toInt().coerceAtLeast(1)

    /**
     * A single word wider than the box must not be chopped mid-word ("DILAKUK/AN"): shrink the text
     * until the longest word fits on a line.
     */
    private fun fitsLongestWord(text: String, paint: TextPaint, maxWidth: Float): Boolean {
        val longest = text.split(' ', '\n').maxOfOrNull { it.length } ?: 0
        if (longest == 0) return true
        return paint.measureText("M".repeat(longest)) <= maxWidth
    }

    private fun newPaint(color: Int, size: Float) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        typeface = this@TranslationRenderer.typeface
        isFakeBoldText = true
    }

    private fun buildLayout(text: String, paint: TextPaint, maxWidth: Float): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, maxWidth.toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setLineSpacing(0f, 1.0f)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .build()
}

/** Chapter image translation backend (produces cached file:// page images). */
interface MangaChapterTranslator {
    /** Directory that holds translated PNGs for [chapterId]. */
    fun chapterDir(cacheDir: File, chapterId: String): File

    /** `file://` URIs of cached translated pages when every page in the chapter is ready. */
    fun cachedChapterPages(cacheDir: File, chapterId: String, pageCount: Int): List<String>?

    /**
     * One cache slot per chapter page. A null slot means that page is still being translated.
     * The default keeps other translator implementations source-compatible; progressive
     * translators should override this so the reader can display completed pages immediately.
     */
    fun cachedChapterPageSlots(cacheDir: File, chapterId: String, pageCount: Int): List<String?> {
        if (pageCount <= 0) return emptyList()
        val complete = cachedChapterPages(cacheDir, chapterId, pageCount)
        return complete?.map { it } ?: List(pageCount) { null }
    }

    /** Translate all pages of a chapter and return local file:// URIs for the translated PNGs (cached). */
    suspend fun translateChapter(
        chapterId: String,
        pageUrls: List<String>,
        cacheDir: File,
        sourceLanguage: String = "en",
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<String>
}

/** Progress/result state for chapter-wide translation. */
data class ChapterTranslationState(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    /** Reader page URIs. While running this mixes ready translations with original pages. */
    val pages: List<String>? = null,
    /** Localized failure message; internal exception text is never shown to the reader. */
    val error: UiText? = null,
)

/** Splits text at line boundaries for chunked processing; keeps every line. */
internal fun translationChunks(text: String, limit: Int = 3_000): List<String> {
    if (text.length <= limit) return listOf(text)
    val chunks = ArrayList<String>()
    val current = StringBuilder()
    fun flush() {
        if (current.isNotBlank()) chunks += current.toString().trim()
        current.clear()
    }
    for (line in text.lineSequence()) {
        if (line.length > limit) {
            flush()
            var start = 0
            while (start < line.length) {
                val end = (start + limit).coerceAtMost(line.length)
                chunks += line.substring(start, end)
                start = end
            }
            continue
        }
        if (current.isNotEmpty() && current.length + line.length + 1 > limit) flush()
        if (current.isNotEmpty()) current.append('\n')
        current.append(line)
    }
    flush()
    return chunks
}
