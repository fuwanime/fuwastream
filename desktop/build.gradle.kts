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
    include("values/strings*.xml", "values-en/strings*.xml", "values-ms/strings*.xml", "values-zh-rCN/strings*.xml")
    include("font/plus_jakarta_sans_*.ttf")
  }
  into(layout.buildDirectory.dir("androidResources"))
}

compose.resources {
  packageOfResClass = "com.fuwanime.desktop.res"
  generateResClass = always
  customDirectory("main", syncAndroidResources.map { layout.buildDirectory.dir("androidResources").get() })
}

compose.desktop {
  application { mainClass = "com.fuwanime.desktop.MainKt" }
}

dependencies {
  implementation(project(":core"))
  implementation(compose.desktop.currentOs)
  implementation(compose.material3)
  implementation(compose.components.resources)
  implementation(libs.kotlinx.coroutines.swing)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
}

tasks.withType<Test>().configureEach {
  dependsOn(syncAndroidResources)
  systemProperty("java.awt.headless", "true")
  systemProperty("fuwa.screenshots", layout.buildDirectory.dir("screenshots").get().asFile.path)
}
