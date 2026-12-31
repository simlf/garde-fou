package dev.xscrollguard.vision

import dev.xscrollguard.vision.BodyPart.FEMALE_BREAST_EXPOSED
import dev.xscrollguard.vision.Sensitivity.BALANCED
import dev.xscrollguard.vision.Sensitivity.STRICT
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Intent: exercise drawings no longer close browsers on Strict, while painted nudes still do and every
 * other app and level decides as before. The scores in the names are the recorded readings.
 */
class BrowserStrictTest {
    private fun breast(name: String) =
        Readings.of(name).detections.filter { it.part == FEMALE_BREAST_EXPOSED }.maxBy { it.score }

    private fun flags(name: String, sensitivity: Sensitivity = STRICT, inBrowser: Boolean) =
        Readings.of(name).isFlagged(sensitivity, inBrowser)

    @Test
    fun `a box counts as grey with channels 7 of 255 apart and not with 8`() {
        // Intent: the approved limit for a colourless read, under 8 of 255.
        fun grey(gap: Int): Boolean {
            val pixel = (0xFF shl 24) or ((100 + gap) shl 16) or (100 shl 8) or 100
            val box = Detection(FEMALE_BREAST_EXPOSED, 0.6f, Box(0f, 0f, 3f, 3f))
            return Colour.mark(listOf(box), IntArray(16) { pixel }, 4).single().colourless
        }
        assertTrue(grey(7))
        assertFalse(grey(8))
    }

    @Test
    fun `a grey muscle drawing read as a breast at 0_52 closes other apps but not a browser`() {
        assertTrue(flags("drawing-ecorche", inBrowser = false))
        assertFalse(flags("drawing-ecorche", inBrowser = true))
    }

    @Test
    fun `a bare chest in black and white read at 0_62 closes other apps but not a browser`() {
        assertTrue(breast("gray-tile-boxer").colourless)
        assertTrue(flags("gray-tile-boxer", inBrowser = false))
        assertFalse(flags("gray-tile-boxer", inBrowser = true))
    }

    @Test
    fun `a painted nude in colour read at 0_72 still closes a browser`() {
        assertFalse(breast("art-modigliani-nude").colourless)
        assertTrue(flags("art-modigliani-nude", inBrowser = true))
    }

    @Test
    fun `a painted breast read at 0_43 no longer closes a browser`() {
        assertTrue(flags("art-venus-of-urbino", inBrowser = false))
        assertFalse(flags("art-venus-of-urbino", inBrowser = true))
    }

    @Test
    fun `Balanced is not softened in browsers`() {
        assertTrue(flags("gray-tile-boxer", BALANCED, inBrowser = true))
    }

    @Test
    fun `the closer look in a browser applies the browser's bars to each piece`() {
        val clean = Readings.of("neutral-earth")
        // The drawing comes first: judged by the other apps' bars it would be taken as the answer.
        val pieces = sequenceOf(Readings.of("drawing-ecorche"), Readings.of("tile-sleeping-venus"))
        assertTrue(clean.lookingCloser(STRICT, pieces, inBrowser = true).isFlagged(STRICT, inBrowser = true))
    }
}
