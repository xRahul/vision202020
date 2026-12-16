package `in`.rahulja.vision202020.domain.timer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeFormatterTest {

    @Test
    fun `formatTime formats minutes and seconds with leading zeros`() {
        assertEquals("00:00", TimeFormatter.format(0))
        assertEquals("00:05", TimeFormatter.format(5))
        assertEquals("01:30", TimeFormatter.format(90))
        assertEquals("20:00", TimeFormatter.format(1200))
        assertEquals("19:59", TimeFormatter.format(1199))
    }

    @Test
    fun `formatTime uses ASCII digits regardless of default locale`() {
        val result = TimeFormatter.format(1200)
        assertTrue(result.all { it.isDigit() || it == ':' })
        assertEquals("20:00", result)
    }

    @Test
    fun `formatTime handles single-digit seconds with leading zero`() {
        assertEquals("00:07", TimeFormatter.format(7))
    }

    @Test
    fun `formatTime handles exactly one hour`() {
        assertEquals("60:00", TimeFormatter.format(3600))
    }

    @Test
    fun `formatTime handles 99 minutes and 59 seconds`() {
        assertEquals("99:59", TimeFormatter.format(5999))
    }
}
