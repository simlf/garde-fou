package dev.xscrollguard.detect

import dev.xscrollguard.engine.REDDIT_PACKAGE
import dev.xscrollguard.engine.StillRead

/** Turns one read of a screen's labels after another into what to do with the app. */
class LabelReading(private val clock: () -> Long) {
    enum class Action { PASS, READ_AGAIN, CLOSE }

    private val still = StillRead()
    /** A scroll does not restart this one by itself, as it does [still]. */
    private val unnamed = StillRead()
    private val pages = PageMemory()

    /** How long after [Action.READ_AGAIN] to read the screen again. */
    val againMs get() = still.settleMs

    fun onScroll() = still.onScroll()

    /** [packageName] is what is in front now, or null when no watched app is. */
    fun onFront(packageName: String?) {
        if (packageName != REDDIT_PACKAGE) pages.forget()
    }

    fun read(packageName: String, root: UiNode, reddit: RedditExceptions): Action {
        val startMs = clock()
        val verdict = TextSignals.verdict(packageName, root, reddit, pages, startMs)
        val endMs = clock()
        val waiting = when (verdict) {
            TextSignals.Verdict.CLOSES_IF_STILL -> still
            TextSignals.Verdict.CLOSES_IF_UNNAMED -> unnamed
            else -> null
        }
        if (waiting !== still) still.clear()
        if (waiting !== unnamed) unnamed.clear()
        return when {
            verdict == TextSignals.Verdict.PASSES -> Action.PASS
            waiting != null && !waiting.confirms(startMs, endMs) -> Action.READ_AGAIN
            else -> Action.CLOSE
        }
    }
}
