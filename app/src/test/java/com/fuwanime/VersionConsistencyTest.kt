package com.fuwanime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pure file parsing: a release bump that touches only one of gradle, the F-Droid recipe or the code formula fails here. */
class VersionConsistencyTest {
    private fun repoFile(path: String): File =
        generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, path) }.first { it.exists() }

    private val gradle = repoFile("app/build.gradle.kts").readText()
    private val recipe = repoFile("docs/fdroid/com.fuwanime.app.yml").readText()

    private val versionName = Regex("""getenv\("VERSION_NAME"\) \?: "([^"]+)"""").find(gradle)!!.groupValues[1]
    private val versionCode = Regex("""getenv\("VERSION_CODE"\)\?\.toIntOrNull\(\) \?: (\d+)""").find(gradle)!!.groupValues[1].toInt()

    @Test fun versionCodeFollowsScheme() {
        val (major, minor, patch) = versionName.split('.').map { it.toInt() }
        assertEquals(40_000_000 + major * 1_000_000 + minor * 1_000 + patch, versionCode)
    }

    @Test fun fdroidRecipeMatchesGradle() {
        fun field(key: String) = Regex("""(?m)^\s*(?:- )?$key: (\S+)""").findAll(recipe).map { it.groupValues[1] }.toList()
        assertEquals(listOf(versionName, versionName), field("versionName") + field("CurrentVersion"))
        assertEquals(listOf(versionCode.toString(), versionCode.toString()), field("versionCode") + field("CurrentVersionCode"))
        assertEquals(listOf("v$versionName"), field("commit"))
    }
}
