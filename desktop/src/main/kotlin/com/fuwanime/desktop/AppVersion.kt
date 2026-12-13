package com.fuwanime.desktop

import java.util.Properties

/** The release this build belongs to (the same name and code as the Android app), written by Gradle. */
data class AppVersion(val name: String, val code: Int) {
    companion object {
        fun load(): AppVersion {
            val props = Properties()
            AppVersion::class.java.getResourceAsStream("/fuwa-version.properties")?.use(props::load)
            return AppVersion(props.getProperty("name", "0"), props.getProperty("code", "0").toIntOrNull() ?: 0)
        }
    }
}
