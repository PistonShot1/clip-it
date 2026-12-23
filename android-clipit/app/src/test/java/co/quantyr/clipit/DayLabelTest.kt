package co.quantyr.clipit

import co.quantyr.clipit.ui.dayLabel
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class DayLabelTest {
    private val today = LocalDate.of(2026, 3, 1)

    @Test
    fun recentDaysAreNamed() {
        assertEquals("Today", dayLabel(today, today))
        assertEquals("Yesterday", dayLabel(LocalDate.of(2026, 2, 28), today))
    }

    @Test
    fun olderDaysShowTheDate() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals("Feb 27, 2026", dayLabel(LocalDate.of(2026, 2, 27), today))
        } finally {
            Locale.setDefault(saved)
        }
    }
}
