package com.typefree.core.spi

import java.time.Clock

/**
 * Default UTC wall-clock provider for `:core-oss` and `:core-pro`.
 */
object DefaultSystemClockProvider : ClockProvider {
    override fun nowMs(): Long = Clock.systemUTC().millis()
}

/**
 * Shared singleton clock provider matching call sites (`SystemClockProvider.nowMs()`).
 */
object SystemClockProvider : ClockProvider {
    override fun nowMs(): Long = DefaultSystemClockProvider.nowMs()
}
