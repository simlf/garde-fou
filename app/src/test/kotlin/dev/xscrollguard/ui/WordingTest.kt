package dev.xscrollguard.ui

import dev.xscrollguard.GuardSettings
import dev.xscrollguard.NsfwSettings
import dev.xscrollguard.engine.Closure
import dev.xscrollguard.engine.ClosureRule
import dev.xscrollguard.engine.DailyAllowance
import dev.xscrollguard.engine.DailyUsage
import dev.xscrollguard.engine.GuardedApps
import dev.xscrollguard.engine.Now
import dev.xscrollguard.engine.REDDIT_PACKAGE
import dev.xscrollguard.engine.ReelApps
import dev.xscrollguard.engine.TimeWindow
import dev.xscrollguard.engine.X_PACKAGE
import dev.xscrollguard.vision.BodyPart
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Intent: the redesign as approved. Home says where today stands; each row says what is set. */
class WordingTest {
    private val day = 20_816L

    /** 14:22 on that day. */
    private val now = Now(1_798_550_520_000L, 14 * 60 + 22)

    private val defaults = GuardSettings(
        policies = GuardedApps.defaults,
        cooldowns = emptyMap(),
        allowance = DailyAllowance(),
        reelPackages = ReelApps.all.mapTo(LinkedHashSet()) { it.packageName },
        nsfw = NsfwSettings(),
        closed = emptyMap(),
    )

    @Test
    fun `minutes left and used of allowed`() {
        val today = Today.of(DailyAllowance(10), DailyUsage(day, 4 * 60_000L + 30_000L), day)

        assertEquals(6, today.leftMinutes)
        assertEquals("4 of 10 min used", today.line)
    }

    @Test
    fun `a spent day, and yesterday's time does not count`() {
        val usage = DailyUsage(day, 11 * 60_000L)

        assertEquals("10 of 10 min used", Today.of(DailyAllowance(10), usage, day).line)
        assertEquals(10, Today.of(DailyAllowance(10), usage, day + 1).leftMinutes)
    }

    @Test
    fun `a raised number leaves today as it was`() {
        val raised = DailyAllowance(10).changedTo(20, day)

        assertEquals(10, Today.of(raised, DailyUsage(day), day).allowedMinutes)
    }

    @Test
    fun `closed apps say when they open and why`() {
        val evenings = GuardedApps.defaults.map {
            if (it.packageName == REDDIT_PACKAGE) it.copy(windows = listOf(TimeWindow(19 * 60, 19 * 60 + 30))) else it
        }
        val settings = defaults.copy(
            policies = evenings,
            closed = mapOf("com.android.chrome" to now.epochMs + 10 * 60_000L),
            cooldowns = mapOf(X_PACKAGE to now.epochMs + 30 * 60_000L, REDDIT_PACKAGE to now.epochMs - 1),
        )

        assertEquals(
            listOf(
                ClosedApp("Chrome", "14:32", "Adult content"),
                ClosedApp("X", "14:52", "Cooling down"),
                ClosedApp("Reddit", "19:00", "Outside allowed hours"),
            ),
            closedApps(settings, now) { "Chrome" },
        )
    }

    @Test
    fun `apps closed by the social budget are named once`() {
        val settings = defaults.copy(cooldowns = mapOf(X_PACKAGE to now.epochMs + 30 * 60_000L))

        assertEquals(emptyList<ClosedApp>(), closedApps(settings, now, alreadySaid = setOf(X_PACKAGE)) { it })
        assertEquals("Reddit, Instagram and X are closed until midnight", socialClosed(listOf("Reddit", "Instagram", "X")))
        assertEquals("Reddit is closed until midnight", socialClosed(listOf("Reddit")))
        assertEquals("Reddit, Instagram and 2 more", shortList(listOf("Reddit", "Instagram", "X", "Chrome")))
    }

    @Test
    fun `a waiting raise is said under the minutes`() {
        val raised = DailyAllowance(30).changedTo(45, day)

        assertEquals(
            "45 min from tomorrow. Today stays at 30.",
            minutesNote(raised.minutes, Today.of(raised, DailyUsage(day), day)),
        )
    }

    @Test
    fun `X and Reddit row`() {
        val (x, reddit) = GuardedApps.defaults

        assertEquals("20 screens or 20 min a session", limitsSummary(listOf(x, reddit)))
        assertEquals("X only: 20 screens or 20 min a session", limitsSummary(listOf(x, reddit.copy(enabled = false))))
        assertEquals("Different limits for X and Reddit", limitsSummary(listOf(x, reddit.copy(maxSessionMinutes = 5))))
        assertEquals("20 min, then closed for 30 min", sessionLine(x))
    }

    @Test
    fun `chosen apps by name, browsers counted`() {
        assertEquals("Reddit, X, Instagram and 2 browsers", appList(listOf("Reddit", "X", "Instagram"), 2))
    }

    @Test
    fun `an entry that is not a number in range is refused`() {
        val range = 0..DailyAllowance.MAX_MINUTES

        assertEquals(15, wholeNumber(" 15 ", range))
        assertNull(wholeNumber("1441", range))
        assertNull(wholeNumber("", range))
    }

    @Test
    fun `a closure says when, which app and what closed it`() {
        // Intent: the closure list lists time, app, rule, body part and score.
        val picture = Closure(
            now.epochMs, "com.android.chrome", ClosureRule.STRICT_BROWSER, BodyPart.FEMALE_BREAST_EXPOSED, 0.719f,
        )
        val paris = ZoneId.of("Europe/Paris")

        assertEquals(
            "29 Dec 14:22, Chrome" to "Strict in browsers: female breast exposed, 0.72",
            closureLines(picture, "Chrome", paris),
        )
        assertEquals(
            "29 Dec 14:22, Reddit" to "NSFW label",
            closureLines(Closure(now.epochMs, REDDIT_PACKAGE, ClosureRule.LABEL), "Reddit", paris),
        )
    }

    /** Intent: only Instagram keeps its messages ("for reddit and X that is not necessary"). */
    @Test
    fun `the screens promise open messages for Instagram alone`() {
        assertEquals("Social time is spent. Instagram messages stay open.", socialClosedReason(instagram = true))
        assertEquals("Social time is spent.", socialClosedReason(instagram = false))
        assertEquals(
            "Instagram's message screens do not count and stay open. Everything else in these apps counts." +
                " A reel also uses the reels limit.",
            socialCounts(instagram = true),
        )
        assertEquals(
            "Everything in these apps counts, messages too. A reel also uses the reels limit.",
            socialCounts(instagram = false),
        )
    }
}
