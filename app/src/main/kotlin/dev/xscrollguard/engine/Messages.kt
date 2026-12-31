package dev.xscrollguard.engine

import kotlin.math.ceil
import kotlin.math.roundToInt

/** User-facing text for the overlay card and the status notification. */
object Messages {
    fun card(decision: Decision, now: Now, surfaceLabel: (String) -> String = { it }): String? = when (decision) {
        Decision.None -> null
        is Decision.LeaveSurface -> "${GuardedApps.label(decision.packageName)}: ${surfaceLabel(decision.surfaceId)} blocked"
        is Decision.GoHome -> {
            val app = GuardedApps.label(decision.packageName)
            val back = decision.untilEpochMs?.let { " Back in ${minutesUntil(it, now)} min." } ?: ""
            when (decision.reason) {
                BlockReason.COOLDOWN -> "$app is cooling down.$back"
                BlockReason.SCROLL_BUDGET_SPENT -> "$app: scroll budget used.$back"
                BlockReason.SESSION_TIME_SPENT -> "$app: session time used.$back"
                BlockReason.OUTSIDE_WINDOW -> {
                    val next = decision.nextWindowStartMinute?.let { " Opens at ${formatMinute(it)}." } ?: ""
                    "$app is closed now.$next"
                }
            }
        }
    }

    fun reelsSpent(allowanceMinutes: Int): String =
        "Reels: today's allowance of $allowanceMinutes min is spent. Back at midnight."

    /** An app just closed by the picture check ([fromPicture]) or by the app's own adult-content label. */
    fun nsfwBlocked(appLabel: String, fromPicture: Boolean, closedMinutes: Int): String {
        val why = if (fromPicture) "the picture check saw nudity" else "an adult-content label was on screen"
        return "$appLabel closed for $closedMinutes min: $why."
    }

    fun nsfwStillClosed(appLabel: String, untilEpochMs: Long, now: Now): String =
        "$appLabel is closed after adult content. Back in ${minutesUntil(untilEpochMs, now)} min."

    /**
     * The closure's own end as a clock time, rounded up, so it reads the same whenever the notification
     * is posted and the app is open by the minute it names.
     */
    fun nsfwStatusLine(appLabel: String, untilEpochMs: Long, now: Now): String {
        val minutesAhead = Math.floorDiv(untilEpochMs + 59_999L, 60_000L) - Math.floorDiv(now.epochMs, 60_000L)
        val minute = ((now.minuteOfDay + minutesAhead) % MINUTES_PER_DAY).toInt()
        return "$appLabel closed until ${formatMinute(minute)}"
    }

    fun reelsStatusLine(usage: DailyUsage, allowanceMinutes: Int): String =
        "Reels ${(usage.usedMs / 60_000L).coerceAtMost(allowanceMinutes.toLong())}/$allowanceMinutes min"

    fun socialStatusLine(usage: DailyUsage, allowanceMinutes: Int): String =
        "Social ${(usage.usedMs / 60_000L).coerceAtMost(allowanceMinutes.toLong())}/$allowanceMinutes min"

    /** One line per app, e.g. "X 4/20 screens, 6/20 min" or "Reddit cooling down, 12 min left". */
    fun statusLine(status: AppStatus, now: Now): String {
        val app = GuardedApps.label(status.packageName)
        status.cooldownUntilEpochMs?.let { return "$app cooling down, ${minutesUntil(it, now)} min left" }
        val screens = status.screensScrolled.roundToInt()
        val minutes = (status.activeMs / 60_000L).toInt()
        val scroll = if (status.scrollBudgetScreens > 0) "$screens/${status.scrollBudgetScreens} screens" else "$screens screens"
        val time = if (status.maxSessionMinutes > 0) "$minutes/${status.maxSessionMinutes} min" else "$minutes min"
        return "$app $scroll, $time"
    }

    fun minutesUntil(epochMs: Long, now: Now): Int =
        ceil((epochMs - now.epochMs).coerceAtLeast(0L) / 60_000.0).toInt()
}
