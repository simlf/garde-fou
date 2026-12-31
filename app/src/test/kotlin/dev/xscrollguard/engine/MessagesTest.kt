package dev.xscrollguard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MessagesTest {
    private val now = Now(1_000_000L, 600)

    @Test
    fun `budget card names the app and the minutes left, rounded up`() {
        val d = Decision.GoHome(X_PACKAGE, BlockReason.SCROLL_BUDGET_SPENT, now.epochMs + 14 * 60_000L + 1)
        assertEquals("X: scroll budget used. Back in 15 min.", Messages.card(d, now))
    }

    @Test
    fun `closed card names the next window`() {
        val d = Decision.GoHome(REDDIT_PACKAGE, BlockReason.OUTSIDE_WINDOW, nextWindowStartMinute = 19 * 60)
        assertEquals("Reddit is closed now. Opens at 19:00.", Messages.card(d, now))
    }

    @Test
    fun `surface card uses the surface label`() {
        val d = Decision.LeaveSurface(X_PACKAGE, "x.video_tab")
        assertEquals("X: video tab blocked", Messages.card(d, now) { "video tab" })
        assertNull(Messages.card(Decision.None, now))
    }

    @Test
    fun `status line shows progress or cooldown`() {
        val running = AppStatus(X_PACKAGE, 4.4, 20, 6 * 60_000L + 59_000L, 20, null)
        assertEquals("X 4/20 screens, 6/20 min", Messages.statusLine(running, now))
        val unlimited = running.copy(scrollBudgetScreens = 0, maxSessionMinutes = 0)
        assertEquals("X 4 screens, 6 min", Messages.statusLine(unlimited, now))
        val cooling = running.copy(cooldownUntilEpochMs = now.epochMs + 12 * 60_000L)
        assertEquals("X cooling down, 12 min left", Messages.statusLine(cooling, now))
    }
}
