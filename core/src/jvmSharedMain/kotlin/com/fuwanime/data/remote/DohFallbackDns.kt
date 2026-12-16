package com.fuwanime.data.remote

import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * DNS resolver for Desktop/JVM that resolves [alwaysDohDomains] (e.g. `fuwanime.cyou`) over HTTPS
 * via `dns.google` (bootstrapped by IP 8.8.8.8 / 8.8.4.4) and automatically falls back to DoH
 * whenever the OS DNS resolver throws [UnknownHostException] (common on Indonesian ISP DNS).
 */
class DohFallbackDns(
    private val alwaysDohDomains: Set<String> = DEFAULT_DOH_DOMAINS,
    private val systemDns: Dns = Dns.SYSTEM,
    private val now: () -> Long = System::currentTimeMillis,
    private val dohLookup: (String, Int) -> DohResult? = ::queryGoogleDoh,
) : Dns {

    data class DohResult(val ips: List<String>, val ttlSeconds: Int)

    private val cache = ConcurrentHashMap<String, Pair<Long, List<InetAddress>>>()

    override fun lookup(hostname: String): List<InetAddress> {
        val host = hostname.lowercase()
        val forceDoh = alwaysDohDomains.any { host == it || host.endsWith(".$it") }
        if (forceDoh) {
            resolveOverDoh(host)?.let { return it }
            return systemDns.lookup(hostname)
        }
        return try {
            systemDns.lookup(hostname)
        } catch (e: UnknownHostException) {
            resolveOverDoh(host) ?: throw e
        }
    }

    private fun resolveOverDoh(hostname: String): List<InetAddress>? {
        cache[hostname]?.takeIf { now() < it.first }?.let { return it.second }
        val ipv4 = runCatching { dohLookup(hostname, TYPE_A) }.getOrNull()
        val result = if (ipv4 != null && ipv4.ips.isNotEmpty()) {
            ipv4
        } else {
            runCatching { dohLookup(hostname, TYPE_AAAA) }.getOrNull()
        } ?: return null
        val addresses = result.ips.mapNotNull { runCatching { InetAddress.getByName(it) }.getOrNull() }
        if (addresses.isEmpty()) return null
        val ttl = result.ttlSeconds.coerceIn(60, 3600)
        cache[hostname] = (now() + ttl * 1000L) to addresses
        return addresses
    }

    companion object {
        const val TYPE_A = 1
        const val TYPE_AAAA = 28
        val DEFAULT_DOH_DOMAINS: Set<String> = setOf("fuwanime.cyou")

        private val GOOGLE_IPS: List<InetAddress> by lazy {
            listOf("8.8.8.8", "8.8.4.4").map { InetAddress.getByName(it) }
        }

        private val dohClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .dns(object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> =
                        if (hostname == "dns.google") GOOGLE_IPS else Dns.SYSTEM.lookup(hostname)
                })
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .build()
        }

        internal fun parseDohJson(raw: String): DohResult? {
            val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            if (json.optInt("Status", -1) != 0) return null
            val answers = json.optJSONArray("Answer") ?: return null
            val ips = ArrayList<String>(answers.length())
            var minTtl = Int.MAX_VALUE
            for (i in 0 until answers.length()) {
                val item = answers.optJSONObject(i) ?: continue
                val type = item.optInt("type", 0)
                if (type != TYPE_A && type != TYPE_AAAA) continue
                val data = item.optString("data").trim()
                if (data.isNotEmpty()) {
                    ips.add(data)
                    val ttl = item.optInt("TTL", 300)
                    if (ttl in 1 until minTtl) minTtl = ttl
                }
            }
            if (ips.isEmpty()) return null
            return DohResult(ips = ips, ttlSeconds = if (minTtl == Int.MAX_VALUE) 300 else minTtl)
        }

        private fun queryGoogleDoh(hostname: String, type: Int): DohResult? {
            val req = Request.Builder()
                .url("https://dns.google/resolve?name=$hostname&type=$type")
                .header("Accept", "application/dns-json")
                .build()
            return dohClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()?.let(::parseDohJson)
            }
        }
    }
}

