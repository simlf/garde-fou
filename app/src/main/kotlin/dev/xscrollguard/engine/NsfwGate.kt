package dev.xscrollguard.engine

/** Tuning of the picture check that the phone measurement may change. */
data class NsfwConfig(
    /** Time between two pictures of the same app. Android refuses requests under 333 ms apart. */
    val scanIntervalMs: Long = 1_500L,
    /** Wait before the second picture that confirms a flag. */
    val recheckMs: Long = 500L,
    /**
     * A first flag older than this is not confirmed by a new one. Covers [recheckMs] plus a slow
     * picture and model run.
     */
    val confirmWindowMs: Long = 3_000L,
    /** How long a blocked app stays closed. */
    val closedMs: Long = 10 * 60_000L,
    /**
     * The model file in the APK's assets. Its input size is read from the file; another model must put
     * out the same classes in the same order as BodyPart.
     */
    val modelAsset: String = "nudenet_320n_f16.tflite",
    /** The fastest on a Pixel 6a: one takes half as long again, and four are slower than two. */
    val threads: Int = 2,
)

/** Which apps the picture check and the text signals watch. */
object NsfwApps {
    val defaults: Set<String> = setOf(REDDIT_PACKAGE, X_PACKAGE, "com.instagram.android")

    private const val GOOGLE_APP = "com.google.android.googlequicksearchbox"

    /** Where Strict is softer: the apps that search the web, behind the network's own search filter. */
    fun softened(browsers: Set<String>): Set<String> = browsers + GOOGLE_APP

    /**
     * The defaults and every installed browser, except what the user unticked, plus what they ticked.
     * [choices] holds only the apps the user has decided on.
     */
    fun picked(browsers: Set<String>, choices: Map<String, Boolean>): Set<String> =
        (defaults + browsers + choices.filterValues { it }.keys) - choices.filterValues { !it }.keys
}

/** The two-flags-in-a-row rule and the apps it has closed. */
class NsfwGate(private val config: NsfwConfig = NsfwConfig()) {
    private var flaggedPackage: String? = null
    private var flaggedAtMs = 0L
    private val closedUntil = HashMap<String, Long>()
    private var lastSentHomeMs: Long? = null

    /** True after one flag, while the second picture is still to come. */
    val confirming: Boolean get() = flaggedPackage != null

    /**
     * Reports one checked picture of [packageName]. Returns true when it is the second flag in a row,
     * which closes the app.
     */
    fun onScan(packageName: String, flagged: Boolean, nowMs: Long): Boolean {
        val second = flagged && flaggedPackage == packageName && nowMs - flaggedAtMs in 0..config.confirmWindowMs
        flaggedPackage = packageName.takeIf { flagged && !second }
        flaggedAtMs = nowMs
        if (second) close(packageName, nowMs)
        return second
    }

    /** The row is broken: the app was left, or a picture could not be taken. */
    fun forgetFlag() {
        flaggedPackage = null
    }

    fun close(packageName: String, nowMs: Long) {
        closedUntil[packageName] = nowMs + config.closedMs
    }

    /** When [packageName] opens again, or null when it is open. */
    fun closedUntil(packageName: String, nowMs: Long): Long? {
        val until = closedUntil[packageName] ?: return null
        if (nowMs < until) return until
        closedUntil.remove(packageName)
        return null
    }

    /** True at most once per burst of events, so a closed app gets one HOME and one card. */
    fun maySendHome(nowMs: Long, minIntervalMs: Long = 1_500L): Boolean {
        val last = lastSentHomeMs
        if (last != null && nowMs - last in 0 until minIntervalMs) return false
        lastSentHomeMs = nowMs
        return true
    }

    /** Apps still closed, for persisting and for the notification. */
    fun closed(nowMs: Long): Map<String, Long> {
        closedUntil.values.removeAll { it <= nowMs }
        return HashMap(closedUntil)
    }

    fun restore(packageName: String, untilEpochMs: Long) {
        closedUntil[packageName] = untilEpochMs
    }
}
