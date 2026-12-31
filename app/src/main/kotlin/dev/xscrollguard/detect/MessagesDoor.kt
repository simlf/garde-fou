package dev.xscrollguard.detect

/** The one app whose messages stay open: the user does not use those of X or Reddit. */
const val MESSAGES_PACKAGE = "com.instagram.android"

/**
 * The way to the messages once the social budget is spent. Instagram opens on its feed, which is
 * closed, so its messages tab is tapped for the user. Only on arrival: whoever goes back from the
 * messages to the feed, or is on the feed as the budget runs out, is sent home.
 */
class MessagesDoor(private val detector: SurfaceDetector) {
    private var inside: String? = null
    private var onMessages = false
    /** Since when a screen that is no message screen has followed one. */
    private var unknownSinceMs: Long? = null

    /** To call at every look at a screen. The tab to tap, on the first look at Instagram only. */
    fun look(packageName: String, root: UiNode): UiNode? {
        val arrived = packageName != inside
        inside = packageName
        if (arrived) forgetMessages()
        if (!arrived || packageName != MESSAGES_PACKAGE) return null
        return detector.find(TAB, packageName, root)
    }

    /**
     * True on Instagram's message list and in a conversation, as read on the phone. Anything else,
     * a screen opened from either included, is the rest of the app.
     *
     * Between the list and a conversation the phone shows, for a moment, a screen that is neither,
     * so one that follows a message screen counts as messages until it has lasted [SETTLE_MS].
     */
    fun isOpen(packageName: String, root: UiNode, nowMs: Long): Boolean {
        if (packageName != MESSAGES_PACKAGE) return false
        if (SCREENS.any { detector.find(it, packageName, root) != null }) {
            onMessages = true
            unknownSinceMs = null
            return true
        }
        if (!onMessages) return false
        val since = unknownSinceMs ?: nowMs.also { unknownSinceMs = it }
        if (nowMs - since < SETTLE_MS) return true
        forgetMessages()
        return false
    }

    /** The app was left, or the screen went off. */
    fun left() {
        inside = null
        forgetMessages()
    }

    private fun forgetMessages() {
        onMessages = false
        unknownSinceMs = null
    }

    private companion object {
        /** On the Pixel 6a the screen between the two lasted about 0.2 s. */
        const val SETTLE_MS = 1_000L

        /** Read on the Pixel 6a. */
        val TAB = shown("direct_tab")
        /**
         * The message list's title bar and a conversation's header. The header alone: an opening
         * conversation shows it a moment before the field to write in, and that moment counts.
         */
        val SCREENS = listOf(shown("direct_inbox_action_bar"), shown("direct_thread_header"))

        fun shown(id: String) = Predicate.Node(id = "com.instagram.android:id/$id", onScreen = true)
    }
}
