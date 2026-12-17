package com.typefree.core.spi

/**
 * Pure Kotlin wall-clock provider SPI so `:core-oss` and `:core-pro` avoid direct static
 * JVM wall-clock calls and remain deterministic in unit tests.
 */
fun interface ClockProvider {
    fun nowMs(): Long
}

/**
 * Platform-agnostic key-value store abstraction for cross-platform core services.
 */
interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}

/**
 * Platform-agnostic read-only clipboard snapshot provider (e.g. for snippet macro expansion).
 */
fun interface ClipboardTextProvider {
    fun readPlainText(): String?
}

/**
 * Platform-agnostic text commit executor abstraction.
 */
interface CommitExecutor {
    fun commitText(text: String): Boolean
}
