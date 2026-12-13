// Shared code for the Android app and the desktop app (Kotlin Multiplatform: Android + desktop JVM).
//   commonMain     pure Kotlin, no JVM libraries: ready for any future target.
//   jvmSharedMain  code on JVM libraries (OkHttp, Retrofit, Moshi), compiled into both targets.
plugins {
  alias(libs.plugins.kotlin.multiplatform)
  alias(libs.plugins.android.kotlin.multiplatform.library)
  alias(libs.plugins.ksp)
}

// Libraries the jvmSharedMain folder compiles against, added to both JVM targets.
fun org.jetbrains.kotlin.gradle.plugin.KotlinDependencyHandler.jvmSharedDeps() {
  api(libs.okhttp)
  api(libs.retrofit)
  api(libs.moshi.kotlin)
  implementation(libs.okhttp.logging)
  implementation(libs.retrofit.converter.moshi)
  implementation(libs.androidx.compose.runtime.annotation)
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
    androidMain {
      kotlin.srcDir(jvmShared)
      dependencies {
        jvmSharedDeps()
        // Android ships org.json in the platform; a second copy would clash.
        compileOnly(libs.org.json)
      }
    }
    getByName("desktopMain") {
      kotlin.srcDir(jvmShared)
      dependencies {
        jvmSharedDeps()
        // api: BackupTree hands JSONArray/JSONObject to the desktop app.
        api(libs.org.json)
      }
    }
    getByName("desktopTest").dependencies {
      implementation(libs.junit)
      implementation(libs.kotlinx.coroutines.test)
    }
  }
}

dependencies {
  add("kspAndroid", libs.moshi.kotlin.codegen)
  add("kspDesktop", libs.moshi.kotlin.codegen)
}
