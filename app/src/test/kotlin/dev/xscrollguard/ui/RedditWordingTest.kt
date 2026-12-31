package dev.xscrollguard.ui

import dev.xscrollguard.detect.RedditExceptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Intent (the approved plan's preview): the row says what passes the tag, and a bad name is refused. */
class RedditWordingTest {
    @Test
    fun `the row under Picture check`() {
        assertEquals("0 subreddits allowed, text posts pass", redditSummary(RedditExceptions.DEFAULT))
        assertEquals("0 subreddits allowed", redditSummary(RedditExceptions()))
    }

    @Test
    fun `a name to allow is checked`() {
        assertNull(subredditRefusal("r/Science", setOf("drugs")))
        assertEquals("r/drugs is already allowed.", subredditRefusal("R/Drugs", setOf("drugs")))
        assertEquals("Use 2 to 21 letters, digits or underscores.", subredditRefusal("no spaces here", emptySet()))
    }
}
