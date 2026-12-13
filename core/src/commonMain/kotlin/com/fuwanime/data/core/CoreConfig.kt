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

/** Android replaces this at startup; the default keeps plain JVM tests and tools working. */
object CoreConfigHolder {
    var config = CoreConfig(
        userAgent = "",
        updateRepo = "fuwanime/fuwastream",
        debug = false,
        versionName = "0",
        versionCode = 0,
        updaterEnabled = true,
    )
}
