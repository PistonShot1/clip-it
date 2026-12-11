package co.quantyr.clipit.core

/** How long clips are kept before they're deleted. */
object Retention {
    const val DEFAULT_DAYS = 1
    const val MAX_DAYS = 3650
    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun clamp(days: Int): Int = days.coerceIn(1, MAX_DAYS)

    /** Clips copied before this time (Unix ms) are expired. */
    fun cutoff(now: Long, days: Int): Long = now - clamp(days) * DAY_MS
}
