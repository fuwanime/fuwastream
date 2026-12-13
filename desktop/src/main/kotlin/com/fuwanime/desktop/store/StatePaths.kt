package com.fuwanime.desktop.store

import java.io.File

/** Where the app keeps its files: `~/.local/share/fuwastream` on Linux (or XDG_DATA_HOME), `%APPDATA%\FuwaStream` on Windows. */
fun appDataDir(
    os: String = System.getProperty("os.name").orEmpty(),
    env: Map<String, String> = System.getenv(),
    home: String = System.getProperty("user.home").orEmpty(),
): File =
    if (os.startsWith("Windows", ignoreCase = true)) {
        File(env["APPDATA"]?.takeIf { it.isNotBlank() } ?: "$home\\AppData\\Roaming", "FuwaStream")
    } else {
        File(env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "fuwastream")
    }
