package com.fuwanime.data.core

import uniffi.fuwa_core.coreVersion

/** The only file that touches the generated UniFFI bindings; compiled only when Rust is built. */
object RustCore : CoreBridge {
    override fun version(): String = coreVersion()
}
