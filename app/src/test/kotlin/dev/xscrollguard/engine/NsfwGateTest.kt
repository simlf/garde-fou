package dev.xscrollguard.engine

import dev.xscrollguard.vision.Readings
import dev.xscrollguard.vision.Sensitivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Intent (the NSFW check's plan): a flag is checked again, only two flags in a row block, and a block
 * closes that app for 10 minutes. The flags are real recorded model readings.
 */
class NsfwGateTest {
    private val gate = NsfwGate()
    private val nude = Readings.of("art-modigliani-nude").isFlagged(Sensitivity.BALANCED)
    private val landscape = Readings.of("neutral-great-wave").isFlagged(Sensitivity.BALANCED)
    private val start = 1_800_000_000_000L
    private val tenMinutes = 10 * 60_000L

    @Test
    fun `one flag does not close the app and asks for a second picture`() {
        assertFalse(gate.onScan(X_PACKAGE, nude, start))
        assertTrue(gate.confirming)
        assertNull(gate.closedUntil(X_PACKAGE, start))
    }

    @Test
    fun `two flags in a row close the app for ten minutes`() {
        gate.onScan(X_PACKAGE, nude, start)
        assertTrue(gate.onScan(X_PACKAGE, nude, start + 600))
        assertFalse(gate.confirming)
        assertEquals(start + 600 + tenMinutes, gate.closedUntil(X_PACKAGE, start + 600 + tenMinutes - 1))
        assertNull(gate.closedUntil(X_PACKAGE, start + 600 + tenMinutes))
    }

    @Test
    fun `a clean picture between two flags starts the count again`() {
        gate.onScan(X_PACKAGE, nude, start)
        gate.onScan(X_PACKAGE, landscape, start + 600)
        assertFalse(gate.onScan(X_PACKAGE, nude, start + 1_200))
        assertNull(gate.closedUntil(X_PACKAGE, start + 1_200))
    }

    @Test
    fun `a flag in one app is not confirmed by another`() {
        gate.onScan(X_PACKAGE, nude, start)
        assertFalse(gate.onScan(REDDIT_PACKAGE, nude, start + 600))
        assertTrue(gate.closed(start + 600).isEmpty())
    }

    @Test
    fun `leaving the app or a refused picture breaks the row`() {
        gate.onScan(X_PACKAGE, nude, start)
        gate.forgetFlag()
        assertFalse(gate.onScan(X_PACKAGE, nude, start + 600))
    }

    @Test
    fun `a flag left over from long ago is not confirmed`() {
        gate.onScan(X_PACKAGE, nude, start)
        assertFalse(gate.onScan(X_PACKAGE, nude, start + 60_000))
    }

    @Test
    fun `a closure survives the service restarting`() {
        gate.onScan(X_PACKAGE, nude, start)
        gate.onScan(X_PACKAGE, nude, start + 600)
        val restarted = NsfwGate()
        gate.closed(start + 600).forEach(restarted::restore)
        assertEquals(start + 600 + tenMinutes, restarted.closedUntil(X_PACKAGE, start + 60_000))
    }

    @Test
    fun `the notification names one end time however often it is posted`() {
        // Intent: a true "closed until". The closure ends at 14:35:30 on a whole-minute UTC offset.
        val minute = 60_000L
        val at1426 = 1_800_000_000_000L / minute * minute
        val until = at1426 + 9 * minute + 30_000L
        for (seconds in listOf(10, 40)) {
            val now = Now(at1426 + seconds * 1_000L, 14 * 60 + 26)
            assertEquals("X closed until 14:36", Messages.nsfwStatusLine("X", until, now))
        }
    }

    @Test
    fun `a burst of events from a closed app sends it home once`() {
        assertTrue(gate.maySendHome(start))
        assertFalse(gate.maySendHome(start + 100))
        assertTrue(gate.maySendHome(start + 2_000))
    }

    @Test
    fun `the default apps and browsers are watched unless unticked, others only when ticked`() {
        val chrome = "com.android.chrome"
        val telegram = "org.telegram.messenger"
        assertEquals(
            setOf(REDDIT_PACKAGE, X_PACKAGE, "com.instagram.android", chrome),
            NsfwApps.picked(setOf(chrome), emptyMap()),
        )
        assertEquals(
            setOf(REDDIT_PACKAGE, "com.instagram.android", telegram),
            NsfwApps.picked(setOf(chrome), mapOf(chrome to false, X_PACKAGE to false, telegram to true)),
        )
    }

    @Test
    fun `Strict is softer in the installed browsers and the Google app, not in the other checked apps`() {
        // Intent: the chosen scope of the softer Strict, browsers and the Google app, opened sites included.
        val softened = NsfwApps.softened(setOf("com.android.chrome", "com.brave.browser"))

        assertEquals(
            setOf("com.android.chrome", "com.brave.browser", "com.google.android.googlequicksearchbox"),
            softened,
        )
    }
}
