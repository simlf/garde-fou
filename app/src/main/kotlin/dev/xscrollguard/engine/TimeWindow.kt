package dev.xscrollguard.engine

import java.util.Locale

/**
 * A daily window [startMinute, endMinute) in local minutes of day.
 * A window whose end is before its start wraps past midnight (e.g. 23:00-01:00).
 */
data class TimeWindow(val startMinute: Int, val endMinute: Int) {
    init {
        require(startMinute in 0 until MINUTES_PER_DAY) { "start out of range: $startMinute" }
        require(endMinute in 0..MINUTES_PER_DAY) { "end out of range: $endMinute" }
        require(startMinute != endMinute) { "empty window" }
    }

    fun contains(minuteOfDay: Int): Boolean =
        if (startMinute < endMinute) minuteOfDay in startMinute until endMinute
        else minuteOfDay >= startMinute || minuteOfDay < endMinute

    override fun toString(): String = "${formatMinute(startMinute)}-${formatMinute(endMinute)}"
}

/** Parses and formats the "12:00-12:20, 19:00-19:30" text used in settings. */
object TimeWindows {
    sealed interface Parsed {
        data class Ok(val windows: List<TimeWindow>) : Parsed
        data class Error(val message: String) : Parsed
    }

    private val RANGE = Regex("""^(\d{1,2}):(\d{2})\s*-\s*(\d{1,2}):(\d{2})$""")

    fun parse(text: String): Parsed {
        val parts = text.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        val windows = parts.map { part ->
            val m = RANGE.matchEntire(part) ?: return Parsed.Error("Not a range like 12:00-12:30: \"$part\"")
            val (sh, sm, eh, em) = m.destructured
            val start = toMinute(sh.toInt(), sm.toInt())
                ?: return Parsed.Error("Bad start time in \"$part\"")
            val end = toMinute(eh.toInt(), em.toInt(), allowMidnightEnd = true)
                ?: return Parsed.Error("Bad end time in \"$part\"")
            if (start == end) return Parsed.Error("Empty range \"$part\"")
            TimeWindow(start, end)
        }
        return Parsed.Ok(windows)
    }

    fun format(windows: List<TimeWindow>): String = windows.joinToString(", ")

    /** Start minute of the next window to open after [minuteOfDay], or null when there are none. */
    fun nextStart(windows: List<TimeWindow>, minuteOfDay: Int): Int? =
        windows.minByOrNull { (it.startMinute - minuteOfDay + MINUTES_PER_DAY) % MINUTES_PER_DAY }?.startMinute

    private fun toMinute(hour: Int, minute: Int, allowMidnightEnd: Boolean = false): Int? = when {
        allowMidnightEnd && hour == 24 && minute == 0 -> MINUTES_PER_DAY
        hour in 0..23 && minute in 0..59 -> hour * 60 + minute
        else -> null
    }
}

fun formatMinute(minuteOfDay: Int): String =
    String.format(Locale.ROOT, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60)
