package dev.xscrollguard.ui

import dev.xscrollguard.GuardSettings
import dev.xscrollguard.detect.RedditExceptions
import dev.xscrollguard.detect.subredditName
import dev.xscrollguard.engine.AppPolicy
import dev.xscrollguard.engine.Closure
import dev.xscrollguard.engine.ClosureRule
import dev.xscrollguard.engine.DailyAllowance
import dev.xscrollguard.engine.DailyUsage
import dev.xscrollguard.engine.GuardedApps
import dev.xscrollguard.engine.Messages
import dev.xscrollguard.engine.Now
import dev.xscrollguard.engine.TimeWindows
import dev.xscrollguard.engine.formatMinute
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the screens say about the settings and today. No Android types, so it is tested on the JVM. */

data class ClosedApp(val label: String, val until: String, val reason: String)

data class Today(val usedMinutes: Int, val allowedMinutes: Int) {
    val leftMinutes get() = allowedMinutes - usedMinutes
    val spent get() = leftMinutes <= 0

    /** How much of the bar is filled, 0 to 1; no allowance at all reads as spent. */
    val fraction get() = if (allowedMinutes == 0) 1f else usedMinutes.toFloat() / allowedMinutes

    val line get() = "$usedMinutes of $allowedMinutes min used"

    companion object {
        fun of(allowance: DailyAllowance, usage: DailyUsage, today: Long): Today {
            val allowed = allowance.inForce(today)
            val used = (usage.on(today).usedMs / 60_000L).coerceAtMost(allowed.toLong()).toInt()
            return Today(used, allowed)
        }
    }
}

/**
 * Every app closed right now and when it opens: after adult content, while cooling down, or outside
 * its hours. [label] names an app from its package.
 */
fun closedApps(
    settings: GuardSettings,
    now: Now,
    /** Apps already said to be closed for longer, which are not listed again. */
    alreadySaid: Set<String> = emptySet(),
    label: (String) -> String,
): List<ClosedApp> {
    // The notification's line ends with the clock time, rounded the way the closure is enforced.
    fun clock(untilMs: Long) = Messages.nsfwStatusLine("", untilMs, now).substringAfterLast(' ')

    val adult = settings.closed.filterValues { it > now.epochMs }
        .map { (pkg, until) -> pkg to ClosedApp(label(pkg), clock(until), "Adult content") }
    val cooling = settings.cooldowns.filterValues { it > now.epochMs }
        .filterKeys { settings.policy(it).enabled }
        .map { (pkg, until) -> pkg to ClosedApp(GuardedApps.label(pkg), clock(until), "Cooling down") }
    val outside = settings.policies
        .filter { p -> p.enabled && p.windows.isNotEmpty() && p.windows.none { it.contains(now.minuteOfDay) } }
        .mapNotNull { p ->
            val start = TimeWindows.nextStart(p.windows, now.minuteOfDay) ?: return@mapNotNull null
            p.packageName to ClosedApp(p.label, formatMinute(start), "Outside allowed hours")
        }
    return (adult + cooling + outside).filterNot { it.first in alreadySaid }.distinctBy { it.first }.map { it.second }
}

/** The home line once the social budget is spent. */
fun socialClosed(names: List<String>) =
    "${shortList(names)} ${if (names.size > 1) "are" else "is"} closed until midnight"

/** Under that line. [instagram] is whether its time counts. */
fun socialClosedReason(instagram: Boolean) =
    "Social time is spent." + if (instagram) " Instagram messages stay open." else ""

/** What the Social time screen says counts. [instagram] is whether it is picked. */
fun socialCounts(instagram: Boolean) =
    if (instagram) {
        "Instagram's message screens do not count and stay open. Everything else in these apps counts."
    } else {
        "Everything in these apps counts, messages too."
    } + " A reel also uses the reels limit."

/** "Reddit, Instagram and X"; past three names, two of them and how many more. */
fun shortList(names: List<String>): String =
    appList(if (names.size <= 3) names else names.take(2) + "${names.size - 2} more", 0)

/** "30 Dec 14:22, Chrome" and what closed it, such as "Strict in browsers: female breast exposed, 0.72". */
fun closureLines(closure: Closure, label: String, zone: ZoneId): Pair<String, String> {
    val at = CLOSURE_TIME.format(Instant.ofEpochMilli(closure.atMs).atZone(zone))
    val rule = when (closure.rule) {
        ClosureRule.LABEL -> "NSFW label"
        ClosureRule.RELAXED -> "Relaxed"
        ClosureRule.BALANCED -> "Balanced"
        ClosureRule.STRICT -> "Strict"
        ClosureRule.STRICT_BROWSER -> "Strict in browsers"
    }
    val read = listOfNotNull(
        closure.part?.name?.lowercase()?.replace('_', ' '),
        closure.score?.let { String.format(Locale.ROOT, "%.2f", it) },
    ).joinToString(", ")
    return "$at, $label" to if (read.isEmpty()) rule else "$rule: $read"
}

private val CLOSURE_TIME = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH)

fun count(n: Int, one: String, many: String = "${one}s") = "$n ${if (n == 1) one else many}"

/** "Reddit, X, Instagram and 2 browsers". [apps] are the chosen apps that are not browsers. */
fun appList(apps: List<String>, browsers: Int): String {
    val parts = apps + listOfNotNull(browsers.takeIf { it > 0 }?.let { count(it, "browser") })
    return when (parts.size) {
        0 -> "None"
        1 -> parts.single()
        else -> parts.dropLast(1).joinToString(", ") + " and " + parts.last()
    }
}

private fun budgets(policy: AppPolicy): String {
    val parts = listOfNotNull(
        policy.scrollBudgetScreens.takeIf { it > 0 }?.let { count(it, "screen") },
        policy.maxSessionMinutes.takeIf { it > 0 }?.let { "$it min" },
    )
    return if (parts.isEmpty()) "No session limit" else parts.joinToString(" or ") + " a session"
}

/** The home row of X and Reddit. */
fun limitsSummary(policies: List<AppPolicy>): String {
    val on = policies.filter { it.enabled }
    if (on.isEmpty()) return "Off"
    val each = on.map(::budgets).distinct()
    if (each.size > 1) return "Different limits for X and Reddit"
    return if (on.size < policies.size) "${on.single().label} only: ${each.single()}" else each.single()
}

fun sessionLine(policy: AppPolicy): String {
    val length = if (policy.maxSessionMinutes > 0) "${policy.maxSessionMinutes} min" else "No limit"
    val after = if (policy.cooldownMinutes > 0) "then closed for ${policy.cooldownMinutes} min" else "no cooldown"
    return "$length, $after"
}

fun budgetLine(policy: AppPolicy) =
    if (policy.scrollBudgetScreens > 0) "${count(policy.scrollBudgetScreens, "screen")} a session" else "No limit"

fun hoursLine(policy: AppPolicy) =
    if (policy.windows.isEmpty()) "Any time" else TimeWindows.format(policy.windows)

/** Under a daily number of minutes: what a change does, or the change that is waiting. */
fun minutesNote(savedMinutes: Int, today: Today) = if (savedMinutes != today.allowedMinutes) {
    "$savedMinutes min from tomorrow. Today stays at ${today.allowedMinutes}."
} else {
    "A higher number starts tomorrow. A lower one applies at once."
}

/** A typed number within [range], or null. */
fun wholeNumber(text: String, range: IntRange = 0..Int.MAX_VALUE): Int? =
    text.trim().toIntOrNull()?.takeIf { it in range }

/** The row under Picture check: "1 subreddit allowed, text posts pass". */
fun redditSummary(reddit: RedditExceptions): String =
    "${count(reddit.allowed.size, "subreddit")} allowed" + if (reddit.textPostsPass) ", text posts pass" else ""

/** Why [written] cannot be added to [allowed], or null when it can. */
fun subredditRefusal(written: String, allowed: Set<String>): String? {
    val name = subredditName(written) ?: return "Use 2 to 21 letters, digits or underscores."
    return "r/$name is already allowed.".takeIf { name in allowed }
}
