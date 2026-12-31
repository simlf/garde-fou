package dev.xscrollguard.engine

/** The daily time budget shared by the social apps the user picks. */
object SocialApps {
    const val DEFAULT_MINUTES = 30

    private val defaultOrder = listOf(REDDIT_PACKAGE, "com.instagram.android", X_PACKAGE)

    /** The apps offered by name, before any other installed app. */
    val named: List<ReelApp> = ReelApps.all.sortedBy { app ->
        defaultOrder.indexOf(app.packageName).takeIf { it >= 0 } ?: defaultOrder.size
    }

    val defaults: List<String> = defaultOrder
}

/**
 * Which apps the budget covers. Adding one applies at once; removing one waits for the next local
 * day, like a raise of the minutes, so that neither gets past today's limit.
 */
data class SocialChoice(
    /** Apps the user ticked or unticked; the rest follow [SocialApps.defaults]. */
    val choices: Map<String, Boolean> = emptyMap(),
    /** The day each unticked app was removed. */
    val removedOnDay: Map<String, Long> = emptyMap(),
) {
    val picked: Set<String>
        get() = SocialApps.defaults.filterTo(LinkedHashSet()) { choices[it] != false } +
            choices.filterValues { it }.keys

    /** The apps whose time counts on [day]: the picked ones and those removed that very day. */
    fun countedOn(day: Long): Set<String> = picked + removedOnDay.filterValues { it == day }.keys

    fun changed(packageName: String, on: Boolean, day: Long): SocialChoice = SocialChoice(
        choices + (packageName to on),
        when {
            on -> removedOnDay - packageName
            // Unticking an app that was not ticked must not start counting it.
            packageName in picked -> removedOnDay + (packageName to day)
            else -> removedOnDay
        },
    )
}

data class SocialSettings(
    val allowance: DailyAllowance = DailyAllowance(SocialApps.DEFAULT_MINUTES),
    val apps: SocialChoice = SocialChoice(),
)

/** What the clocks ask of the service after one observation. */
sealed interface Verdict {
    data object None : Verdict

    /** [whileUsing] when the budget ran out under the user's eyes, not on opening a closed app. */
    data class SocialSpent(val whileUsing: Boolean) : Verdict

    /**
     * The app was asked to go a moment ago and is still drawn. No other rule may act on it: its card
     * would replace the one that says the social budget is spent.
     */
    data object SocialClosing : Verdict

    data object ReelsSpent : Verdict

    data class SocialLow(val leftMinutes: Int, val allowedMinutes: Int) : Verdict
}

/**
 * The reels clock and the social clock, told the same moment. A reel in a picked app runs both.
 * A spent social budget comes first, since it closes the whole app and not only its reels.
 */
class Clocks(
    val reels: DailyClock,
    val social: DailyClock,
    /** The day the heads-up was last given, so that it comes once a day, restarts included. */
    warnedOnDay: Long? = null,
) {
    var warnedOnDay: Long? = warnedOnDay
        private set

    fun observe(
        reelPlaying: Boolean,
        socialInFront: Boolean,
        epochMs: Long,
        day: Long,
        reelsAllowance: DailyAllowance,
        socialAllowance: DailyAllowance,
    ): Verdict {
        val wasUsing = social.running
        val reelsSpent = reels.observe(reelPlaying, epochMs, day, reelsAllowance)
        val socialSpent = social.observe(socialInFront, epochMs, day, socialAllowance)
        return when {
            socialSpent -> Verdict.SocialSpent(wasUsing)
            socialInFront && social.isSpent(day, socialAllowance) -> Verdict.SocialClosing
            reelsSpent -> Verdict.ReelsSpent
            socialInFront -> headsUp(day, socialAllowance.inForce(day))
            else -> Verdict.None
        }
    }

    private fun headsUp(day: Long, allowed: Int): Verdict {
        val leftMs = allowed * 60_000L - social.usage.usedMs
        // A budget no longer than the warning would be announced as it starts.
        if (allowed <= WARNING_MINUTES || warnedOnDay == day || leftMs !in 1..WARNING_MINUTES * 60_000L) {
            return Verdict.None
        }
        warnedOnDay = day
        return Verdict.SocialLow(((leftMs + 59_999L) / 60_000L).toInt(), allowed)
    }

    private companion object {
        const val WARNING_MINUTES = 5
    }
}
