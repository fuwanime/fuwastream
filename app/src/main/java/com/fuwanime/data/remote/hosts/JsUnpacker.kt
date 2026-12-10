package com.fuwanime.data.remote.hosts

/** Dean Edwards P.A.C.K.E.R unpacker: undoes `eval(function(p,a,c,k,e,d){...}('payload',radix,count,'a|b'.split('|')...))`. */
object JsUnpacker {
    private val PACKED = Regex("""\}\('((?:[^'\\]|\\.)*)',\s*(\d+),\s*(\d+),\s*'((?:[^'\\]|\\.)*)'\.split\('\|'\)""")
    private val TOKEN = Regex("""\b\w+\b""")

    /** Returns the original script, or null when [script] holds no packed eval. */
    fun unpack(script: String): String? {
        val m = PACKED.find(script) ?: return null
        val radix = m.groupValues[2].toInt()
        if (radix !in 2..62) return null
        val payload = unescape(m.groupValues[1])
        val dict = unescape(m.groupValues[4]).split('|')
        return TOKEN.replace(payload) { t ->
            val i = decode(t.value, radix)
            if (i != null && i < dict.size && dict[i].isNotEmpty()) dict[i] else t.value
        }
    }

    private fun unescape(s: String) = s.replace("\\'", "'").replace("\\\\", "\\")

    /** Digits are 0-9, a-z, A-Z (values 0..61); null when [token] is not a number in [radix]. */
    private fun decode(token: String, radix: Int): Int? {
        var n = 0L
        for (c in token) {
            val d = when (c) {
                in '0'..'9' -> c - '0'
                in 'a'..'z' -> c - 'a' + 10
                in 'A'..'Z' -> c - 'A' + 36
                else -> return null
            }
            if (d >= radix) return null
            n = n * radix + d
            if (n > Int.MAX_VALUE) return null
        }
        return n.toInt()
    }
}
