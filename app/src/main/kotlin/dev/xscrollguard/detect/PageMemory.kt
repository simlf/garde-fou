package dev.xscrollguard.detect

/**
 * The last page name Reddit showed. A sheet or a notice that moves over a page may take its titles
 * out of what can be read while its posts still are, and an allowed page would pass for an unnamed one.
 * Held [holdMs] at most, and forgotten when Reddit leaves the front or another name is read.
 */
class PageMemory(private val holdMs: Long = 2_000) {
    private var page: PageName? = null
    private var readAt = 0L

    internal fun remember(read: PageName, nowMs: Long) {
        page = read
        readAt = nowMs
    }

    internal fun recall(nowMs: Long): PageName? = page?.takeIf { nowMs - readAt <= holdMs }

    fun forget() {
        page = null
    }
}
