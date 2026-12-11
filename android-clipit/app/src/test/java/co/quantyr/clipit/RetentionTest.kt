package co.quantyr.clipit

import co.quantyr.clipit.core.Retention
import org.junit.Assert.assertEquals
import org.junit.Test

class RetentionTest {
    private val day = 24L * 60 * 60 * 1000

    @Test fun defaultIsOneDay() = assertEquals(1, Retention.DEFAULT_DAYS)

    @Test fun clampsToAtLeastOneDay() {
        assertEquals(1, Retention.clamp(0))
        assertEquals(1, Retention.clamp(-5))
        assertEquals(Retention.MAX_DAYS, Retention.clamp(100_000))
        assertEquals(14, Retention.clamp(14))
    }

    @Test fun cutoffIsDaysBeforeNow() {
        val now = 100 * day
        assertEquals(now - day, Retention.cutoff(now, 1))
        assertEquals(now - 30 * day, Retention.cutoff(now, 30))
        assertEquals(now - day, Retention.cutoff(now, 0))
    }
}
