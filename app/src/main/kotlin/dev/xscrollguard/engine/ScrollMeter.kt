package dev.xscrollguard.engine

/** The fields of one TYPE_VIEW_SCROLLED event that matter for counting. */
data class ScrollSample(
    /** AccessibilityEvent.scrollDeltaX/Y; [UNREPORTED] (-1) when the view did not fill them in. */
    val deltaXPx: Int,
    val deltaYPx: Int,
    /** AccessibilityEvent.fromIndex/toIndex; -1 when not reported. */
    val fromIndex: Int,
    val toIndex: Int,
    /** Identifies the scrolled view, so index deltas are only compared within one list. */
    val sourceKey: String,
    val sourceHeightPx: Int,
    val screenHeightPx: Int,
) {
    companion object {
        const val UNREPORTED = -1
    }
}

/**
 * Turns scroll events into "screens scrolled downward". This needs no knowledge of the
 * app's layout, which is why the scroll budget survives X and Reddit redesigns.
 *
 * Only downward scrolling of a view at least [minSourceFraction] of the screen tall counts,
 * so DM lists, settings and horizontal tab pagers barely register, and scroll-to-top is free.
 */
class ScrollMeter(
    private val minSourceFraction: Double = 0.6,
    private val maxScreensPerEvent: Double = 3.0,
) {
    private var lastSourceKey: String? = null
    private var lastFromIndex = -1

    fun screens(sample: ScrollSample): Double {
        val fromIndexDelta = trackIndex(sample)
        if (sample.screenHeightPx <= 0) return 0.0
        if (sample.sourceHeightPx < sample.screenHeightPx * minSourceFraction) return 0.0

        val dx = sample.deltaXPx.takeIf { it != ScrollSample.UNREPORTED } ?: 0
        val dy = sample.deltaYPx.takeIf { it != ScrollSample.UNREPORTED } ?: 0
        if (dx != 0 && kotlin.math.abs(dx) >= kotlin.math.abs(dy)) return 0.0

        val screens = when {
            dy != 0 -> dy.toDouble() / sample.screenHeightPx
            // Fallback for views that report item indices but no pixel delta:
            // items moved, divided by items visible at once.
            fromIndexDelta != null && sample.toIndex >= sample.fromIndex ->
                fromIndexDelta.toDouble() / (sample.toIndex - sample.fromIndex + 1)
            else -> 0.0
        }
        return screens.coerceIn(0.0, maxScreensPerEvent)
    }

    /** Change in fromIndex since the previous event of the same view, or null when unknown. */
    private fun trackIndex(sample: ScrollSample): Int? {
        val sameSource = sample.sourceKey == lastSourceKey
        val previous = lastFromIndex
        lastSourceKey = sample.sourceKey
        lastFromIndex = sample.fromIndex
        return if (sameSource && previous >= 0 && sample.fromIndex >= 0) sample.fromIndex - previous else null
    }
}
