package dev.xscrollguard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Intent, in the user's words: "aujourd'hui je peux voir 10 minutes de reels en entier". One
 * allowance for all apps, per local day, kept across restarts; raised from tomorrow, lowered now.
 */
class ReelsClockTest {
    private val today = 20_815L
    private var nowMs = 1_000_000L
    private var day = today
    private var allowance = DailyAllowance()
    private var clock = DailyClock()

    /** Reports [reel] once a second for [seconds], as the service does; true if it ever blocks. */
    private fun watch(seconds: Int, reel: Boolean = true): Boolean {
        var blocked = clock.observe(reel, nowMs, day, allowance)
        repeat(seconds) {
            nowMs += 1_000L
            blocked = clock.observe(reel, nowMs, day, allowance) || blocked
        }
        return blocked
    }

    /** Something that is not a reel takes over, or the screen goes off. */
    private fun leave() {
        clock.observe(false, nowMs, day, allowance)
    }

    private fun usedSeconds() = clock.usage.usedMs / 1_000L

    @Test
    fun `reels play until ten minutes are used, then are blocked`() {
        assertFalse(watch(599))
        assertTrue(watch(1))
    }

    @Test
    fun `reels in different apps share one total`() {
        watch(240)
        leave()
        nowMs += 3_600_000L
        assertFalse(watch(300))
        leave()
        assertTrue(watch(60))
    }

    @Test
    fun `time away from a reel is not counted`() {
        watch(60)
        leave()
        watch(300, reel = false)
        assertEquals(60L, usedSeconds())
    }

    @Test
    fun `screen off stops the clock`() {
        watch(60)
        leave()
        nowMs += 10_000L
        watch(5)
        assertEquals(65L, usedSeconds())
    }

    @Test
    fun `a long silence is not counted`() {
        watch(60)
        nowMs += 3_600_000L
        watch(0)
        assertEquals(60L, usedSeconds())
    }

    @Test
    fun `midnight gives a fresh allowance, even while a reel is playing`() {
        assertTrue(watch(600))
        day = today + 1
        assertFalse(watch(0))
        assertEquals(0L, usedSeconds())
        watch(30)
        assertEquals(30L, usedSeconds())
    }

    @Test
    fun `a restart or reboot keeps today's used time`() {
        watch(420)
        clock = DailyClock(saved = clock.usage)
        nowMs += 120_000L
        assertFalse(watch(179))
        assertTrue(watch(1))
    }

    @Test
    fun `a reboot after midnight starts from zero`() {
        watch(420)
        clock = DailyClock(saved = clock.usage)
        day = today + 1
        watch(10)
        assertEquals(10L, usedSeconds())
    }

    @Test
    fun `once spent, a reel is blocked again each time it is reopened`() {
        assertTrue(watch(600))
        leave()
        nowMs += 2_000L
        assertTrue(watch(0))
    }

    @Test
    fun `one BACK is not repeated within a second and a half`() {
        assertTrue(watch(600))
        nowMs += 1_000L
        assertFalse(clock.observe(true, nowMs, day, allowance))
        nowMs += 1_000L
        assertTrue(clock.observe(true, nowMs, day, allowance))
    }

    @Test
    fun `an allowance of zero blocks every reel`() {
        allowance = DailyAllowance().changedTo(0, today)
        assertTrue(watch(0))
    }

    @Test
    fun `raising the allowance waits for tomorrow`() {
        watch(600)
        allowance = allowance.changedTo(30, today)
        assertEquals(10, allowance.inForce(today))
        leave()
        nowMs += 5_000L
        assertTrue(watch(0))
        assertEquals(30, allowance.inForce(today + 1))
    }

    @Test
    fun `lowering the allowance applies at once`() {
        watch(300)
        allowance = allowance.changedTo(5, today)
        nowMs += 1_000L
        assertTrue(watch(0))
    }

    @Test
    fun `lowering then raising again on the same day keeps the lower number until tomorrow`() {
        val changed = DailyAllowance().changedTo(5, today).changedTo(10, today)
        assertEquals(5, changed.inForce(today))
        assertEquals(10, changed.inForce(today + 1))
    }

    @Test
    fun `saving again after a raise does not bring it forward`() {
        val changed = DailyAllowance().changedTo(30, today).changedTo(30, today)
        assertEquals(10, changed.inForce(today))
    }

    @Test
    fun `a raise can be cancelled by lowering below today's number`() {
        val changed = DailyAllowance().changedTo(30, today).changedTo(8, today)
        assertEquals(8, changed.inForce(today))
        assertEquals(8, changed.inForce(today + 1))
    }

    @Test
    fun `the notification shows whole minutes used, never more than the allowance`() {
        assertEquals("Reels 3/10 min", Messages.reelsStatusLine(DailyUsage(today, 239_999L), 10))
        assertEquals("Reels 5/5 min", Messages.reelsStatusLine(DailyUsage(today, 420_000L), 5))
    }
}
