package com.fuwanime.data.manga

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.net.InetAddress
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request

@JsonClass(generateAdapter = true)
data class DohResponse(@Json(name = "Status") val status: Int = -1, @Json(name = "Answer") val answer: List<DohAnswer> = emptyList())

@JsonClass(generateAdapter = true)
data class DohAnswer(@Json(name = "type") val type: Int = 0, @Json(name = "TTL") val ttl: Int = 0, @Json(name = "data") val data: String = "")

/** Manga hosts that Indonesian ISP DNS may block; they are resolved over HTTPS. [domains] come from the source registry. */
fun needsDoh(host: String, domains: Set<String>): Boolean = domains.any { host == it || host.endsWith(".$it") }

/** IPv4/IPv6 addresses (A = 1, AAAA = 28) from a DNS-over-HTTPS JSON answer; CNAME hops are skipped. */
fun dohAddresses(r: DohResponse): List<String> =
    if (r.status != 0) emptyList() else r.answer.filter { it.type == 1 || it.type == 28 }.map { it.data }

/** One-line revert if IPv6 misbehaves in the field. OkHttp 5 races IPv6 and IPv4 (Happy Eyeballs), so a dead AAAA no longer stalls a dial. */
const val DOH_INCLUDE_IPV6 = true

/** How long a lookup waits for AAAA once A has answered; a slow AAAA never holds A back longer. */
const val AAAA_GRACE_MS = 300L

/** Joins the A and AAAA answers, IPv4 first. A failed or empty family is ignored; null when neither answered. */
fun mergeDoh(a: DohResponse?, aaaa: DohResponse?): DohResponse? {
    val ok = listOfNotNull(a, aaaa).filter { it.status == 0 }
    return if (ok.isEmpty()) a ?: aaaa else DohResponse(0, ok.flatMap { it.answer })
}

/**
 * Indonesian ISP resolvers (Internet Positif) answer some manga hosts with a block page, so the app can't reach
 * the API or images. Those hosts are resolved over HTTPS at Google's resolver instead; every other host,
 * and any DoH failure, uses the system resolver.
 */
class MangaDns(
    /** Read per lookup: the registry is built after the HTTP client that uses this resolver. */
    private val domains: () -> Set<String>,
    private val fallback: Dns = Dns.SYSTEM,
    private val now: () -> Long = System::currentTimeMillis,
    private val includeIpv6: Boolean = DOH_INCLUDE_IPV6,
    private val query: (String, Int) -> DohResponse? = ::googleDoh,
) : Dns {
    private val cache = ConcurrentHashMap<String, Pair<Long, List<InetAddress>>>()

    override fun lookup(hostname: String): List<InetAddress> {
        if (!needsDoh(hostname, domains())) return fallback.lookup(hostname)
        cache[hostname]?.takeIf { now() < it.first }?.let { return it.second }
        val aaaaFuture = if (includeIpv6) CompletableFuture.supplyAsync({ runCatching { query(hostname, 28) }.getOrNull() }, aaaaPool) else null
        val a = runCatching { query(hostname, 1) }.getOrNull()
        // With a usable A answer, AAAA gets a short grace; without one, it gets its full query time.
        val wait = if (a?.status == 0 && a.answer.isNotEmpty()) AAAA_GRACE_MS else AAAA_FULL_WAIT_MS
        val aaaa = aaaaFuture?.let { f -> runCatching { f.get(wait, TimeUnit.MILLISECONDS) }.getOrNull() }
        val response = mergeDoh(a, aaaa)
        val ips = response?.let(::dohAddresses).orEmpty().mapNotNull { runCatching { InetAddress.getByName(it) }.getOrNull() }
        if (ips.isEmpty()) return fallback.lookup(hostname)
        val ttl = response!!.answer.filter { it.type == 1 || it.type == 28 }.minOf { it.ttl }.coerceIn(60, 3600)
        cache[hostname] = now() + ttl * 1000L to ips
        return ips
    }

    private companion object {
        const val AAAA_FULL_WAIT_MS = 10_000L
        // Own daemon pool, not the shared commonPool, so a burst of lookups never queues behind other work.
        val aaaaPool = Executors.newCachedThreadPool { r -> Thread(r, "doh-aaaa").apply { isDaemon = true } }
        // dns.google by IP, so the resolver itself never depends on the ISP's DNS.
        val GOOGLE = listOf("8.8.8.8", "8.8.4.4").map { InetAddress.getByName(it) }
        val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .dns(object : Dns {
                    override fun lookup(hostname: String) = if (hostname == "dns.google") GOOGLE else Dns.SYSTEM.lookup(hostname)
                })
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .build()
        }
        val adapter by lazy { Moshi.Builder().build().adapter(DohResponse::class.java) }

        fun googleDoh(host: String, type: Int): DohResponse? {
            val req = Request.Builder().url("https://dns.google/resolve?name=$host&type=$type").header("Accept", "application/dns-json").build()
            return client.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.string()?.let(adapter::fromJson) else null }
        }
    }
}
