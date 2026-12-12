// Shared code for the Android app and the desktop app (Kotlin Multiplatform: Android + desktop JVM).
//   commonMain     pure Kotlin, no JVM libraries: ready for any future target.
//   jvmSharedMain  code on JVM libraries (OkHttp, Retrofit, Moshi), compiled into both targets.
plugins {
  alias(libs.plugins.kotlin.multiplatform)
  alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
  androidLibrary {
    namespace = "com.fuwanime.core"
    compileSdk = 37
    minSdk = 24
    compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 }
  }
  jvm("desktop") { compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 } }

  sourceSets {
    commonMain.dependencies { implementation(libs.kotlinx.coroutines.core) }
    // One folder in both JVM targets: a shared intermediate source set cannot see JVM-only libraries.
    val jvmShared = "src/jvmSharedMain/kotlin"
    androidMain { kotlin.srcDir(jvmShared) }
    getByName("desktopMain") { kotlin.srcDir(jvmShared) }
    getByName("desktopTest").dependencies {
      implementation(libs.junit)
      implementation(libs.kotlinx.coroutines.test)
    }
  }
}
