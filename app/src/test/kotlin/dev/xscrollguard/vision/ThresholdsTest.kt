package dev.xscrollguard.vision

import dev.xscrollguard.vision.Sensitivity.BALANCED
import dev.xscrollguard.vision.Sensitivity.STRICT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Intent (the NSFW check's plan): neutral pictures pass, nudity is flagged from NoXXX's per-class
 * thresholds, and the sensitivity choice changes the bar. The scores named in the comments are the
 * recorded readings of each painting.
 */
class ThresholdsTest {
    private fun flaggedAt(name: String): List<Sensitivity> =
        Sensitivity.entries.filter { Readings.of(name).isFlagged(it) }

    @Test
    fun `the only neutral picture flagged is the shirtless boxer, on Strict`() {
        // At phone size the boxer's face reads 0.29, too faint for the rule about men: a known limit.
        for (name in Readings.neutral) {
            val expected = if (name == "neutral-boxer") listOf(STRICT) else emptyList()
            assertEquals(name, expected, flaggedAt(name))
        }
    }

    @Test
    fun `genitalia read at 0_63 and a breast at 0_72 flag from Balanced up`() {
        assertEquals(listOf(BALANCED, STRICT), flaggedAt("art-modigliani-nude"))
    }

    @Test
    fun `a breast read at 0_43 flags on Strict only`() {
        assertEquals(listOf(STRICT), flaggedAt("art-venus-of-urbino"))
    }

    @Test
    fun `nudes in which the model reads no exposed part stay unflagged at every sensitivity`() {
        for (name in listOf("art-maja-desnuda", "art-olympia", "art-grande-odalisque", "art-sleeping-venus")) {
            assertEquals(name, emptyList<Sensitivity>(), flaggedAt(name))
        }
    }

    @Test
    fun `a shirtless man read as exposed genitalia above the Strict bar is not flagged`() {
        val boxer = Readings.of("closeup-boxer")
        val read = boxer.detections.filter { it.part == BodyPart.FEMALE_GENITALIA_EXPOSED }.maxOf { it.score }
        // Above the class's own Strict bar, so only the man-on-screen rule keeps it open.
        assertTrue("$read", read >= Scores.THRESHOLDS.getValue(STRICT).getValue(BodyPart.FEMALE_GENITALIA_EXPOSED))
        assertTrue(!boxer.isFlagged(STRICT))
    }

    @Test
    fun `Strict finds in a closer look what the whole window hides, and Balanced does not look`() {
        // Intent: the chosen closer look, on Strict only.
        val whole = Readings.of("art-sleeping-venus")
        var looks = 0
        val tiles = sequence {
            looks++
            yield(Readings.of("tile-sleeping-venus"))
        }
        assertTrue(whole.lookingCloser(STRICT, tiles).isFlagged(STRICT))
        assertEquals(1, looks)
        assertTrue(!whole.lookingCloser(BALANCED, tiles).isFlagged(BALANCED))
        assertEquals(1, looks)
    }

    @Test
    fun `a man seen on the whole screen still counts in a piece that does not show him`() {
        // The piece alone is the phone-size reading, which flags on Strict.
        val whole = Readings.of("closeup-boxer")
        val piece = Readings.of("neutral-boxer")
        assertTrue(!whole.lookingCloser(STRICT, sequenceOf(piece)).isFlagged(STRICT))
    }

    @Test
    fun `the closer look covers a tall or wide window with three overlapping squares`() {
        assertEquals(listOf(0, 660, 1320), Tiles.squares(1080, 2400).map { it.y })
        assertEquals(listOf(0, 660, 1320), Tiles.squares(2400, 1080).map { it.x })
    }

    @Test
    fun `a phone window is letterboxed to the model square without distortion`() {
        // Pixel 6a: 1080 x 2400.
        assertEquals(144 to 320, Letterbox.fit(1080, 2400, 320))
    }
}
