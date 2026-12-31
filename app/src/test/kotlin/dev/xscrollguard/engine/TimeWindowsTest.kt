package dev.xscrollguard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeWindowsTest {
    private fun ok(text: String) = (TimeWindows.parse(text) as TimeWindows.Parsed.Ok).windows

    @Test
    fun `parses a comma separated list`() {
        assertEquals(
            listOf(TimeWindow(720, 740), TimeWindow(1140, 1170)),
            ok("12:00-12:20, 19:00-19:30"),
        )
    }

    @Test
    fun `empty text means no windows`() {
        assertEquals(emptyList<TimeWindow>(), ok("  "))
    }

    @Test
    fun `accepts single digit hours, spaces and 24 00`() {
        assertEquals(listOf(TimeWindow(7 * 60 + 5, 8 * 60), TimeWindow(22 * 60, MINUTES_PER_DAY)), ok("7:05 - 8:00;22:00-24:00"))
    }

    @Test
    fun `rejects malformed ranges`() {
        for (bad in listOf("12-13", "25:00-26:00", "12:60-13:00", "12:00-12:00", "noon-1pm", "24:00-01:00")) {
            assertTrue(bad, TimeWindows.parse(bad) is TimeWindows.Parsed.Error)
        }
    }

    @Test
    fun `format round-trips`() {
        val windows = ok("12:00-12:20, 23:30-00:30")
        assertEquals("12:00-12:20, 23:30-00:30", TimeWindows.format(windows))
        assertEquals(windows, ok(TimeWindows.format(windows)))
    }

    @Test
    fun `contains is start inclusive and end exclusive`() {
        val w = TimeWindow(720, 740)
        assertTrue(w.contains(720))
        assertTrue(w.contains(739))
        assertFalse(w.contains(740))
        assertFalse(w.contains(719))
    }

    @Test
    fun `a window can wrap past midnight`() {
        val w = TimeWindow(23 * 60, 60)
        assertTrue(w.contains(23 * 60 + 30))
        assertTrue(w.contains(0))
        assertTrue(w.contains(59))
        assertFalse(w.contains(60))
        assertFalse(w.contains(12 * 60))
    }

    @Test
    fun `next start wraps to tomorrow`() {
        val windows = listOf(TimeWindow(720, 740), TimeWindow(1140, 1170))
        assertEquals(720, TimeWindows.nextStart(windows, 600))
        assertEquals(1140, TimeWindows.nextStart(windows, 800))
        assertEquals(720, TimeWindows.nextStart(windows, 1200))
        assertNull(TimeWindows.nextStart(emptyList(), 600))
    }
}
