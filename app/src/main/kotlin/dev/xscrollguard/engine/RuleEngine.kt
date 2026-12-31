package dev.xscrollguard.engine

enum class BlockReason { COOLDOWN, OUTSIDE_WINDOW, SESSION_TIME_SPENT, SCROLL_BUDGET_SPENT }

sealed interface Decision {
    data object None : Decision

    /** Send the user to the home screen. [untilEpochMs] is when the app opens again, if known. */
    data class GoHome(
        val packageName: String,
        val reason: BlockReason,
        val untilEpochMs: Long? = null,
        val nextWindowStartMinute: Int? = null,
    ) : Decision

    /** Leave a forbidden surface (short-video feed, For You) using the surface's own action. */
    data class LeaveSurface(val packageName: String, val surfaceId: String) : Decision
}

/** Snapshot of one app's session, for the status notification. */
data class AppStatus(
    val packageName: String,
    val screensScrolled: Double,
    val scrollBudgetScreens: Int,
    val activeMs: Long,
    val maxSessionMinutes: Int,
    val cooldownUntilEpochMs: Long?,
)

/**
 * The guard's rules: session clock, scroll budget, time windows and cooldown.
 *
 * The service reports what it observes (which guarded package is in front, how far
 * the user scrolled, which surface is showing) and executes the returned [Decision].
 * Time only advances through the [Now] passed in, so every rule is testable.
 */
class RuleEngine(
    policies: Collection<AppPolicy> = GuardedApps.defaults,
    private val config: EngineConfig = EngineConfig(),
) {
    private class Session {
        var lastSeenMs: Long? = null
        var activeMs = 0L
        var screens = 0.0
        var cooldownUntilMs: Long? = null
        var lastActionMs: Long? = null

        fun reset() {
            activeMs = 0L
            screens = 0.0
        }
    }

    private var policies: Map<String, AppPolicy> = policies.associateBy { it.packageName }
    private val sessions = HashMap<String, Session>()
    private var foreground: String? = null
    private var lastObservedMs: Long? = null

    /** Enabled packages; the service listens to these only. */
    val guardedPackages: Set<String>
        get() = policies.values.filter { it.enabled }.mapTo(LinkedHashSet()) { it.packageName }

    /** The guarded package last seen in front, or null. */
    val foregroundPackage: String? get() = foreground

    fun updatePolicies(newPolicies: Collection<AppPolicy>) {
        policies = newPolicies.associateBy { it.packageName }
        if (foreground !in guardedPackages) foreground = null
    }

    fun policy(packageName: String): AppPolicy? = policies[packageName]

    /** Restores a persisted cooldown, e.g. after the service restarts. */
    fun restoreCooldown(packageName: String, untilEpochMs: Long) {
        session(packageName).cooldownUntilMs = untilEpochMs
    }

    /** Current cooldown end per package, for persisting. */
    fun cooldowns(): Map<String, Long> =
        sessions.mapNotNull { (pkg, s) -> s.cooldownUntilMs?.let { pkg to it } }.toMap()

    /**
     * Reports the package now in front ([packageName] null: screen off or a non-guarded app).
     * Called on every window change of a guarded app and on a periodic tick while one is open.
     */
    fun onForeground(packageName: String?, now: Now): Decision {
        val (policy, session) = observe(packageName, now) ?: return Decision.None
        return act(session, now, blockFor(policy, session, now))
    }

    /** Reports a downward scroll of [screens] screen heights in [packageName]. */
    fun onScroll(packageName: String, screens: Double, now: Now): Decision {
        val (policy, session) = observe(packageName, now) ?: return Decision.None
        blockFor(policy, session, now)?.let { return act(session, now, it) }
        if (screens <= 0.0) return Decision.None
        session.screens += screens
        if (policy.scrollBudgetScreens > 0 && session.screens >= policy.scrollBudgetScreens) {
            return act(session, now, startCooldown(policy, session, now, BlockReason.SCROLL_BUDGET_SPENT))
        }
        return Decision.None
    }

    /** Reports that a detector matched [surfaceId] in [packageName]. */
    fun onSurface(packageName: String, surfaceId: String, now: Now): Decision {
        val (policy, session) = observe(packageName, now) ?: return Decision.None
        blockFor(policy, session, now)?.let { return act(session, now, it) }
        if (!policy.shortVideoKickOut) return Decision.None
        return act(session, now, Decision.LeaveSurface(packageName, surfaceId))
    }

    fun status(packageName: String, now: Now): AppStatus? {
        val policy = policies[packageName] ?: return null
        val session = sessions[packageName]
        val cooldown = session?.cooldownUntilMs?.takeIf { it > now.epochMs }
        return AppStatus(
            packageName = packageName,
            screensScrolled = session?.screens ?: 0.0,
            scrollBudgetScreens = policy.scrollBudgetScreens,
            activeMs = session?.activeMs ?: 0L,
            maxSessionMinutes = policy.maxSessionMinutes,
            cooldownUntilEpochMs = cooldown,
        )
    }

    /** Advances the session clock and returns the policy and session of the app now in front. */
    private fun observe(packageName: String?, now: Now): Pair<AppPolicy, Session>? {
        accrue(now)
        val policy = packageName?.let { policies[it] }?.takeIf { it.enabled }
        foreground = policy?.packageName
        lastObservedMs = now.epochMs
        if (policy == null) return null
        val session = session(policy.packageName)
        refresh(session, now)
        session.lastSeenMs = now.epochMs
        return policy to session
    }

    /** Credits the time since the last observation to the app that was in front. */
    private fun accrue(now: Now) {
        val pkg = foreground ?: return
        val last = lastObservedMs ?: return
        val elapsed = now.epochMs - last
        // A long silence means the observer missed something (sleep, crash): do not count it,
        // and leave lastSeen alone so a long enough gap still ends the session.
        if (elapsed < 0 || elapsed > config.maxAccrualGapMs) return
        val session = session(pkg)
        session.activeMs += elapsed
        session.lastSeenMs = now.epochMs
    }

    /** Ends an expired cooldown or a session the user left long enough ago. */
    private fun refresh(session: Session, now: Now) {
        val cooldown = session.cooldownUntilMs
        val lastSeen = session.lastSeenMs
        when {
            cooldown != null -> if (now.epochMs >= cooldown) {
                session.cooldownUntilMs = null
                session.reset()
            }
            lastSeen == null -> session.reset()
            now.epochMs - lastSeen > config.sessionGapMs -> session.reset()
        }
    }

    private fun blockFor(policy: AppPolicy, session: Session, now: Now): Decision.GoHome? {
        session.cooldownUntilMs?.let { until ->
            if (now.epochMs < until) return Decision.GoHome(policy.packageName, BlockReason.COOLDOWN, until)
        }
        if (policy.windows.isNotEmpty() && policy.windows.none { it.contains(now.minuteOfDay) }) {
            return Decision.GoHome(
                policy.packageName,
                BlockReason.OUTSIDE_WINDOW,
                nextWindowStartMinute = TimeWindows.nextStart(policy.windows, now.minuteOfDay),
            )
        }
        if (policy.maxSessionMinutes > 0 && session.activeMs >= policy.maxSessionMinutes * 60_000L) {
            return startCooldown(policy, session, now, BlockReason.SESSION_TIME_SPENT)
        }
        if (policy.scrollBudgetScreens > 0 && session.screens >= policy.scrollBudgetScreens) {
            return startCooldown(policy, session, now, BlockReason.SCROLL_BUDGET_SPENT)
        }
        return null
    }

    private fun startCooldown(policy: AppPolicy, session: Session, now: Now, reason: BlockReason): Decision.GoHome {
        if (policy.cooldownMinutes == 0) {
            session.reset()
            return Decision.GoHome(policy.packageName, reason)
        }
        val until = now.epochMs + policy.cooldownMinutes * 60_000L
        session.cooldownUntilMs = until
        return Decision.GoHome(policy.packageName, reason, until)
    }

    /** Rate-limits actions so one breach yields one HOME, not a burst. */
    private fun act(session: Session, now: Now, decision: Decision?): Decision {
        if (decision == null || decision == Decision.None) return Decision.None
        val last = session.lastActionMs
        if (last != null && now.epochMs - last in 0 until config.minActionIntervalMs) return Decision.None
        session.lastActionMs = now.epochMs
        return decision
    }

    private fun session(packageName: String): Session = sessions.getOrPut(packageName) { Session() }
}
