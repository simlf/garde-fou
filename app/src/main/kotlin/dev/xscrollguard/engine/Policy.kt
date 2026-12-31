package dev.xscrollguard.engine

// Everything under dev.xscrollguard.engine is plain Kotlin with no Android types,
// so the rules run and are tested on a bare JVM (EngineIsolationTest enforces it).

const val X_PACKAGE = "com.twitter.android"
const val REDDIT_PACKAGE = "com.reddit.frontpage"

/** One moment, as epoch millis (for durations) and local minute of day (for time windows). */
data class Now(val epochMs: Long, val minuteOfDay: Int) {
    init {
        require(minuteOfDay in 0 until MINUTES_PER_DAY) { "minuteOfDay out of range: $minuteOfDay" }
    }
}

const val MINUTES_PER_DAY = 24 * 60

/**
 * Per-app limits. A zero budget or session length means "no limit of that kind";
 * an empty window list means "allowed at any time".
 */
data class AppPolicy(
    val packageName: String,
    val label: String,
    val enabled: Boolean = true,
    val scrollBudgetScreens: Int = 20,
    val maxSessionMinutes: Int = 20,
    val windows: List<TimeWindow> = emptyList(),
    val cooldownMinutes: Int = 30,
    /** Leave surfaces that are not reels (X's For You). Reels answer to [DailyClock] instead. */
    val shortVideoKickOut: Boolean = true,
) {
    init {
        require(scrollBudgetScreens >= 0) { "scrollBudgetScreens must be >= 0" }
        require(maxSessionMinutes >= 0) { "maxSessionMinutes must be >= 0" }
        require(cooldownMinutes >= 0) { "cooldownMinutes must be >= 0" }
    }
}

/** The apps with per-session limits, and their defaults. */
object GuardedApps {
    val defaults: List<AppPolicy> = listOf(
        AppPolicy(packageName = X_PACKAGE, label = "X"),
        AppPolicy(packageName = REDDIT_PACKAGE, label = "Reddit"),
    )

    fun label(packageName: String): String =
        defaults.firstOrNull { it.packageName == packageName }?.label ?: packageName
}

/** Tuning that is not exposed in settings. */
data class EngineConfig(
    /** Leaving an app for longer than this ends its session (fresh budget next time). */
    val sessionGapMs: Long = 10 * 60_000L,
    /** Longest stretch between two observations still counted as foreground time. */
    val maxAccrualGapMs: Long = 15_000L,
    /** Minimum spacing between two actions, so one breach does not fire HOME repeatedly. */
    val minActionIntervalMs: Long = 1_500L,
)
