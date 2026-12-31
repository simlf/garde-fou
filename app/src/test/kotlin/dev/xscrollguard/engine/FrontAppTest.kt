package dev.xscrollguard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Intent: an adult-content label on the first screen after a guard restart closes its app, even when
 * the app was opened before the guard knew what to listen to and its screen then stays still.
 */
class FrontAppTest {
    private val launcher = "com.android.launcher3"
    private val front = FrontApp()

    @Test
    fun `an app opened before the settings are read is looked at once they are`() {
        assertFalse("its events are dropped until then", REDDIT_PACKAGE in front.listened)
        assertTrue(front.listenTo(setOf(REDDIT_PACKAGE, X_PACKAGE)))
        assertEquals(REDDIT_PACKAGE, front.look(REDDIT_PACKAGE, screenOn = true))
    }

    @Test
    fun `the look is repeated until the window in front can be read`() {
        front.listenTo(setOf(REDDIT_PACKAGE))
        repeat(5) {
            assertEquals(null, front.look(null, screenOn = true))
            assertTrue(front.lookAgain)
        }
        assertEquals(REDDIT_PACKAGE, front.look(REDDIT_PACKAGE, screenOn = true))
    }

    @Test
    fun `an app still opening at the first look is seen at the second, and the looks then end`() {
        front.listenTo(setOf(REDDIT_PACKAGE))
        assertEquals(launcher, front.look(launcher, screenOn = true))
        assertTrue(front.lookAgain)
        assertEquals(launcher, front.look(launcher, screenOn = true))
        assertFalse(front.lookAgain)
    }

    @Test
    fun `nothing is looked at while the screen is off`() {
        front.listenTo(setOf(REDDIT_PACKAGE))
        assertEquals(null, front.look(null, screenOn = false))
        assertFalse(front.lookAgain)
    }
}
