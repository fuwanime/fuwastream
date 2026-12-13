package com.fuwanime.data.nobar

import java.security.SecureRandom
import java.util.Random

/** Six characters from an alphabet without look-alikes (no 0/O, 1/I/L). */
object RoomCode {
    const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    const val LENGTH = 6
    private val secure = SecureRandom()

    fun generate(random: Random = secure): String = String(CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })

    fun isValid(code: String) = code.length == LENGTH && code.all { it in ALPHABET }

    /** Trims and uppercases user input; null when it is not a valid code. */
    fun normalize(input: String): String? = input.trim().uppercase().takeIf(::isValid)
}
