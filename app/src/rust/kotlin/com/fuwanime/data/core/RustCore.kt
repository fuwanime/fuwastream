package com.fuwanime.data.core

import uniffi.fuwa_core.KeyStamp as RKeyStamp
import uniffi.fuwa_core.MatchCandidate
import uniffi.fuwa_core.OdCard as ROdCard
import uniffi.fuwa_core.OdDetail as ROdDetail
import uniffi.fuwa_core.OdDownload as ROdDownload
import uniffi.fuwa_core.OdEpisode as ROdEpisode
import uniffi.fuwa_core.OdMirror as ROdMirror
import uniffi.fuwa_core.odActions as rustOdActions
import uniffi.fuwa_core.odCards as rustOdCards
import uniffi.fuwa_core.odDecodeBase64 as rustOdDecodeBase64
import uniffi.fuwa_core.odDesustreamVideo as rustOdDesustreamVideo
import uniffi.fuwa_core.odDetail as rustOdDetail
import uniffi.fuwa_core.odDownloads as rustOdDownloads
import uniffi.fuwa_core.odEpisodeNumber as rustOdEpisodeNumber
import uniffi.fuwa_core.odEpisodeTitle as rustOdEpisodeTitle
import uniffi.fuwa_core.odEpisodes as rustOdEpisodes
import uniffi.fuwa_core.odHasNext as rustOdHasNext
import uniffi.fuwa_core.odIframeSrc as rustOdIframeSrc
import uniffi.fuwa_core.odJsonData as rustOdJsonData
import uniffi.fuwa_core.odMirrors as rustOdMirrors
import uniffi.fuwa_core.odSearchCards as rustOdSearchCards
import uniffi.fuwa_core.ProfileRow as RProfileRow
import uniffi.fuwa_core.QuestRow as RQuestRow
import uniffi.fuwa_core.backupHeaderStatus as rustBackupHeaderStatus
import uniffi.fuwa_core.isBackedUpSetting as rustIsBackedUpSetting
import uniffi.fuwa_core.mergeProfile as rustMergeProfile
import uniffi.fuwa_core.mergeQuests as rustMergeQuests
import uniffi.fuwa_core.missingIndices as rustMissingIndices
import uniffi.fuwa_core.newerIndices as rustNewerIndices
import uniffi.fuwa_core.settingTypeAccepted as rustSettingTypeAccepted
import uniffi.fuwa_core.shouldWriteBackup as rustShouldWriteBackup
import uniffi.fuwa_core.coreVersion
import uniffi.fuwa_core.normTitle as rustNormTitle
import uniffi.fuwa_core.pickMatchIndex as rustPickMatchIndex

/** The only file that touches the generated UniFFI bindings; compiled only when Rust is built. */
object RustCore : CoreBridge {
    override fun version(): String = coreVersion()

    override fun normTitle(s: String?): String = rustNormTitle(s)

    override fun pickMatchIndex(title: String, synonyms: List<String>, airedYear: Int?, candidates: List<TitleCandidate>, yearTolerance: Int): Int? =
        rustPickMatchIndex(title, synonyms, airedYear, candidates.map { MatchCandidate(it.names, it.year) }, yearTolerance)

    override fun backupHeaderStatus(json: String): Int = rustBackupHeaderStatus(json)

    override fun isBackedUpSetting(key: String): Boolean = rustIsBackedUpSetting(key)

    override fun settingTypeAccepted(key: String, type: String): Boolean = rustSettingTypeAccepted(key, type)

    override fun shouldWriteBackup(localEmpty: Boolean, fileExists: Boolean, folderAdopted: Boolean): Boolean =
        rustShouldWriteBackup(localEmpty, fileExists, folderAdopted)

    override fun newerIndices(local: List<KeyStamp>, backup: List<KeyStamp>): List<Int> =
        rustNewerIndices(local.map { RKeyStamp(it.key, it.stamp) }, backup.map { RKeyStamp(it.key, it.stamp) })

    override fun missingIndices(local: List<String>, backup: List<String>): List<Int> = rustMissingIndices(local, backup)

    override fun mergeProfile(local: ProfileRow?, backup: ProfileRow?): ProfileRow? =
        rustMergeProfile(local?.let { RProfileRow(it.name, it.xp, it.equippedBorder) }, backup?.let { RProfileRow(it.name, it.xp, it.equippedBorder) })
            ?.let { ProfileRow(it.name, it.xp, it.equippedBorder) }

    override fun mergeQuests(local: List<QuestRow>, backup: List<QuestRow>, caps: List<Int>): List<QuestRow> =
        rustMergeQuests(local.map { RQuestRow(it.id, it.progress, it.claimed) }, backup.map { RQuestRow(it.id, it.progress, it.claimed) }, caps)
            .map { QuestRow(it.id, it.progress, it.claimed) }

    private fun ROdCard.toCard() = OdCard(id, title, poster, status, genres)

    override fun odHasNext(html: String): Boolean = rustOdHasNext(html)

    override fun odCards(html: String, status: String): List<OdCard> = rustOdCards(html, status).map { it.toCard() }

    override fun odSearchCards(html: String): List<OdCard> = rustOdSearchCards(html).map { it.toCard() }

    override fun odDetail(html: String, slug: String): OdDetail =
        rustOdDetail(html, slug).let { OdDetail(it.title, it.synopsis, it.alternativeTitles, it.poster, it.kind, it.year, it.status, it.studio, it.genres) }

    override fun odEpisodeNumber(text: String): String? = rustOdEpisodeNumber(text)

    override fun odEpisodes(html: String, animeSlug: String): List<OdEpisode> =
        rustOdEpisodes(html, animeSlug).map { OdEpisode(it.id, it.number, it.title, it.releaseDate) }

    override fun odEpisodeTitle(html: String): String = rustOdEpisodeTitle(html)

    override fun odMirrors(html: String): List<OdMirror> = rustOdMirrors(html).map { OdMirror(it.label, it.id, it.index, it.quality) }

    override fun odActions(html: String): OdActions = rustOdActions(html).let { OdActions(it.nonceAction, it.embedAction) }

    override fun odJsonData(json: String): String? = rustOdJsonData(json)

    override fun odDecodeBase64(s: String): String? = rustOdDecodeBase64(s)

    override fun odIframeSrc(html: String): String? = rustOdIframeSrc(html)

    override fun odDesustreamVideo(html: String): String? = rustOdDesustreamVideo(html)

    override fun odDownloads(html: String): List<OdDownload> = rustOdDownloads(html).map { OdDownload(it.quality, it.href) }
}
