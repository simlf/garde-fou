package dev.xscrollguard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleEngineTest {
    private val x = X_PACKAGE
    private val reddit = REDDIT_PACKAGE
    private val launcher = "com.google.android.apps.nexuslauncher"

    /** A clock starting at 10:00, advanced in seconds. */
    private var nowMs = 10 * 3_600_000L
    private fun now() = Now(nowMs, ((nowMs / 60_000L) % MINUTES_PER_DAY).toInt())
    private fun advance(seconds: Long) {
        nowMs += seconds * 1_000L
    }

    private fun xPolicy(
        budget: Int = 10,
        session: Int = 0,
        windows: List<TimeWindow> = emptyList(),
        cooldown: Int = 30,
        kickOut: Boolean = true,
        enabled: Boolean = true,
    ) = AppPolicy(x, "X", enabled, budget, session, windows, cooldown, kickOut)

    private fun engine(vararg policies: AppPolicy) =
        RuleEngine(policies.toList().ifEmpty { listOf(xPolicy()) })

    /** Scrolls [screens] one screen at a time, two seconds apart; returns the first non-None decision. */
    private fun RuleEngine.scroll(pkg: String, screens: Int): Decision {
        repeat(screens) {
            advance(2)
            val d = onScroll(pkg, 1.0, now())
            if (d != Decision.None) return d
        }
        return Decision.None
    }

    @Test
    fun `opening a guarded app inside its limits is allowed`() {
        val e = engine()
        assertEquals(Decision.None, e.onForeground(x, now()))
        assertEquals(x, e.foregroundPackage)
    }

    @Test
    fun `scrolling under budget is allowed and counted`() {
        val e = engine(xPolicy(budget = 10))
        e.onForeground(x, now())
        assertEquals(Decision.None, e.scroll(x, 9))
        assertEquals(9.0, e.status(x, now())!!.screensScrolled, 1e-9)
    }

    @Test
    fun `spending the scroll budget sends home and starts the cooldown`() {
        val e = engine(xPolicy(budget = 10, cooldown = 30))
        e.onForeground(x, now())
        val d = e.scroll(x, 10) as Decision.GoHome
        assertEquals(BlockReason.SCROLL_BUDGET_SPENT, d.reason)
        assertEquals(nowMs + 30 * 60_000L, d.untilEpochMs)
        assertEquals(mapOf(x to nowMs + 30 * 60_000L), e.cooldowns())
    }

    @Test
    fun `fractional scrolls add up to the budget`() {
        val e = engine(xPolicy(budget = 2))
        e.onForeground(x, now())
        repeat(3) { assertEquals(Decision.None, e.onScroll(x, 0.6, now().also { advance(2) })) }
        assertTrue(e.onScroll(x, 0.3, now()) is Decision.GoHome)
    }

    @Test
    fun `reopening during cooldown is blocked with the remaining time`() {
        val e = engine(xPolicy(budget = 5, cooldown = 30))
        e.onForeground(x, now())
        val spent = e.scroll(x, 5) as Decision.GoHome
        e.onForeground(launcher, now())
        advance(10 * 60)
        val d = e.onForeground(x, now()) as Decision.GoHome
        assertEquals(BlockReason.COOLDOWN, d.reason)
        assertEquals(spent.untilEpochMs, d.untilEpochMs)
    }

    @Test
    fun `after the cooldown a fresh session has a full budget`() {
        val e = engine(xPolicy(budget = 5, cooldown = 30))
        e.onForeground(x, now())
        e.scroll(x, 5)
        e.onForeground(launcher, now())
        advance(30 * 60 + 1)
        assertEquals(Decision.None, e.onForeground(x, now()))
        assertTrue(e.cooldowns().isEmpty())
        assertEquals(Decision.None, e.scroll(x, 4))
    }

    @Test
    fun `scrolls during cooldown are not counted`() {
        val e = engine(xPolicy(budget = 5, cooldown = 1))
        e.onForeground(x, now())
        e.scroll(x, 5)
        advance(5)
        assertTrue(e.onScroll(x, 1.0, now()) is Decision.GoHome)
        advance(61)
        e.onForeground(x, now())
        assertEquals(0.0, e.status(x, now())!!.screensScrolled, 1e-9)
    }

    @Test
    fun `zero cooldown sends home and resets the session at once`() {
        val e = engine(xPolicy(budget = 3, cooldown = 0))
        e.onForeground(x, now())
        val d = e.scroll(x, 3) as Decision.GoHome
        assertNull(d.untilEpochMs)
        assertTrue(e.cooldowns().isEmpty())
        advance(5)
        assertEquals(Decision.None, e.onForeground(x, now()))
        assertEquals(0.0, e.status(x, now())!!.screensScrolled, 1e-9)
    }

    @Test
    fun `zero budget means no scroll limit`() {
        val e = engine(xPolicy(budget = 0))
        e.onForeground(x, now())
        assertEquals(Decision.None, e.scroll(x, 500))
    }

    @Test
    fun `outside every window the app is closed and the next window is named`() {
        val e = engine(xPolicy(windows = listOf(TimeWindow(12 * 60, 12 * 60 + 20), TimeWindow(19 * 60, 19 * 60 + 30))))
        val d = e.onForeground(x, now()) as Decision.GoHome // 10:00
        assertEquals(BlockReason.OUTSIDE_WINDOW, d.reason)
        assertEquals(12 * 60, d.nextWindowStartMinute)
        assertTrue(e.cooldowns().isEmpty())
    }

    @Test
    fun `inside a window the app is allowed`() {
        val e = engine(xPolicy(windows = listOf(TimeWindow(9 * 60 + 30, 10 * 60 + 15))))
        assertEquals(Decision.None, e.onForeground(x, now()))
    }

    @Test
    fun `a window closing while the app is open sends home on the next tick`() {
        val e = engine(xPolicy(windows = listOf(TimeWindow(9 * 60, 10 * 60 + 1))))
        assertEquals(Decision.None, e.onForeground(x, now()))
        advance(55)
        assertEquals(Decision.None, e.onForeground(x, now()))
        advance(10)
        val d = e.onForeground(x, now()) as Decision.GoHome
        assertEquals(BlockReason.OUTSIDE_WINDOW, d.reason)
        assertEquals(9 * 60, d.nextWindowStartMinute)
    }

    @Test
    fun `session clock accrues foreground time and ends the session at its limit`() {
        val e = engine(xPolicy(budget = 0, session = 2, cooldown = 15))
        e.onForeground(x, now())
        repeat(23) {
            advance(5)
            assertEquals("tick $it", Decision.None, e.onForeground(x, now()))
        }
        advance(5) // 120 s of foreground time
        val d = e.onForeground(x, now()) as Decision.GoHome
        assertEquals(BlockReason.SESSION_TIME_SPENT, d.reason)
        assertEquals(nowMs + 15 * 60_000L, d.untilEpochMs)
    }

    @Test
    fun `time spent in other apps does not count`() {
        val e = engine(xPolicy(budget = 0, session = 5))
        e.onForeground(x, now())
        advance(5)
        e.onForeground(launcher, now())
        advance(5 * 60)
        e.onForeground(x, now())
        assertEquals(5_000L, e.status(x, now())!!.activeMs)
    }

    @Test
    fun `a long silence is not counted as foreground time`() {
        val e = engine(xPolicy(budget = 0, session = 5))
        e.onForeground(x, now())
        advance(3 * 60)
        assertEquals(Decision.None, e.onForeground(x, now()))
        assertEquals(0L, e.status(x, now())!!.activeMs)
    }

    @Test
    fun `screen off stops the clock`() {
        val e = engine(xPolicy(budget = 0, session = 5))
        e.onForeground(x, now())
        advance(5)
        e.onForeground(null, now())
        assertNull(e.foregroundPackage)
        advance(10)
        e.onForeground(x, now())
        assertEquals(5_000L, e.status(x, now())!!.activeMs)
    }

    @Test
    fun `leaving for longer than the session gap starts a fresh budget`() {
        val e = engine(xPolicy(budget = 10))
        e.onForeground(x, now())
        e.scroll(x, 6)
        e.onForeground(launcher, now())
        advance(11 * 60)
        e.onForeground(x, now())
        assertEquals(0.0, e.status(x, now())!!.screensScrolled, 1e-9)
    }

    @Test
    fun `a short break keeps the session budget`() {
        val e = engine(xPolicy(budget = 10))
        e.onForeground(x, now())
        e.scroll(x, 6)
        e.onForeground(launcher, now())
        advance(2 * 60)
        e.onForeground(x, now())
        assertEquals(6.0, e.status(x, now())!!.screensScrolled, 1e-9)
        assertTrue(e.scroll(x, 4) is Decision.GoHome)
    }

    @Test
    fun `apps have independent sessions`() {
        val e = engine(xPolicy(budget = 3), AppPolicy(reddit, "Reddit", scrollBudgetScreens = 3, maxSessionMinutes = 0))
        e.onForeground(x, now())
        assertTrue(e.scroll(x, 3) is Decision.GoHome)
        advance(5)
        assertEquals(Decision.None, e.onForeground(reddit, now()))
        assertEquals(Decision.None, e.scroll(reddit, 2))
    }

    @Test
    fun `disabled and unknown apps are ignored`() {
        val e = engine(xPolicy(budget = 1, enabled = false))
        assertEquals(Decision.None, e.onForeground(x, now()))
        assertEquals(Decision.None, e.scroll(x, 5))
        assertEquals(Decision.None, e.onForeground(launcher, now()))
        assertTrue(e.guardedPackages.isEmpty())
        assertNull(e.foregroundPackage)
    }

    @Test
    fun `a detected surface is left when kick-out is on`() {
        val e = engine(xPolicy(kickOut = true))
        assertEquals(Decision.LeaveSurface(x, "x.video_tab"), e.onSurface(x, "x.video_tab", now()))
    }

    @Test
    fun `a detected surface is tolerated when kick-out is off`() {
        val e = engine(xPolicy(kickOut = false))
        assertEquals(Decision.None, e.onSurface(x, "x.video_tab", now()))
    }

    @Test
    fun `a surface seen during cooldown sends home rather than back`() {
        val e = engine(xPolicy(budget = 1))
        e.onForeground(x, now())
        e.scroll(x, 1)
        advance(5)
        val d = e.onSurface(x, "x.for_you", now()) as Decision.GoHome
        assertEquals(BlockReason.COOLDOWN, d.reason)
    }

    @Test
    fun `actions are rate limited so one breach fires once`() {
        val e = engine(xPolicy(budget = 1))
        e.onForeground(x, now())
        assertTrue(e.scroll(x, 1) is Decision.GoHome)
        advance(1)
        assertEquals(Decision.None, e.onForeground(x, now()))
        advance(1)
        assertTrue(e.onForeground(x, now()) is Decision.GoHome)
    }

    @Test
    fun `surface kicks are rate limited too`() {
        val e = engine()
        assertTrue(e.onSurface(x, "x.for_you", now()) is Decision.LeaveSurface)
        assertEquals(Decision.None, e.onSurface(x, "x.for_you", now()))
        advance(2)
        assertTrue(e.onSurface(x, "x.for_you", now()) is Decision.LeaveSurface)
    }

    @Test
    fun `a restored cooldown blocks until it expires`() {
        val e = engine()
        e.restoreCooldown(x, nowMs + 60_000L)
        assertEquals(BlockReason.COOLDOWN, (e.onForeground(x, now()) as Decision.GoHome).reason)
        advance(61)
        assertEquals(Decision.None, e.onForeground(x, now()))
    }

    @Test
    fun `tightening the budget applies to the running session`() {
        val e = engine(xPolicy(budget = 20))
        e.onForeground(x, now())
        e.scroll(x, 8)
        e.updatePolicies(listOf(xPolicy(budget = 5)))
        advance(2)
        assertTrue(e.onForeground(x, now()) is Decision.GoHome)
    }

    @Test
    fun `disabling the foreground app clears it`() {
        val e = engine()
        e.onForeground(x, now())
        e.updatePolicies(listOf(xPolicy(enabled = false)))
        assertNull(e.foregroundPackage)
    }

    @Test
    fun `status reports session progress and cooldown`() {
        val e = engine(xPolicy(budget = 4, session = 10, cooldown = 20))
        e.onForeground(x, now())
        e.scroll(x, 2)
        val s = e.status(x, now())!!
        assertEquals(2.0, s.screensScrolled, 1e-9)
        assertEquals(4_000L, s.activeMs)
        assertNull(s.cooldownUntilEpochMs)
        e.scroll(x, 2)
        assertEquals(nowMs + 20 * 60_000L, e.status(x, now())!!.cooldownUntilEpochMs)
        assertNull(e.status("com.example", now()))
    }
}
