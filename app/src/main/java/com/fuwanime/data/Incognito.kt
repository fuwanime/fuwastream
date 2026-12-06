package com.fuwanime.data

/** True while incognito is off. History, progress, XP and quest writes all go through this one rule. */
fun shouldRecord(incognito: Boolean): Boolean = !incognito

/** Read at write time (not captured at construction), so flipping the switch takes effect on the next save. */
typealias IncognitoGate = suspend () -> Boolean

val NeverIncognito: IncognitoGate = { false }
