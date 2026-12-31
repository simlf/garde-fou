package dev.xscrollguard.detect

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Intent: only watching reels uses the allowance. Instagram opens on a reel in Home, so that
 * feed counts from the first swipe (as Curbox does).
 */
class ReelGateTest {
    private val gate = ReelGate()
    private val home = Surfaces.byId("instagram.home_reels")!!
    private val pager = "androidx.viewpager.widget.ViewPager"

    @Test
    fun `an ordinary reel screen counts at once`() {
        assertTrue(gate.playing(Surfaces.byId("instagram.reels")))
    }

    @Test
    fun `the Home feed counts only after a vertical swipe`() {
        assertFalse(gate.playing(home))
        // The horizontal tab pager shares the class.
        gate.onScroll(pager, -1, 1)
        assertFalse(gate.playing(home))
        gate.onScroll(pager, 900, 1)
        assertTrue(gate.playing(home))
    }

    @Test
    fun `leaving the Home feed asks for a new swipe`() {
        gate.playing(home)
        gate.onScroll(pager, 900, 1)
        assertTrue(gate.playing(home))
        assertFalse(gate.playing(null))
        assertFalse(gate.playing(home))
    }

    @Test
    fun `a surface that is not a reel never counts`() {
        assertFalse(gate.playing(Surfaces.byId("x.for_you")))
    }
}
