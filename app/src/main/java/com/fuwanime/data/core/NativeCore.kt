package com.fuwanime.data.core

/**
 * Entry point to the Rust core. The Rust bridge lives in a source set that only exists when Rust is built
 * (see app/build.gradle.kts), so it is found by name; any failure (no class, no .so, bad ABI) falls back to Kotlin.
 */
object NativeCore {
    private const val RUST_BRIDGE = "com.fuwanime.data.core.RustCore"

    private val rust: CoreBridge? by lazy { load(RUST_BRIDGE) }

    val available: Boolean get() = rust != null

    /** The Rust bridge when it loaded, otherwise the Kotlin implementation. */
    val bridge: CoreBridge get() = rust ?: KotlinCore

    internal fun load(className: String): CoreBridge? = try {
        val bridge = Class.forName(className).getField("INSTANCE").get(null) as CoreBridge
        bridge.apply { version() } // forces the native library to load now, inside the try
    } catch (ignored: Throwable) {
        null
    }
}
