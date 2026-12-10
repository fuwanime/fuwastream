package com.fuwanime

import com.fuwanime.data.core.KotlinCore
import com.fuwanime.data.core.NativeCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeCoreTest {
    @Test fun missingBridgeClassIsUnavailable() = assertNull(NativeCore.load("com.fuwanime.data.core.NoSuchBridge"))

    @Test fun bridgeFallsBackToKotlinWhenRustIsNotLoaded() {
        // build.yml loads the host library, local and F-Droid runs do not; both outcomes must be self-consistent.
        assertEquals(NativeCore.available, NativeCore.bridge !== KotlinCore)
        assertEquals(if (NativeCore.available) "0.1.0" else "kotlin", NativeCore.bridge.version())
    }

    @Test fun hostLibraryLoadsWhenGradleProvidedIt() {
        // build.yml builds the host library and Gradle then sets jna.library.path: the Rust bridge must really load there.
        if (System.getProperty("jna.library.path") != null) assertTrue("RustCore did not load", NativeCore.available)
    }
}
