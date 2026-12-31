package dev.xscrollguard.engine

/**
 * Holds a closure that may rest on a bad read until a second such read [settleMs] later. It waits, it
 * never drops one: what stays so closes. A caller that reports scrolls to [onScroll] also has none
 * between the two, since a moving list is read out of place. The wait starts when the first read
 * ends: on a moving list one read can take longer than [settleMs], with its scroll events still
 * queued behind it.
 */
class StillRead(val settleMs: Long = 600) {
    private var since: Long? = null
    private var seen = 0L

    /**
     * Forgets the earlier read rather than timing the scroll: a flick that starts as the closing read
     * begins has its events handled only afterwards.
     */
    fun onScroll() = clear()

    /** The latest read asked for no such closure. */
    fun clear() {
        since = null
    }

    /** True when the read from [startMs] to [endMs], which asks for the closure, confirms it. */
    fun confirms(startMs: Long, endMs: Long): Boolean {
        // Reads this far apart are not of one stay on a screen.
        val first = since?.takeIf { startMs - seen <= 2 * settleMs } ?: endMs
        since = first
        seen = endMs
        return startMs - first >= settleMs
    }
}
