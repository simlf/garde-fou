package dev.xscrollguard.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class ScrollMeterTest {
    private val screen = 2_400

    private fun sample(
        dy: Int = ScrollSample.UNREPORTED,
        dx: Int = ScrollSample.UNREPORTED,
        from: Int = -1,
        to: Int = -1,
        key: String = "list",
        height: Int = 2_000,
    ) = ScrollSample(dx, dy, from, to, key, height, screen)

    @Test
    fun `pixel delta counts in screen heights`() {
        assertEquals(0.5, ScrollMeter().screens(sample(dy = 1_200)), 1e-9)
    }

    @Test
    fun `upward scrolling is free`() {
        assertEquals(0.0, ScrollMeter().screens(sample(dy = -1_200)), 1e-9)
    }

    @Test
    fun `small views do not count`() {
        assertEquals(0.0, ScrollMeter().screens(sample(dy = 1_200, height = 1_000)), 1e-9)
    }

    @Test
    fun `horizontal scrolling does not count`() {
        assertEquals(0.0, ScrollMeter().screens(sample(dx = 900, dy = 0)), 1e-9)
        assertEquals(0.0, ScrollMeter().screens(sample(dx = 900, dy = 100)), 1e-9)
    }

    @Test
    fun `one event is capped`() {
        assertEquals(3.0, ScrollMeter().screens(sample(dy = 100_000)), 1e-9)
    }

    @Test
    fun `index fallback divides items moved by items visible`() {
        val meter = ScrollMeter()
        assertEquals(0.0, meter.screens(sample(from = 10, to = 13)), 1e-9)
        assertEquals(0.5, meter.screens(sample(from = 12, to = 15)), 1e-9)
        assertEquals(1.0, meter.screens(sample(from = 16, to = 19)), 1e-9)
    }

    @Test
    fun `index fallback ignores a different list`() {
        val meter = ScrollMeter()
        meter.screens(sample(from = 10, to = 13, key = "a"))
        assertEquals(0.0, meter.screens(sample(from = 40, to = 43, key = "b")), 1e-9)
    }

    @Test
    fun `nothing reported counts nothing`() {
        assertEquals(0.0, ScrollMeter().screens(sample()), 1e-9)
    }

    @Test
    fun `unknown screen height counts nothing`() {
        assertEquals(0.0, ScrollMeter().screens(ScrollSample(0, 500, -1, -1, "l", 100, 0)), 1e-9)
    }
}
