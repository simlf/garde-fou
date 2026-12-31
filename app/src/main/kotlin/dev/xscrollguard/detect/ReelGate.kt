package dev.xscrollguard.detect

/**
 * Decides whether the surface in front is a reel being watched. A feed marked
 * [Surface.afterSwipe] is where the app opens, so it counts only once the user swipes in it.
 */
class ReelGate {
    private var waitingFor: String? = null
    private var swiped = false

    /** [surface] is what the detector sees now, or null. */
    fun playing(surface: Surface?): Boolean {
        val waiting = surface?.id?.takeIf { surface.reel && surface.afterSwipe }
        if (waiting != waitingFor) {
            waitingFor = waiting
            swiped = false
        }
        return surface?.reel == true && (waiting == null || swiped)
    }

    /** Reports one scroll event of the app in front. Only a vertical move of a pager is a swipe. */
    fun onScroll(className: String?, deltaYPx: Int, fromIndex: Int) {
        // The horizontal tab pager shares the class but has no vertical delta (-1 means unreported).
        val vertical = deltaYPx != 0 && deltaYPx != -1
        if (waitingFor != null && vertical && fromIndex >= 0 && className == PAGER) swiped = true
    }

    private companion object {
        const val PAGER = "androidx.viewpager.widget.ViewPager"
    }
}
