package dev.xscrollguard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Intent: a guard whose process ended for good was still called on; the person is told, and how to turn it back on. */
class GuardAlertTest {
    @Test
    fun `a guard that is turned on but not running is off, and off and on again brings it back`() {
        assertEquals("Tap, then turn Garde-fou off and on again.", GuardAlert.of(enabled = true, running = false)?.how)
    }

    @Test
    fun `a guard turned off in the settings is turned on there`() {
        assertEquals("Tap to turn the accessibility service back on.", GuardAlert.of(enabled = false, running = false)?.how)
    }

    @Test
    fun `a running guard raises no alert`() {
        assertNull(GuardAlert.of(enabled = true, running = true))
    }
}
