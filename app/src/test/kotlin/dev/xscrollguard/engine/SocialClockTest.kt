package dev.xscrollguard.engine

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Intent, in the user's words: "autoriser une demi-heure par jour sur Reddit, Instagram, X, mais une
 * demi-heure en tout". The rules around it are those of the plan the user approved.
 */
class SocialClockTest {
    private val instagram = "com.instagram.android"
    private val youtube = "com.google.android.youtube"

    private val today = 20_815L
    private var day = today
    private var nowMs = 1_000_000L
    private var apps = SocialChoice()
    private var budget = SocialSettings().allowance
    private var reelsAllowance = DailyAllowance()
    private var clocks = Clocks(DailyClock(), DailyClock())

    private fun look(app: String?, reel: Boolean) =
        clocks.observe(reel, app in apps.countedOn(day), nowMs, day, reelsAllowance, budget)

    /** [app] in front for [seconds], looked at once a second as the service does; what was asked. */
    private fun use(app: String, seconds: Int, reel: Boolean = false): List<Verdict> {
        val asked = mutableListOf(look(app, reel))
        repeat(seconds) {
            nowMs += 1_000L
            asked += look(app, reel)
        }
        return asked.filter { it != Verdict.None }
    }

    /** The app is left, or the screen goes off. */
    private fun leave() {
        look(null, false)
        nowMs += 2_000L
    }

    private fun socialSeconds() = clocks.social.usage.usedMs / 1_000L

    private fun reelSeconds() = clocks.reels.usage.usedMs / 1_000L

    private fun List<Verdict>.spent() = any { it is Verdict.SocialSpent }

    @Test
    fun `half an hour in all, however it is split between the picked apps`() {
        assertEquals(false, use(REDDIT_PACKAGE, 6 * 60).spent())
        leave()
        assertEquals(false, use(instagram, 9 * 60).spent())
        leave()
        assertEquals(false, use(X_PACKAGE, 15 * 60 - 1).spent())
        assertEquals(listOf(Verdict.SocialSpent(whileUsing = true)), use(X_PACKAGE, 1).filterIsInstance<Verdict.SocialSpent>().take(1))
    }

    @Test
    fun `once spent, every picked app is closed on opening and the others stay open`() {
        use(REDDIT_PACKAGE, 30 * 60)
        leave()

        assertEquals(listOf(Verdict.SocialSpent(whileUsing = false)), use(instagram, 0))
        leave()
        assertEquals(emptyList<Verdict>(), use(youtube, 60))
    }

    /**
     * Seen on the phone: X, still drawn while it closed, was read again on For You, and the card then
     * said "X: For You blocked" instead of why it had closed.
     */
    @Test
    fun `an app still drawn while it closes is left to the social card alone`() {
        use(REDDIT_PACKAGE, 30 * 60)
        leave()

        assertEquals(Verdict.SocialSpent(whileUsing = false), look(X_PACKAGE, reel = false))
        look(null, false)
        nowMs += 600L
        assertEquals(Verdict.SocialClosing, look(X_PACKAGE, reel = false))
        nowMs += 1_000L
        assertEquals("not gone after 1.5 s, asked again", Verdict.SocialSpent(whileUsing = true), look(X_PACKAGE, reel = false))
    }

    @Test
    fun `a reel read while its app closes does not bring the reels card`() {
        use(youtube, 10 * 60, reel = true)
        leave()
        use(REDDIT_PACKAGE, 30 * 60)
        leave()

        look(instagram, reel = false)
        nowMs += 600L
        assertEquals(Verdict.SocialClosing, look(instagram, reel = true))
    }

    @Test
    fun `an app that is not picked does not use the budget`() {
        use(youtube, 600)

        assertEquals(0L, socialSeconds())
    }

    @Test
    fun `a gap over fifteen seconds is not counted`() {
        use(REDDIT_PACKAGE, 60)
        nowMs += 16_000L
        use(REDDIT_PACKAGE, 0)

        assertEquals(60L, socialSeconds())
    }

    @Test
    fun `local midnight gives the budget back, with the app still in front`() {
        use(REDDIT_PACKAGE, 30 * 60)
        day = today + 1

        assertEquals(false, use(REDDIT_PACKAGE, 30).spent())
        assertEquals(30L, socialSeconds())
    }

    @Test
    fun `a restart keeps today's time and does not repeat the heads-up`() {
        use(REDDIT_PACKAGE, 26 * 60)
        clocks = Clocks(DailyClock(clocks.reels.usage), DailyClock(clocks.social.usage), clocks.warnedOnDay)
        nowMs += 120_000L

        assertEquals(emptyList<Verdict>(), use(REDDIT_PACKAGE, 4 * 60 - 1))
        assertEquals(true, use(REDDIT_PACKAGE, 1).spent())
    }

    @Test
    fun `more minutes start tomorrow, fewer apply at once`() {
        use(REDDIT_PACKAGE, 30 * 60)
        leave()
        budget = budget.changedTo(45, today)
        assertEquals(true, use(REDDIT_PACKAGE, 0).spent())
        day = today + 1
        leave()
        assertEquals(false, use(REDDIT_PACKAGE, 31 * 60).spent())

        budget = budget.changedTo(10, day)
        leave()
        assertEquals(true, use(REDDIT_PACKAGE, 0).spent())
    }

    @Test
    fun `a removed app is counted and closed until midnight, then left alone`() {
        use(REDDIT_PACKAGE, 30 * 60)
        leave()
        apps = apps.changed(instagram, false, today)

        assertEquals(setOf(REDDIT_PACKAGE, X_PACKAGE), apps.picked)
        assertEquals(true, use(instagram, 0).spent())
        day = today + 1
        leave()
        use(instagram, 60)
        assertEquals(0L, socialSeconds())
    }

    @Test
    fun `an added app counts at once, and ticking a removed one again forgets the removal`() {
        apps = apps.changed(youtube, true, today)
        use(youtube, 60)
        assertEquals(60L, socialSeconds())

        apps = apps.changed(X_PACKAGE, false, today).changed(X_PACKAGE, true, today)
        assertEquals(emptyMap<String, Long>(), apps.removedOnDay)
    }

    @Test
    fun `unticking an app that was not ticked does not start counting it`() {
        apps = apps.changed(youtube, false, today)

        assertEquals(setOf(REDDIT_PACKAGE, instagram, X_PACKAGE), apps.countedOn(today))
    }

    @Test
    fun `no app picked turns the budget off`() {
        apps = SocialChoice(SocialApps.defaults.associateWith { false })

        assertEquals(emptyList<Verdict>(), use(REDDIT_PACKAGE, 31 * 60))
    }

    @Test
    fun `a budget of zero closes the picked apps all day`() {
        budget = budget.changedTo(0, today)

        assertEquals(true, use(REDDIT_PACKAGE, 0).spent())
    }

    @Test
    fun `a reel in a picked app runs both clocks, in another app only the reels one`() {
        use(instagram, 120, reel = true)
        leave()
        use(youtube, 60, reel = true)

        assertEquals(120L, socialSeconds())
        assertEquals(180L, reelSeconds())
    }

    @Test
    fun `spent reels close only reels, a spent budget closes the app first`() {
        assertEquals(Verdict.ReelsSpent, use(instagram, 10 * 60, reel = true).last())
        leave()
        assertEquals(emptyList<Verdict>(), use(instagram, 60))

        budget = budget.changedTo(11, today)
        leave()
        assertEquals(listOf(Verdict.SocialSpent(whileUsing = false)), use(instagram, 0, reel = true))
    }

    @Test
    fun `one heads-up when five minutes are left`() {
        assertEquals(emptyList<Verdict>(), use(REDDIT_PACKAGE, 25 * 60 - 1))
        assertEquals(listOf(Verdict.SocialLow(leftMinutes = 5, allowedMinutes = 30)), use(REDDIT_PACKAGE, 1))
        leave()
        assertEquals(emptyList<Verdict>(), use(REDDIT_PACKAGE, 60))
    }

    @Test
    fun `the heads-up says what is really left after the budget is lowered`() {
        use(REDDIT_PACKAGE, 8 * 60)
        leave()
        budget = budget.changedTo(10, today)

        assertEquals(listOf(Verdict.SocialLow(leftMinutes = 2, allowedMinutes = 10)), use(REDDIT_PACKAGE, 0))
    }

    @Test
    fun `a budget of five minutes or less gives no heads-up`() {
        budget = budget.changedTo(1, today)

        assertEquals(emptyList<Verdict>(), use(REDDIT_PACKAGE, 59))
    }

    @Test
    fun `the notification shows whole minutes of the budget, never more than it`() {
        assertEquals("Social 12/30 min", Messages.socialStatusLine(DailyUsage(today, 779_999L), 30))
        assertEquals("Social 1/1 min", Messages.socialStatusLine(DailyUsage(today, 121_000L), 1))
    }
}
