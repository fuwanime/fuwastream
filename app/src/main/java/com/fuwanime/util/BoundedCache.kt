package com.fuwanime.util

/** Thread-safe LRU map: reads refresh recency, the least recently used entry goes past [max]. */
class BoundedCache<K : Any, V : Any>(private val max: Int) {
    private val map = object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>) = size > max
    }
    @Synchronized operator fun get(k: K): V? = map[k]
    @Synchronized operator fun set(k: K, v: V) { map[k] = v }
    @Synchronized fun remove(k: K) { map.remove(k) }
}
