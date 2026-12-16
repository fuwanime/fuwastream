// FuwaStream for Windows and Linux: Compose Multiplatform desktop on top of :core.
plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.jetbrains.compose)
}

java {
  sourceCompatibility = JavaVersion.VERSION_17
  targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 } }

// Android's res folder is the one place strings and fonts are edited; desktop reads a copy made at build time.
val syncAndroidResources by tasks.registering(Sync::class) {
  val res = rootProject.file("app/src/main/res")
  from(res) {
    // strings_desktop.xml holds the desktop-only texts; it sits with Android's files so each language has one home.
    include("values/strings*.xml", "values-en/strings*.xml", "values-ms/strings*.xml", "values-zh-rCN/strings*.xml")
    include("font/plus_jakarta_sans_*.ttf")
  }
  into(layout.buildDirectory.dir("androidResources"))
}

// One version for Android and desktop: the same env vars CI sets, else the values in app/build.gradle.kts.
val appGradle = rootProject.file("app/build.gradle.kts").readText()
val fuwaVersionName = System.getenv("VERSION_NAME") ?: Regex("""VERSION_NAME"\) \?: "([^"]+)"""").find(appGradle)!!.groupValues[1]
val fuwaVersionCode = System.getenv("VERSION_CODE") ?: Regex("""toIntOrNull\(\) \?: (\d+)""").find(appGradle)!!.groupValues[1]
val writeVersion by tasks.registering {
  val out = layout.buildDirectory.dir("generated/fuwaVersion")
  // A local copy: a task action must not reach back into the build script (configuration cache).
  val text = "name=$fuwaVersionName\ncode=$fuwaVersionCode\n"
  inputs.property("text", text)
  outputs.dir(out)
  doLast { out.get().file("fuwa-version.properties").asFile.writeText(text) }
}
sourceSets.main { resources.srcDir(writeVersion) }

compose.resources {
  packageOfResClass = "com.fuwanime.desktop.res"
  generateResClass = always
  customDirectory("main", syncAndroidResources.map { layout.buildDirectory.dir("androidResources").get() })
}

compose.desktop {
  application {
    mainClass = "com.fuwanime.desktop.MainKt"
    nativeDistributions {
      targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi, org.jetbrains.compose.desktop.application.dsl.TargetFormat.Deb)
      packageName = "fuwastream-desktop"
      // Installers want plain x.y.z; a CI suffix like "-ci.12" is dropped.
      packageVersion = fuwaVersionName.substringBefore('-')
      description = "FuwaStream"
      vendor = "FuwaStream"
      // The whole JDK runtime: a trimmed one silently loses TLS curves and HTTPS to the sources fails.
      includeAllModules = true
      // Windows carries its own libVLC here (the release workflow fills windows-x64/); Linux uses the system's.
      appResourcesRootDir.set(project.layout.projectDirectory.dir("appResources"))
      windows {
        menu = true
        shortcut = true
        menuGroup = "FuwaStream"
        iconFile.set(project.file("icons/fuwastream.ico"))
        // Fixed forever: Windows uses it to see a new installer as an upgrade of the old one.
        upgradeUuid = "8f3a6c1e-5b7d-4e2a-9c41-2d6f0b8a7e53"
      }
      linux {
        debMaintainer = "fuwanime@users.noreply.github.com"
        menuGroup = "AudioVideo"
        iconFile.set(project.file("icons/fuwastream.png"))
      }
    }
  }
}

dependencies {
  implementation(project(":core"))
  implementation(compose.desktop.currentOs)
  implementation(compose.material3)
  implementation(compose.components.resources)
  implementation(libs.kotlinx.coroutines.swing)
  implementation(libs.coil.compose)
  implementation(libs.vlcj)
  implementation(libs.coil.network.okhttp)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
}

tasks.withType<Test>().configureEach {
  dependsOn(syncAndroidResources)
  systemProperty("java.awt.headless", "true")
  // CI installs libVLC and sets this; elsewhere the native-player test skips itself.
  systemProperty("fuwa.vlc", System.getenv("FUWA_VLC") ?: "0")
  systemProperty("fuwa.screenshots", layout.buildDirectory.dir("screenshots").get().asFile.path)
}
