package dev.xscrollguard.engine

/**
 * A daily number of minutes. A raise waits for the next local day so it cannot be used to
 * get past today's limit; a cut applies at once.
 *
 * [day] arguments are local epoch days.
 */
data class DailyAllowance(
    /** The number last saved. */
    val minutes: Int = DEFAULT_MINUTES,
    /** What stays in force on [raisedOnDay]. */
    val heldMinutes: Int = minutes,
    /** The day [minutes] was raised, or null when no raise is waiting. */
    val raisedOnDay: Long? = null,
) {
    fun inForce(day: Long): Int = if (raisedOnDay == day) heldMinutes else minutes

    fun changedTo(newMinutes: Int, day: Long): DailyAllowance {
        val current = inForce(day)
        return if (newMinutes > current) DailyAllowance(newMinutes, current, day) else DailyAllowance(newMinutes)
    }

    companion object {
        const val DEFAULT_MINUTES = 10
        const val MAX_MINUTES = 24 * 60
    }
}

/** Time used on one local day. This is all that has to be persisted. */
data class DailyUsage(val day: Long = 0L, val usedMs: Long = 0L) {
    /** The usage as of [today]: another day starts from zero. */
    fun on(today: Long): DailyUsage = if (today == day) this else DailyUsage(today)
}

/**
 * One clock shared by every app it counts: the reels clock and the social clock are each one.
 * It runs between two observations when the first saw something to count; the observer reports
 * again when the screen goes off or the app changes.
 */
class DailyClock(
    saved: DailyUsage = DailyUsage(),
    private val config: EngineConfig = EngineConfig(),
) {
    var usage: DailyUsage = saved
        private set
    /** The last observation saw something to count, so time is running. */
    var running = false
        private set
    private var lastObservedMs = 0L
    private var lastBlockMs: Long? = null

    /**
     * Reports whether something to count is in front now. Returns true when the service must leave
     * it because today's [DailyAllowance] is spent.
     */
    fun observe(inFront: Boolean, epochMs: Long, day: Long, allowance: DailyAllowance): Boolean {
        if (day != usage.day) {
            usage = usage.on(day)
        } else if (running) {
            val elapsed = epochMs - lastObservedMs
            // A long silence means the observer missed something (sleep, crash): do not count it.
            if (elapsed in 0..config.maxAccrualGapMs) usage = usage.copy(usedMs = usage.usedMs + elapsed)
        }
        running = inFront
        lastObservedMs = epochMs

        if (!inFront || !isSpent(day, allowance)) return false
        val last = lastBlockMs
        if (last != null && epochMs - last in 0 until config.minActionIntervalMs) return false
        lastBlockMs = epochMs
        return true
    }

    /** Nothing is left on [day], also while [observe] holds back from asking again. */
    fun isSpent(day: Long, allowance: DailyAllowance): Boolean =
        usage.on(day).usedMs >= allowance.inForce(day) * 60_000L
}
