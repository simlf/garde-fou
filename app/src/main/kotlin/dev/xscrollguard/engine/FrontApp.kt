package dev.xscrollguard.engine

/**
 * The apps whose events are listened to, and the one in front. Events sent before that list is known
 * are dropped, and a still screen sends no more of them: after a restart the list comes only once the
 * settings are read. So an app added to it asks for a look at the window in front.
 */
class FrontApp {
    /** Empty until the settings are read. */
    var listened: Set<String> = emptySet()
        private set

    /** The last listened app seen in front, for when the window in front cannot be read. */
    var current: String? = null
    private var looksDue = 0

    /** Whether to look again in a while. An app opened once the looks are over sends an event. */
    val lookAgain: Boolean get() = current != null || looksDue > 0

    /** Returns true when the window in front has to be looked at now. */
    fun listenTo(packages: Set<String>): Boolean {
        val added = !listened.containsAll(packages)
        listened = packages
        if (added) looksDue = LOOKS
        return added
    }

    /** The app to take as in front, given that of the front [window], null when it cannot be read. */
    fun look(window: String?, screenOn: Boolean): String? {
        // An app shown when the screen comes back on sends an event.
        if (!screenOn) looksDue = 0
        if (window != null && looksDue > 0) looksDue--
        return if (screenOn) window ?: current else null
    }

    private companion object {
        /** An app that is just opening may not own the front window yet at the first. */
        const val LOOKS = 2
    }
}
