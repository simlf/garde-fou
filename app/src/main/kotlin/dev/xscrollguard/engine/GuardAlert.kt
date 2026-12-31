package dev.xscrollguard.engine

/** Why the guard is off, and [how] the person turns it back on. */
enum class GuardAlert(val how: String) {
    TURNED_OFF("Tap to turn the accessibility service back on."),

    /** Still turned on in Android's settings, but its process ended and Android has given it up. */
    STOPPED("Tap, then turn Garde-fou off and on again."),
    ;

    companion object {
        /** Null when the guard is on. */
        fun of(enabled: Boolean, running: Boolean): GuardAlert? = when {
            !enabled -> TURNED_OFF
            !running -> STOPPED
            else -> null
        }
    }
}
