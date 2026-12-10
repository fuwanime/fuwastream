package com.fuwanime.data.core

/** Logic that has a Rust implementation. [KotlinCore] is always available and is the reference behaviour. */
interface CoreBridge {
    /** Which implementation answers: "kotlin", or the Rust crate version. */
    fun version(): String
}

object KotlinCore : CoreBridge {
    override fun version(): String = "kotlin"
}
