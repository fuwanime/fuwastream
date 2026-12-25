package com.fuwanime.data

import com.fuwanime.data.remote.AnimeApiService
import com.fuwanime.data.remote.AnimekompiSource
import com.fuwanime.data.remote.AnoboySource
import com.fuwanime.data.remote.KuramanimeSource
import com.fuwanime.data.remote.OploverzSource
import com.fuwanime.data.remote.OtakudesuSource
import com.fuwanime.data.remote.RajadonghuaSource
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * Builds the anime catalogues and the repository the same way for every app.
 * [httpClient] serves the scraped sites, [apiHttpClient] the JSON API (the caller adds its disk cache), and
 * [cacheOnly] is the interceptor that makes the second API client answer from that cache only.
 * [base] gives a source's base URL (a remote override or [compiled]); [enabled] is the maintainer kill switch.
 */
class AnimeStack(
    httpClient: OkHttpClient,
    apiHttpClient: OkHttpClient,
    cacheOnly: Interceptor?,
    hideMature: suspend () -> Boolean,
    order: suspend () -> List<String>,
    base: (id: String, compiled: String) -> () -> String,
    enabled: (String) -> Boolean,
) {
    /** Animekompi's current base, also needed by [streamHeaders]. */
    val akBase: () -> String = base("ak", AnimekompiSource.BASE)

    val repository = AnimeRepository(
        AnimeApiService.create(apiHttpClient),
        AnimeApiService.create(if (cacheOnly != null) apiHttpClient.newBuilder().addInterceptor(cacheOnly).build() else apiHttpClient),
        kuramanime = KuramanimeSource(httpClient, mature = { !hideMature() }, base = base("kr", KuramanimeSource.BASE)),
        animekompi = AnimekompiSource(httpClient, mature = { !hideMature() }, base = akBase),
        rajadonghua = RajadonghuaSource(httpClient, mature = { !hideMature() }, base = base("rj", RajadonghuaSource.BASE)),
        otakudesu = OtakudesuSource(httpClient, base = base("od", OtakudesuSource.BASE)),
        oploverz = OploverzSource(httpClient, base = base("opl", OploverzSource.BASE)),
        anoboy = AnoboySource(httpClient, base = base("ab", AnoboySource.BASE)),
        enabled = enabled,
        mature = { !hideMature() },
        order = order,
        linkOpens = LinkCheck(httpClient, akBase)::opens,
    )
}
