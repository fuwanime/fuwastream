package com.fuwanime.data.local

import com.fuwanime.data.backup.settingTypeAccepted
import kotlinx.coroutines.flow.first
import com.fuwanime.data.backup.isBackedUpSetting
import com.fuwanime.data.backup.SettingEntry
import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.fuwanime.data.OpMark
import com.fuwanime.data.notify.PinnedAiring
import com.fuwanime.data.notify.decodePin
import com.fuwanime.data.notify.encodePin
import com.fuwanime.data.manga.LastOutcome
import com.fuwanime.data.manga.decodeLastOutcomes
import com.fuwanime.data.manga.encodeLastOutcomes
import com.fuwanime.ui.legal.Onboarding
import com.fuwanime.ui.legal.migratedFirstRunDone
import com.fuwanime.ui.library.FavoriteSort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Whether the app is browsing Anime/Donghua or Reading (manga/manhwa/manhua/light novel). */
enum class ContentMode { ANIME, READING }

/** How the video fills its area: whole picture (letterboxed) or cropped to fill. */
enum class VideoResize { FIT, ZOOM }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val amoledBlack: Boolean = false,
    /** Opaque bars instead of frosted glass; blur also turns itself off on low-RAM devices. */
    val reduceTransparency: Boolean = false,
    /** Preferred stream height (e.g. 720); the closest available source is picked. */
    val preferredQuality: Int = 720,
    /** Quality preset: "auto" (network-aware), "data_saver", "best", or "manual" ([preferredQuality]). */
    val qualityMode: String = "auto",
    /** Catalogue priority for fallback streams and the 1080p upgrade, e.g. "opl,od,kr,ak,ab"; parsed by sourceOrder. */
    val sourceOrder: String = "opl,od,kr,ak,ab",
    val autoPlayNext: Boolean = true,
    val autoPip: Boolean = true,
    val doubleTapSeekSeconds: Int = 10,
    /** Downloads default lower than streaming to save storage. */
    val downloadQuality: Int = 480,
    val downloadWifiOnly: Boolean = false,
    /** Folder (tree URI) finished episodes move into; null keeps them in the app's private folder. */
    val downloadFolder: String? = null,
    /** Ask "save where?" on every download until the user ticks "always use this". */
    val downloadAsk: Boolean = true,
    /** Periodic background check for new episodes of favorited, ongoing anime. */
    val notifyNewEpisodes: Boolean = true,
    /** Release notifications for any ongoing anime, not only favourites. */
    val notifyOngoingAnime: Boolean = true,
    /** Release notifications for any ongoing manga (Comix). */
    val notifyNewChapters: Boolean = true,
    /** One daily summary of new episodes and chapters instead of a ping per title. */
    val notifyDailyDigest: Boolean = true,
    /** Notify when a newer app version is published on GitHub Releases. */
    val notifyAppUpdates: Boolean = true,
    /** Skip a marked opening without waiting for a tap. */
    val autoSkipOp: Boolean = false,
    /** Generic "+85 dtk" jump for anime whose opening is not marked yet. */
    val jumpAheadButton: Boolean = true,
    /** Stream height on metered networks; 0 follows [preferredQuality]. */
    val mobileDataQuality: Int = 0,
    /** Keep the sound playing when the screen is off or the app is left without PiP. */
    val backgroundAudio: Boolean = false,
    val videoResize: VideoResize = VideoResize.FIT,
    /** Hide explicit (18+) anime and manga from listings until the age facet asks for them. */
    val hideMature: Boolean = true,
)

private val Context.dataStore by preferencesDataStore(name = "settings")

internal object Keys {
    val nobarDeviceId = stringPreferencesKey("nobar_device_id")
    val themeMode = stringPreferencesKey("theme_mode")
    val dynamicColor = booleanPreferencesKey("dynamic_color")
    val amoledBlack = booleanPreferencesKey("amoled_black")
    val reduceTransparency = booleanPreferencesKey("reduce_transparency")
    val preferredQuality = intPreferencesKey("preferred_quality")
    val qualityMode = stringPreferencesKey("quality_mode")
    val sourceOrder = stringPreferencesKey("source_order")
    val autoPlayNext = booleanPreferencesKey("auto_play_next")
    val autoPip = booleanPreferencesKey("auto_pip")
    val doubleTapSeekSeconds = intPreferencesKey("double_tap_seek_seconds")
    val downloadQuality = intPreferencesKey("download_quality")
    val downloadWifiOnly = booleanPreferencesKey("download_wifi_only")
    val downloadFolder = stringPreferencesKey("download_folder")
    val downloadAsk = booleanPreferencesKey("download_ask")
    val notifyNewEpisodes = booleanPreferencesKey("notify_new_episodes")
    val notifyOngoingAnime = booleanPreferencesKey("notify_ongoing_anime")
    val notifyNewChapters = booleanPreferencesKey("notify_new_chapters")
    val notifyDailyDigest = booleanPreferencesKey("notify_daily_digest")
    /** Timestamp the last digest covered; rows newer than this are reported next time. */
    val digestSince = longPreferencesKey("digest_since")
    val autoSkipOp = booleanPreferencesKey("auto_skip_op")
    val jumpAheadButton = booleanPreferencesKey("jump_ahead_button")
    val mobileDataQuality = intPreferencesKey("mobile_data_quality")
    val updateDismissedTag = stringPreferencesKey("update_dismissed_tag")
    val notifyAppUpdates = booleanPreferencesKey("notify_app_updates")
    val updateNotifiedTag = stringPreferencesKey("update_notified_tag")
    val updateCheckedAtMs = longPreferencesKey("update_checked_at_ms")
    val updateCachedRelease = stringPreferencesKey("update_cached_release")
    /** Newest manga source result per source, for the "Status sumber" verdict; see encodeLastOutcomes. */
    val sourceLastOutcomes = stringPreferencesKey("source_last_outcomes")
    /** Previous Beranda visit, used for the "since you last opened" release summary. */
    val homeLastOpenMs = longPreferencesKey("home_last_open_ms")
    /** Age confirmation is a consent record, kept when user data is wiped. */
    val ageConfirmed = booleanPreferencesKey("age_confirmed")
    /** Install bookkeeping for onboarding; kept on wipe and never backed up (see isBackedUpSetting). */
    val firstRunDone = booleanPreferencesKey("first_run_done")
    val lastSeenVersionCode = intPreferencesKey("last_seen_version_code")
    val backgroundAudio = booleanPreferencesKey("background_audio")
    val videoResize = stringPreferencesKey("video_resize")
    val mangaTranslate = booleanPreferencesKey("manga_translate")
    val hideMature = booleanPreferencesKey("hide_mature")
    /** Device-local privacy switch; kept out of backups (see isBackedUpSetting). */
    val incognito = booleanPreferencesKey("incognito")
    val contentMode = stringPreferencesKey("content_mode")
    val searchKind = stringPreferencesKey("search_kind")
    val mangaAutoScroll = booleanPreferencesKey("manga_auto_scroll")
    val mangaKeepScreenOn = booleanPreferencesKey("manga_keep_screen_on")
    val mangaTapZones = stringPreferencesKey("manga_tap_zones")
    val mangaFilter = stringPreferencesKey("manga_filter")
    val mangaVolumeKeys = booleanPreferencesKey("manga_volume_keys")
    val mangaBrightness = intPreferencesKey("manga_brightness")
    val mangaDualCover = booleanPreferencesKey("manga_dual_cover_alone")
    val mangaMature = booleanPreferencesKey("manga_mature")
    val backupTreeUri = stringPreferencesKey("backup_tree_uri")
    val backupAuto = booleanPreferencesKey("backup_auto")
    val backupLastMs = longPreferencesKey("backup_last_ms")
    val backupError = stringPreferencesKey("backup_error")
    val backupPromptDismissed = booleanPreferencesKey("backup_prompt_dismissed")
    val backupFolderAdopted = booleanPreferencesKey("backup_folder_adopted")
    /** First-time player bookmark hint; per install, so a new phone shows it again (kept out of backups). */
    val bookmarkHintShown = booleanPreferencesKey("bookmark_hint_shown")
    /** The pinned airing countdown (see PinnedAiring); device state, kept out of backups. */
    val pinAiring = stringPreferencesKey("pin_airing")
    /** Local file paths for user-picked custom avatar photo and custom border image; device-only. */
    val customAvatarPath = stringPreferencesKey("profile_custom_avatar_path")
    val customBorderPath = stringPreferencesKey("profile_custom_border_path")
}

/** Where and how the backup file is written; all keys start with "backup_" so the backup itself skips them. */
data class BackupPrefs(
    val treeUri: String?,
    val auto: Boolean,
    val lastMs: Long?,
    val error: String?,
    val promptDismissed: Boolean,
    /** This install restored from, or wrote the first file into, the picked folder; see shouldWriteBackup. */
    val folderAdopted: Boolean = false,
)

class SettingsStore(private val context: Context) {
    val backup: Flow<BackupPrefs> = context.dataStore.data.map {
        BackupPrefs(it[Keys.backupTreeUri], it[Keys.backupAuto] ?: true, it[Keys.backupLastMs], it[Keys.backupError], it[Keys.backupPromptDismissed] ?: false, it[Keys.backupFolderAdopted] ?: false)
    }

    suspend fun setBackupTree(uri: String?) = context.dataStore.edit {
        if (uri == null) it.remove(Keys.backupTreeUri) else { it[Keys.backupTreeUri] = uri }
        it.remove(Keys.backupError)
        it.remove(Keys.backupFolderAdopted)
    }
    suspend fun setBackupAuto(enabled: Boolean) = context.dataStore.edit { it[Keys.backupAuto] = enabled }

    /** A success clears the last error; a failure keeps the last successful time. */
    suspend fun setBackupResult(lastMs: Long?, error: String?) = context.dataStore.edit {
        if (lastMs != null) { it[Keys.backupLastMs] = lastMs }
        if (error == null) it.remove(Keys.backupError) else { it[Keys.backupError] = error }
    }
    suspend fun dismissBackupPrompt() = context.dataStore.edit { it[Keys.backupPromptDismissed] = true }
    suspend fun adoptBackupFolder() = context.dataStore.edit { it[Keys.backupFolderAdopted] = true }

    val pinnedAiringRaw: Flow<String?> = context.dataStore.data.map { it[Keys.pinAiring] }
    val pinnedAiring: Flow<PinnedAiring?> = pinnedAiringRaw.map { decodePin(it) }
    suspend fun setPinnedAiring(pin: PinnedAiring?) = context.dataStore.edit {
        if (pin == null) it.remove(Keys.pinAiring) else it[Keys.pinAiring] = encodePin(pin)
    }

    /** Local file path of the user-picked custom profile photo, or null to use the mascot default. */
    val customAvatarPath: Flow<String?> = context.dataStore.data.map { it[Keys.customAvatarPath] }
    suspend fun setCustomAvatarPath(path: String?) = context.dataStore.edit {
        if (path.isNullOrBlank()) it.remove(Keys.customAvatarPath) else it[Keys.customAvatarPath] = path
    }

    /** Local file path of the user-picked custom border image, or null when unset. */
    val customBorderPath: Flow<String?> = context.dataStore.data.map { it[Keys.customBorderPath] }
    suspend fun setCustomBorderPath(path: String?) = context.dataStore.edit {
        if (path.isNullOrBlank()) it.remove(Keys.customBorderPath) else it[Keys.customBorderPath] = path
    }

    /** False until the player's one-line bookmark hint has been shown (or tapped away) once. */
    val bookmarkHintShown: Flow<Boolean> = context.dataStore.data.map { it[Keys.bookmarkHintShown] ?: false }
    suspend fun dismissBookmarkHint() = context.dataStore.edit { it[Keys.bookmarkHintShown] = true }

    /** Every user preference as typed strings, minus install bookkeeping (see isBackedUpSetting). */
    suspend fun exportSettings(): List<SettingEntry> =
        context.dataStore.data.first().asMap().mapNotNull { (key, value) ->
            if (!isBackedUpSetting(key.name)) return@mapNotNull null
            val type = when (value) {
                is String -> "string"
                is Boolean -> "boolean"
                is Int -> "int"
                is Long -> "long"
                is Double -> "double"
                else -> return@mapNotNull null
            }
            SettingEntry(key.name, type, value.toString())
        }

    /** Writes backed-up preferences; unknown types and unparseable values are skipped, not guessed. */
    suspend fun importSettings(entries: List<SettingEntry>) = context.dataStore.edit { prefs ->
        entries.filter { isBackedUpSetting(it.key) && settingTypeAccepted(it.key, it.type) }.forEach { e ->
            when (e.type) {
                "string" -> { prefs[stringPreferencesKey(e.key)] = e.value }
                "boolean" -> e.value.toBooleanStrictOrNull()?.let { prefs[booleanPreferencesKey(e.key)] = it }
                "int" -> e.value.toIntOrNull()?.let { prefs[intPreferencesKey(e.key)] = it }
                "long" -> e.value.toLongOrNull()?.let { prefs[longPreferencesKey(e.key)] = it }
                "double" -> e.value.toDoubleOrNull()?.let { prefs[doublePreferencesKey(e.key)] = it }
            }
        }
    }



    /** Random id this install uses in watch-party rooms; created on first use and never backed up. */
    suspend fun nobarDeviceId(): String {
        context.dataStore.data.first()[Keys.nobarDeviceId]?.let { return it }
        var id = ""
        context.dataStore.edit { p -> id = p[Keys.nobarDeviceId] ?: java.util.UUID.randomUUID().toString().also { p[Keys.nobarDeviceId] = it } }
        return id
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }

    /** Timestamp of the previous Beranda visit; null on a fresh install. */
    suspend fun lastHomeOpen(): Long? = context.dataStore.data.first()[Keys.homeLastOpenMs]

    suspend fun markHomeOpened(now: Long = System.currentTimeMillis()) =
        context.dataStore.edit { it[Keys.homeLastOpenMs] = now }

    /** False until the user confirms they are 13+ on the first launch. */
    val ageConfirmed: Flow<Boolean> = context.dataStore.data.map { it[Keys.ageConfirmed] ?: false }

    suspend fun confirmAge() = context.dataStore.edit { it[Keys.ageConfirmed] = true }

    /** Null while a flag was never written. */
    val onboarding: Flow<Onboarding> = context.dataStore.data.map { Onboarding(it[Keys.firstRunDone], it[Keys.lastSeenVersionCode]) }

    /** An install that confirmed its age before this feature existed skips the first run. Run before the UI reads [onboarding]. */
    suspend fun migrateExistingInstall() = context.dataStore.edit {
        migratedFirstRunDone(it[Keys.ageConfirmed] == true, it[Keys.firstRunDone], it[Keys.lastSeenVersionCode])?.let { v -> it[Keys.firstRunDone] = v }
    }

    suspend fun completeFirstRun(versionCode: Int) = context.dataStore.edit {
        it[Keys.firstRunDone] = true
        it[Keys.lastSeenVersionCode] = versionCode
    }

    suspend fun setLastSeenVersionCode(code: Int) = context.dataStore.edit { it[Keys.lastSeenVersionCode] = code }

    /**
     * Deletes every user-created preference (theme, qualities, OP marks, update bookkeeping).
     * The age confirmation and the onboarding flags are kept so neither the gate nor the first run reappears after a wipe.
     */
    suspend fun clearUserData() = context.dataStore.edit { prefs ->
        val age = prefs[Keys.ageConfirmed]
        val firstRun = prefs[Keys.firstRunDone]
        val lastSeen = prefs[Keys.lastSeenVersionCode]
        prefs.clear()
        if (age != null) prefs[Keys.ageConfirmed] = age
        if (firstRun != null) prefs[Keys.firstRunDone] = firstRun
        if (lastSeen != null) prefs[Keys.lastSeenVersionCode] = lastSeen
    }


    suspend fun setThemeMode(mode: ThemeMode) = context.dataStore.edit { it[Keys.themeMode] = mode.name }
    suspend fun setDynamicColor(enabled: Boolean) = context.dataStore.edit { it[Keys.dynamicColor] = enabled }
    suspend fun setAmoledBlack(enabled: Boolean) = context.dataStore.edit { it[Keys.amoledBlack] = enabled }
    suspend fun setReduceTransparency(enabled: Boolean) = context.dataStore.edit { it[Keys.reduceTransparency] = enabled }
    suspend fun setPreferredQuality(height: Int) = context.dataStore.edit { it[Keys.preferredQuality] = height }
    suspend fun setQualityMode(mode: String) = context.dataStore.edit { it[Keys.qualityMode] = mode }
    suspend fun setSourceOrder(order: List<String>) = context.dataStore.edit { it[Keys.sourceOrder] = order.joinToString(",") }
    suspend fun setAutoPlayNext(enabled: Boolean) = context.dataStore.edit { it[Keys.autoPlayNext] = enabled }
    suspend fun setAutoPip(enabled: Boolean) = context.dataStore.edit { it[Keys.autoPip] = enabled }
    suspend fun setDoubleTapSeekSeconds(seconds: Int) = context.dataStore.edit { it[Keys.doubleTapSeekSeconds] = seconds }
    suspend fun setDownloadQuality(height: Int) = context.dataStore.edit { it[Keys.downloadQuality] = height }
    suspend fun setDownloadWifiOnly(enabled: Boolean) = context.dataStore.edit { it[Keys.downloadWifiOnly] = enabled }
    suspend fun setDownloadAsk(enabled: Boolean) = context.dataStore.edit { it[Keys.downloadAsk] = enabled }
    suspend fun setDownloadFolder(treeUri: String?) = context.dataStore.edit { if (treeUri == null) it.remove(Keys.downloadFolder) else it[Keys.downloadFolder] = treeUri }
    suspend fun setNotifyNewEpisodes(enabled: Boolean) = context.dataStore.edit { it[Keys.notifyNewEpisodes] = enabled }
    suspend fun setNotifyOngoingAnime(enabled: Boolean) = context.dataStore.edit { it[Keys.notifyOngoingAnime] = enabled }
    suspend fun setNotifyNewChapters(enabled: Boolean) = context.dataStore.edit { it[Keys.notifyNewChapters] = enabled }

    suspend fun setNotifyDailyDigest(enabled: Boolean) = context.dataStore.edit { it[Keys.notifyDailyDigest] = enabled }

    /** Last moment the digest reported on; 0 means "nothing reported yet". */
    suspend fun digestSince(): Long =
        context.dataStore.data.map { it[Keys.digestSince] ?: 0L }.firstOrNull() ?: 0L

    suspend fun setDigestSince(timestamp: Long) = context.dataStore.edit { it[Keys.digestSince] = timestamp }
    suspend fun setNotifyAppUpdates(enabled: Boolean) = context.dataStore.edit { it[Keys.notifyAppUpdates] = enabled }
    suspend fun setAutoSkipOp(enabled: Boolean) = context.dataStore.edit { it[Keys.autoSkipOp] = enabled }
    suspend fun setJumpAheadButton(enabled: Boolean) = context.dataStore.edit { it[Keys.jumpAheadButton] = enabled }
    suspend fun setMobileDataQuality(height: Int) = context.dataStore.edit { it[Keys.mobileDataQuality] = height }
    suspend fun setBackgroundAudio(enabled: Boolean) = context.dataStore.edit { it[Keys.backgroundAudio] = enabled }
    suspend fun setVideoResize(mode: VideoResize) = context.dataStore.edit { it[Keys.videoResize] = mode.name }

    /** English image chapters (Comix) are translated to Indonesian on-device once the reader opts in. */
    val mangaTranslate: Flow<Boolean> = context.dataStore.data.map { it[Keys.mangaTranslate] ?: false }
    suspend fun setMangaTranslate(enabled: Boolean) = context.dataStore.edit { it[Keys.mangaTranslate] = enabled }

    /** Continuously advances the vertical manga reader; off by default so existing reading behavior never changes. */
    val mangaAutoScroll: Flow<Boolean> = context.dataStore.data.map { it[Keys.mangaAutoScroll] ?: false }
    suspend fun setMangaAutoScroll(enabled: Boolean) = context.dataStore.edit { it[Keys.mangaAutoScroll] = enabled }

    /** Keep the screen awake while the manga reader is open. */
    val mangaKeepScreenOn: Flow<Boolean> = context.dataStore.data.map { it[Keys.mangaKeepScreenOn] ?: false }
    suspend fun setMangaKeepScreenOn(enabled: Boolean) = context.dataStore.edit { it[Keys.mangaKeepScreenOn] = enabled }

    /** Reader comfort options; every default equals the previous behaviour. Brightness is a percent, 0 = follow system. */
    val mangaTapZones: Flow<String> = context.dataStore.data.map { it[Keys.mangaTapZones] ?: "OFF" }
    suspend fun setMangaTapZones(v: String) = context.dataStore.edit { it[Keys.mangaTapZones] = v }
    val mangaFilter: Flow<String> = context.dataStore.data.map { it[Keys.mangaFilter] ?: "NONE" }
    suspend fun setMangaFilter(v: String) = context.dataStore.edit { it[Keys.mangaFilter] = v }
    val mangaVolumeKeys: Flow<Boolean> = context.dataStore.data.map { it[Keys.mangaVolumeKeys] ?: false }
    suspend fun setMangaVolumeKeys(v: Boolean) = context.dataStore.edit { it[Keys.mangaVolumeKeys] = v }
    val mangaDualCover: Flow<Boolean> = context.dataStore.data.map { it[Keys.mangaDualCover] ?: true }
    suspend fun setMangaDualCover(v: Boolean) = context.dataStore.edit { it[Keys.mangaDualCover] = v }
    val mangaBrightness: Flow<Int> = context.dataStore.data.map { it[Keys.mangaBrightness] ?: 0 }
    suspend fun setMangaBrightness(v: Int) = context.dataStore.edit { it[Keys.mangaBrightness] = v }

    /**
     * Global mature-content switch. The existing `manga_mature` storage key is retained so users and backups keep
     * their preference; it now also controls explicit anime genres (Ecchi/Erotica/Hentai).
     */
    val matureContent: Flow<Boolean> = context.dataStore.data.map { it[Keys.mangaMature] ?: false }
    suspend fun setMatureContent(enabled: Boolean) = context.dataStore.edit { it[Keys.mangaMature] = enabled }

    /** Compat alias used by existing manga UI. */
    val mangaMature: Flow<Boolean> get() = matureContent
    suspend fun setMangaMature(enabled: Boolean) = setMatureContent(enabled)

    /** Default-on 18+ filter for the browse/search lists; the age facet can still reveal adult titles. */
    val hideMature: Flow<Boolean> = context.dataStore.data.map { it[Keys.hideMature] ?: true }
    suspend fun setHideMature(enabled: Boolean) = context.dataStore.edit { it[Keys.hideMature] = enabled }

    /** While on, no history, progress, search, XP or quest writes (see data/Incognito.kt). */
    val incognito: Flow<Boolean> = context.dataStore.data.map { it[Keys.incognito] ?: false }
    suspend fun setIncognito(enabled: Boolean) = context.dataStore.edit { it[Keys.incognito] = enabled }

    /** Local browse mode; not persisted in the backup file. */
    val contentMode: Flow<ContentMode> = context.dataStore.data.map {
        runCatching { ContentMode.valueOf(it[Keys.contentMode].orEmpty()) }.getOrDefault(ContentMode.ANIME)
    }
    suspend fun setContentMode(mode: ContentMode) = context.dataStore.edit { it[Keys.contentMode] = mode.name }

    /** ANIME/MANGA/ALL choice of the explore search, kept between visits. */
    val searchKind: Flow<String> = context.dataStore.data.map { it[Keys.searchKind].orEmpty() }
    suspend fun setSearchKind(kind: String) = context.dataStore.edit { it[Keys.searchKind] = kind }

    /** Opening marked by the user for an anime; the same range applies to all its episodes. */
    fun opMark(animeId: String): Flow<OpMark?> = context.dataStore.data.map { prefs ->
        val start = prefs[longPreferencesKey("op_start_$animeId")]
        val end = prefs[longPreferencesKey("op_end_$animeId")]
        if (start != null && end != null) OpMark(start, end) else null
    }

    suspend fun setOpMark(animeId: String, mark: OpMark) = context.dataStore.edit {
        it[longPreferencesKey("op_start_$animeId")] = mark.startMs
        it[longPreferencesKey("op_end_$animeId")] = mark.endMs
    }

    suspend fun clearOpMark(animeId: String) = context.dataStore.edit {
        it.remove(longPreferencesKey("op_start_$animeId"))
        it.remove(longPreferencesKey("op_end_$animeId"))
    }

    /** Latest episode number already seen/notified for a favorited anime (per-anime key). */
    suspend fun notifyBaseline(animeId: String): Double? =
        context.dataStore.data.map { it[doublePreferencesKey("notify_baseline_$animeId")] }.firstOrNull()

    suspend fun setNotifyBaseline(animeId: String, episode: Double) {
        context.dataStore.edit { it[doublePreferencesKey("notify_baseline_$animeId")] = episode }
    }

    /** Newest episode already auto-downloaded for one anime, independent of the notification mode. */
    suspend fun episodeDownloadBaseline(animeId: String): Double? =
        context.dataStore.data.map { it[doublePreferencesKey("download_baseline_$animeId")] }.firstOrNull()

    suspend fun setEpisodeDownloadBaseline(animeId: String, episode: Double) {
        context.dataStore.edit { it[doublePreferencesKey("download_baseline_$animeId")] = episode }
    }

    /** Newest episode already notified from the global ongoing-anime feed (per-anime key). */
    suspend fun releaseBaseline(animeId: String): Double? =
        context.dataStore.data.map { it[doublePreferencesKey("notify_release_$animeId")] }.firstOrNull()

    suspend fun setReleaseBaseline(animeId: String, episode: Double) {
        context.dataStore.edit { it[doublePreferencesKey("notify_release_$animeId")] = episode }
    }

    /** Newest chapter already notified from the global ongoing-manga feed (per-manga key). */
    suspend fun mangaBaseline(mangaId: String): Double? =
        context.dataStore.data.map { it[doublePreferencesKey("notify_manga_$mangaId")] }.firstOrNull()

    suspend fun setMangaBaseline(mangaId: String, chapter: Double) {
        context.dataStore.edit { it[doublePreferencesKey("notify_manga_$mangaId")] = chapter }
    }

    /** When the manga update worker last checked this title (epoch ms); 0 when never. */
    suspend fun mangaCheckedAt(mangaId: String): Long =
        context.dataStore.data.map { it[longPreferencesKey("manga_checked_$mangaId")] }.firstOrNull() ?: 0L

    suspend fun setMangaCheckedAt(mangaId: String, at: Long) {
        context.dataStore.edit { it[longPreferencesKey("manga_checked_$mangaId")] = at }
    }

    /** Koleksi → Favorit order; unknown stored names fall back to [FavoriteSort.ADDED]. */
    val favoriteSort: Flow<FavoriteSort> = context.dataStore.data.map { prefs ->
        FavoriteSort.entries.firstOrNull { it.name == prefs[stringPreferencesKey("favorite_sort")] } ?: FavoriteSort.ADDED
    }

    suspend fun setFavoriteSort(sort: FavoriteSort) = context.dataStore.edit { it[stringPreferencesKey("favorite_sort")] = sort.name }

    /** Every notify baseline, keyed by animeId. */
    val notifyBaselines: Flow<Map<String, Double>> = context.dataStore.data.map { prefs ->
        prefs.asMap().mapNotNull { (key, value) ->
            val id = key.name.removePrefix("notify_baseline_")
            if (id != key.name && value is Double) id to value else null
        }.toMap()
    }

    suspend fun dismissedUpdateTag(): String? =
        context.dataStore.data.map { it[Keys.updateDismissedTag] }.firstOrNull()

    suspend fun dismissUpdate(tag: String) = context.dataStore.edit { it[Keys.updateDismissedTag] = tag }

    suspend fun updateNotifiedTag(): String? =
        context.dataStore.data.map { it[Keys.updateNotifiedTag] }.firstOrNull()

    suspend fun setUpdateNotifiedTag(tag: String) = context.dataStore.edit { it[Keys.updateNotifiedTag] = tag }

    /** When the last successful update check ran and the release JSON it returned, or null. */
    suspend fun updateCheck(): Pair<Long, String>? = context.dataStore.data.map {
        val at = it[Keys.updateCheckedAtMs]
        val json = it[Keys.updateCachedRelease]
        if (at != null && json != null) at to json else null
    }.firstOrNull()

    suspend fun saveUpdateCheck(atMs: Long, releaseJson: String) = context.dataStore.edit {
        it[Keys.updateCheckedAtMs] = atMs
        it[Keys.updateCachedRelease] = releaseJson
    }

    suspend fun sourceLastOutcomes(): Map<String, LastOutcome> = decodeLastOutcomes(context.dataStore.data.firstOrNull()?.get(Keys.sourceLastOutcomes))

    /** One edit transaction, so two sources reporting at once keep both entries. */
    suspend fun recordSourceLast(id: String, ok: Boolean, at: Long) = context.dataStore.edit {
        it[Keys.sourceLastOutcomes] = encodeLastOutcomes(decodeLastOutcomes(it[Keys.sourceLastOutcomes]) + (id to LastOutcome(ok, at)))
    }
}

internal fun Preferences.toSettings(): AppSettings {
    val d = AppSettings()
    return AppSettings(
        themeMode = this[Keys.themeMode]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.themeMode,
        dynamicColor = this[Keys.dynamicColor] ?: d.dynamicColor,
        amoledBlack = this[Keys.amoledBlack] ?: d.amoledBlack,
        reduceTransparency = this[Keys.reduceTransparency] ?: d.reduceTransparency,
        preferredQuality = this[Keys.preferredQuality] ?: d.preferredQuality,
        qualityMode = this[Keys.qualityMode] ?: d.qualityMode,
        sourceOrder = this[Keys.sourceOrder] ?: d.sourceOrder,
        autoPlayNext = this[Keys.autoPlayNext] ?: d.autoPlayNext,
        autoPip = this[Keys.autoPip] ?: d.autoPip,
        doubleTapSeekSeconds = this[Keys.doubleTapSeekSeconds] ?: d.doubleTapSeekSeconds,
        downloadQuality = this[Keys.downloadQuality] ?: d.downloadQuality,
        downloadWifiOnly = this[Keys.downloadWifiOnly] ?: d.downloadWifiOnly,
        downloadFolder = this[Keys.downloadFolder],
        downloadAsk = this[Keys.downloadAsk] ?: d.downloadAsk,
        notifyNewEpisodes = this[Keys.notifyNewEpisodes] ?: d.notifyNewEpisodes,
        notifyOngoingAnime = this[Keys.notifyOngoingAnime] ?: d.notifyOngoingAnime,
        notifyNewChapters = this[Keys.notifyNewChapters] ?: d.notifyNewChapters,
        notifyDailyDigest = this[Keys.notifyDailyDigest] ?: d.notifyDailyDigest,
        notifyAppUpdates = this[Keys.notifyAppUpdates] ?: d.notifyAppUpdates,
        autoSkipOp = this[Keys.autoSkipOp] ?: d.autoSkipOp,
        jumpAheadButton = this[Keys.jumpAheadButton] ?: d.jumpAheadButton,
        mobileDataQuality = this[Keys.mobileDataQuality] ?: d.mobileDataQuality,
        backgroundAudio = this[Keys.backgroundAudio] ?: d.backgroundAudio,
        videoResize = this[Keys.videoResize]?.let { runCatching { VideoResize.valueOf(it) }.getOrNull() } ?: d.videoResize,
        hideMature = this[Keys.hideMature] ?: d.hideMature,
    )
}
