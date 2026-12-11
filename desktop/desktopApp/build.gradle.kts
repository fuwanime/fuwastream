plugins {
    kotlin("jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("uk.co.caprica:vlcj:4.12.1")
}

compose.desktop {
    application {
        mainClass = "com.fuwanime.desktop.MainKt"
    }
}

// The local spike uses a locally-extracted VLC runtime, so the system does not need a root install.
val vlcRoot = file(System.getenv("FUWA_VLC_ROOT") ?: "${System.getProperty("user.home")}/.local/share/fuwastream/vlc")
val vlcLib = vlcRoot.resolve("lib/x86_64-linux-gnu")
val vlcPlugins = vlcLib.resolve("vlc/plugins")
if (vlcLib.exists()) {
    tasks.withType<JavaExec>().configureEach {
        environment("LD_LIBRARY_PATH", listOf(vlcLib.absolutePath, System.getenv("LD_LIBRARY_PATH").orEmpty()).filter { it.isNotBlank() }.joinToString(":"))
        environment("VLC_PLUGIN_PATH", vlcPlugins.absolutePath)
        environment("JDK_JAVA_OPTIONS", "-Djna.library.path=${vlcLib.absolutePath}")
        jvmArgs("-Djna.library.path=${vlcLib.absolutePath}")
    }
}

tasks.register<JavaExec>("vlcProbe") {
    group = "verification"
    description = "Loads the local VLC runtime through VLCJ."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.fuwanime.desktop.VlcProbeKt")
}
