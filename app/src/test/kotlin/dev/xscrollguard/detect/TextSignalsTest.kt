package dev.xscrollguard.detect

import dev.xscrollguard.engine.REDDIT_PACKAGE
import dev.xscrollguard.engine.X_PACKAGE
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Intent (the NSFW check's plan and the phone check): Reddit's NSFW tag and 18+ gate and X's
 * sensitive-content notice block without a model, and an ordinary post that merely mentions 18
 * does not. The `phone_` fixtures are dumps of the apps; the rest is minimal.
 */
class TextSignalsTest {
    private fun screen(vararg nodes: FakeNode) = FakeNode(children = listOf(FakeNode(children = nodes.toList())))
    private fun text(value: String) = FakeNode(className = "android.widget.TextView", text = value)

    private fun closes(packageName: String, root: FakeNode) =
        assertEquals(TextSignals.Verdict.CLOSES, TextSignals.verdict(packageName, root))

    private fun passes(packageName: String, root: FakeNode, message: String? = null) =
        assertEquals(message, TextSignals.Verdict.PASSES, TextSignals.verdict(packageName, root))

    private fun recorded(fixture: String) = FixtureTree.load(fixture)

    @Test
    fun `a Reddit NSFW tag or 18+ gate is found`() {
        closes(REDDIT_PACKAGE, recorded("reddit/phone_tagged_post"))
        closes(REDDIT_PACKAGE, recorded("reddit/phone_gate_profile"))
    }

    @Test
    fun `an X sensitive-content notice is found`() {
        closes(X_PACKAGE, recorded("x/phone_sensitive"))
        val notice = "The following media includes potentially sensitive content. Change settings"
        closes(X_PACKAGE, screen(text(notice)))
    }

    @Test
    fun `ordinary Reddit and X screens have no label`() {
        passes(REDDIT_PACKAGE, recorded("reddit/phone_community"))
        passes(REDDIT_PACKAGE, recorded("reddit/phone_video"))
        passes(X_PACKAGE, recorded("x/phone_home"))
        passes(X_PACKAGE, recorded("x/phone_post"))
    }

    @Test
    fun `a post that mentions being 18 or writes NSFW does not count`() {
        for (post in listOf("My little brother turns 18 today", "Are you over 18?", "NSFW", "You must be 18+ to view this community")) {
            passes(REDDIT_PACKAGE, screen(text(post)), post)
        }
    }

    @Test
    fun `words that only mention the labels do not count`() {
        passes(REDDIT_PACKAGE, screen(text("Why is this subreddit not marked NSFW?")))
        passes(REDDIT_PACKAGE, screen(text("You must be 18 to ride this coaster")))
        passes(X_PACKAGE, screen(text("Content warning: nudity in this film's last scene")))
        // X's own setting holds the notice's words.
        passes(X_PACKAGE, screen(text("Display media that may contain sensitive content")))
        val essay = "The following media includes potentially sensitive content " + "and a long story about it. ".repeat(8)
        passes(X_PACKAGE, screen(text(essay)))
    }

    @Test
    fun `a label scrolled off the screen does not count`() {
        val below = FakeNode(viewId = "contentTag_label_nsfw", text = "NSFW", bounds = intArrayOf(0, 2500, 200, 2560))
        passes(REDDIT_PACKAGE, screen(below))
    }

    @Test
    fun `other apps have no labels to read`() {
        passes("com.android.chrome", screen(text("NSFW")))
    }
}
