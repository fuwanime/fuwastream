package com.fuwanime.data.core

/** What the shared code needs to know about the app it runs in (Android reads it from BuildConfig). */
data class CoreConfig(
    val userAgent: String,
    val updateRepo: String,
    val debug: Boolean,
    val versionName: String,
    val versionCode: Int,
    val updaterEnabled: Boolean,
)

/** Set once at startup, before any shared code runs. */
object CoreConfigHolder {
    lateinit var config: CoreConfig
}
