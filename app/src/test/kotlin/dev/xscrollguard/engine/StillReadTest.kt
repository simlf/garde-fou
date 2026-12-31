package dev.xscrollguard.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Intent: scrolling text posts keeps Reddit open, while what stays out of place still closes it. */
class StillReadTest {
    private val read = StillRead(settleMs = 600)

    private fun StillRead.confirms(atMs: Long) = confirms(startMs = atMs, endMs = atMs)

    @Test
    fun `what stays out of place closes once the screen has stood still`() {
        assertFalse(read.confirms(1_000))
        assertFalse(read.confirms(1_500))
        assertTrue(read.confirms(1_600))
    }

    /** A movement ends during the first read; a flick starts as the second begins, its events still queued. */
    @Test
    fun `a scroll handled after a read forgets it`() {
        assertFalse(read.confirms(startMs = 488, endMs = 1_086))
        read.onScroll()
        assertFalse(read.confirms(startMs = 1_691, endMs = 1_700))
        assertTrue(read.confirms(startMs = 2_300, endMs = 2_310))
    }

    @Test
    fun `a read in place in between starts the wait again`() {
        assertFalse(read.confirms(1_000))
        read.clear()
        assertFalse(read.confirms(1_600))
    }

    /** Times of the Pixel 6a's log, mid-scroll: a 598 ms read, then the next 5 ms after it. */
    @Test
    fun `time spent reading is not time standing still`() {
        assertFalse(read.confirms(startMs = 488, endMs = 1_086))
        assertFalse(read.confirms(startMs = 1_091, endMs = 1_116))
        assertTrue(read.confirms(startMs = 1_690, endMs = 1_700))
    }

    @Test
    fun `a sighting long ago does not count`() {
        assertFalse(read.confirms(1_000))
        assertFalse(read.confirms(60_000))
    }
}
