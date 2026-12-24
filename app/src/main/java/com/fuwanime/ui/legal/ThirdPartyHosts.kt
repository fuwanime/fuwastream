package com.fuwanime.ui.legal

import android.content.res.Resources
import androidx.annotation.StringRes
import com.fuwanime.R

/** Support page opened from the top bar and the Settings donation card. */
const val TRAKTEER_URL = "https://trakteer.id/fuwanime/"

/** One purpose-labelled group of domains the app contacts. */
class HostGroup(@StringRes val label: Int, val domains: List<String>)

/**
 * Every domain the code contacts, in the order the privacy policy lists them.
 * ThirdPartyHostsTest fails when code names a host not covered here and when docs/legal/privacy.md omits one.
 * A host is covered when it equals a domain or ends with ".$domain".
 */
val THIRD_PARTY_HOSTS: List<HostGroup> = listOf(
    HostGroup(R.string.legal_hosts_anime, listOf("animein.net", "kuramanime.ing", "animekompi.sbs", "rajadonghua.com", "pixeldrain.com", "filedon.co", "krakenfiles.com", "blogger.com", "otakudesu.blog", "otakudesu.show", "desustream.net", "desustream.com", "odcloud.net", "odvidhide.com", "archive.org", "oploverz.mov", "oploverz.xin", "backapi.oploverz.ac", "vikingfile.com", "anoboy.id")),
    HostGroup(
        R.string.legal_hosts_manga,
        listOf(
            "shinigami.io", "shngm.io", "shngm.id", "shinigami.gg", "komiku.org", "komiku.to", "rawkuma.net", "webtoons.com",
            "mangagoku.com", "katamanga.com", "kakamanga.com", "nelomanga.com", "2xstorage.com", "mangapark.cc", "ranahnovel.com",
        ),
    ),
    HostGroup(R.string.legal_hosts_metadata, listOf("anilist.co", "aniskip.com")),
    HostGroup(R.string.legal_hosts_dns, listOf("dns.google")),
    HostGroup(R.string.legal_hosts_translation, listOf("clients5.google.com", "translate.googleapis.com")),
    HostGroup(R.string.legal_hosts_update, listOf("github.com", "githubusercontent.com")),
    HostGroup(
        R.string.legal_hosts_trailer,
        listOf("youtube.com", "youtube-nocookie.com", "google.com", "gstatic.com", "googlevideo.com", "ytimg.com", "dailymotion.com", "dmcdn.net", "youtu.be"),
    ),
    HostGroup(R.string.legal_hosts_images, listOf("pstatic.net", "rawkuma.com")),
    HostGroup(R.string.legal_hosts_account, listOf("fuwanime.cyou")),
)

fun coversHost(host: String): Boolean = THIRD_PARTY_HOSTS.any { g -> g.domains.any { host == it || host.endsWith(".$it") } }

/** One bullet line per group, single newlines only so the "\n\n" section count of the policy stays the same. */
fun hostLines(res: Resources): String =
    THIRD_PARTY_HOSTS.joinToString("\n") { "• ${res.getString(it.label)}: ${it.domains.joinToString(", ")}" }
