package com.fuwanime.data.core

import com.fuwanime.data.backup.BackupHeader
import com.squareup.moshi.Moshi
import java.text.Normalizer
import kotlin.math.abs

/** One AniList candidate for title matching: every name it goes by and its year. */
data class TitleCandidate(val names: List<String>, val year: Int?)

/** A backup row's primary key and the timestamp or total that decides its merge. */
data class KeyStamp(val key: String, val stamp: Long)

data class ProfileRow(val name: String, val xp: Long, val equippedBorder: String?)

data class QuestRow(val id: String, val progress: Int, val claimed: Int)

/** Otakudesu page readers' results; ids are `od:<slug>` and `od:<animeSlug>:<episodeSlug>`. */
data class OdCard(val id: String, val title: String, val poster: String, val status: String, val genres: List<String>)

data class OdDetail(
    val title: String, val synopsis: String, val alternativeTitles: String, val poster: String, val type: String,
    val year: String, val status: String, val studio: String, val genres: List<String>,
)

data class OdEpisode(val id: String, val number: String, val title: String, val releaseDate: String)

data class OdMirror(val label: String, val id: Long, val index: Int, val quality: String)

data class OdDownload(val quality: String, val href: String)

data class OdActions(val nonceAction: String, val embedAction: String)

/** Backup header verdicts. */
object HeaderStatus {
    const val READABLE = 0
    const val TOO_NEW = 1
    const val CORRUPT = 2
}

/** Logic that has a Rust implementation. [KotlinCore] is always available and is the reference behaviour. */
interface CoreBridge {
    /** Which implementation answers: "kotlin", or the Rust crate version. */
    fun version(): String

    fun normTitle(s: String?): String

    /** Index of the first candidate that shares a normalised name with the wanted titles and fits the year, else null. */
    fun pickMatchIndex(title: String, synonyms: List<String>, airedYear: Int?, candidates: List<TitleCandidate>, yearTolerance: Int): Int?

    /** A [HeaderStatus] from the backup's `app` and `format` alone, so a newer format is told apart from a parse failure. */
    fun backupHeaderStatus(json: String): Int

    fun isBackedUpSetting(key: String): Boolean

    fun settingTypeAccepted(key: String, type: String): Boolean

    fun shouldWriteBackup(localEmpty: Boolean, fileExists: Boolean, folderAdopted: Boolean): Boolean

    /** Indices into [backup] of the rows missing locally or with a strictly larger stamp. */
    fun newerIndices(local: List<KeyStamp>, backup: List<KeyStamp>): List<Int>

    /** Indices into [backup] of the keys missing locally. */
    fun missingIndices(local: List<String>, backup: List<String>): List<Int>

    /** [backup] must carry only a border the app knows. XP: max, capped; name and border stay local unless empty. */
    fun mergeProfile(local: ProfileRow?, backup: ProfileRow?): ProfileRow?

    /** Rows to upsert; [caps] holds the target of each [backup] quest. */
    fun mergeQuests(local: List<QuestRow>, backup: List<QuestRow>, caps: List<Int>): List<QuestRow>

    // Otakudesu html/json readers (see OtakudesuParse); no network here.
    fun odHasNext(html: String): Boolean
    fun odCards(html: String, status: String): List<OdCard>
    fun odSearchCards(html: String): List<OdCard>
    fun odDetail(html: String, slug: String): OdDetail
    fun odEpisodeNumber(text: String): String?
    fun odEpisodes(html: String, animeSlug: String): List<OdEpisode>
    fun odEpisodeTitle(html: String): String
    fun odMirrors(html: String): List<OdMirror>
    fun odActions(html: String): OdActions
    fun odJsonData(json: String): String?
    fun odDecodeBase64(s: String): String?
    fun odIframeSrc(html: String): String?
    fun odDesustreamVideo(html: String): String?
    fun odDownloads(html: String): List<OdDownload>
}

object KotlinCore : CoreBridge {
    private val SEASON_WORDS = Regex("\\b(season|the|part|cour)\\b")
    private val NON_ALNUM = Regex("[^a-z0-9]")
    private val MARKS = Regex("\\p{M}+")

    override fun version(): String = "kotlin"

    override fun normTitle(s: String?): String {
        if (s.isNullOrBlank()) return ""
        val ascii = MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFKD), "").lowercase()
        return NON_ALNUM.replace(SEASON_WORDS.replace(ascii, " "), "")
    }

    override fun pickMatchIndex(title: String, synonyms: List<String>, airedYear: Int?, candidates: List<TitleCandidate>, yearTolerance: Int): Int? {
        val wanted = (listOf(title) + synonyms).map(::normTitle).filter { it.isNotEmpty() }.toSet()
        if (wanted.isEmpty()) return null
        return candidates.indexOfFirst { c ->
            c.names.map(::normTitle).any { it.isNotEmpty() && it in wanted } &&
                (airedYear == null || (c.year != null && abs(c.year - airedYear) <= yearTolerance))
        }.takeIf { it >= 0 }
    }

    private val headerAdapter = Moshi.Builder().build().adapter(BackupHeader::class.java).lenient()

    override fun backupHeaderStatus(json: String): Int {
        val header = runCatching { headerAdapter.fromJson(json) }.getOrNull() ?: return HeaderStatus.CORRUPT
        if (header.app != "fuwanime" || header.format == null) return HeaderStatus.CORRUPT
        return if (header.format > 5) HeaderStatus.TOO_NEW else HeaderStatus.READABLE
    }

    private val UNBACKED_PREFIXES = listOf("app_lock_", "notify_baseline_", "notify_release_", "notify_manga_", "manga_checked_", "download_baseline_", "backup_", "webdav_")
    private val UNBACKED_KEYS = setOf(
        "incognito", "update_last_check_ms", "update_dismissed_tag", "home_last_open_ms", "bookmark_hint_shown", "first_run_done",
        "last_seen_version_code", "source_last_outcomes", "pin_airing", "nobar_device_id",
    )

    override fun isBackedUpSetting(key: String): Boolean = key !in UNBACKED_KEYS && UNBACKED_PREFIXES.none { key.startsWith(it) }

    /** Types the app reads each preference as; a backup entry with another type would crash the reader (ClassCastException). */
    private val SETTING_TYPES = mapOf(
        "theme_mode" to "string", "source_order" to "string", "video_resize" to "string", "favorite_sort" to "string",
        "dynamic_color" to "boolean", "amoled_black" to "boolean", "reduce_transparency" to "boolean", "auto_play_next" to "boolean", "auto_pip" to "boolean",
        "download_wifi_only" to "boolean", "notify_new_episodes" to "boolean", "auto_skip_op" to "boolean",
        "notify_ongoing_anime" to "boolean", "notify_new_chapters" to "boolean",
        "jump_ahead_button" to "boolean", "age_confirmed" to "boolean", "background_audio" to "boolean", "manga_data_saver" to "boolean", "manga_mature" to "boolean", "manga_translate" to "boolean", "manga_auto_scroll" to "boolean", "manga_keep_screen_on" to "boolean", "manga_tap_zones" to "string", "manga_filter" to "string", "manga_volume_keys" to "boolean", "manga_brightness" to "int", "manga_dual_cover_alone" to "boolean",
        "preferred_quality" to "int", "double_tap_seek_seconds" to "int", "download_quality" to "int", "mobile_data_quality" to "int",
    )
    private val SUPPORTED_TYPES = setOf("string", "boolean", "int", "long", "double")

    override fun settingTypeAccepted(key: String, type: String): Boolean {
        if (type !in SUPPORTED_TYPES) return false
        val expected = SETTING_TYPES[key] ?: if (key.startsWith("op_start_") || key.startsWith("op_end_")) "long" else null
        return expected == null || expected == type
    }

    override fun shouldWriteBackup(localEmpty: Boolean, fileExists: Boolean, folderAdopted: Boolean): Boolean =
        !fileExists || (folderAdopted && !localEmpty)

    override fun newerIndices(local: List<KeyStamp>, backup: List<KeyStamp>): List<Int> {
        val mine = local.associate { it.key to it.stamp }
        return backup.indices.filter { i -> mine[backup[i].key].let { it == null || backup[i].stamp > it } }
    }

    override fun missingIndices(local: List<String>, backup: List<String>): List<Int> {
        val mine = local.toHashSet()
        return backup.indices.filter { backup[it] !in mine }
    }

    override fun mergeProfile(local: ProfileRow?, backup: ProfileRow?): ProfileRow? {
        if (backup == null) return local
        val xp = backup.xp.coerceIn(0, 10_000_000L)
        val name = backup.name.take(64)
        if (local == null) return ProfileRow(name, xp, backup.equippedBorder)
        return ProfileRow(local.name.ifBlank { name }, maxOf(local.xp, xp), local.equippedBorder ?: backup.equippedBorder)
    }

    override fun mergeQuests(local: List<QuestRow>, backup: List<QuestRow>, caps: List<Int>): List<QuestRow> {
        val mine = local.associateBy { it.id }
        return backup.mapIndexed { i, b ->
            val l = mine[b.id]
            QuestRow(b.id, maxOf(l?.progress ?: 0, b.progress.coerceIn(0, caps[i])), if (l?.claimed == 1 || b.claimed == 1) 1 else 0)
        }.filter { it != mine[it.id] }
    }

    override fun odHasNext(html: String) = OtakudesuKotlin.hasNext(html)
    override fun odCards(html: String, status: String) = OtakudesuKotlin.cards(html, status)
    override fun odSearchCards(html: String) = OtakudesuKotlin.searchCards(html)
    override fun odDetail(html: String, slug: String) = OtakudesuKotlin.detail(html, slug)
    override fun odEpisodeNumber(text: String) = OtakudesuKotlin.episodeNumber(text)
    override fun odEpisodes(html: String, animeSlug: String) = OtakudesuKotlin.episodes(html, animeSlug)
    override fun odEpisodeTitle(html: String) = OtakudesuKotlin.episodeTitle(html)
    override fun odMirrors(html: String) = OtakudesuKotlin.mirrors(html)
    override fun odActions(html: String) = OtakudesuKotlin.actions(html)
    override fun odJsonData(json: String) = OtakudesuKotlin.jsonData(json)
    override fun odDecodeBase64(s: String) = OtakudesuKotlin.decodeBase64(s)
    override fun odIframeSrc(html: String) = OtakudesuKotlin.iframeSrc(html)
    override fun odDesustreamVideo(html: String) = OtakudesuKotlin.desustreamVideo(html)
    override fun odDownloads(html: String) = OtakudesuKotlin.downloads(html)
}
