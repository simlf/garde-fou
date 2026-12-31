package dev.xscrollguard.engine

import dev.xscrollguard.vision.BodyPart
import dev.xscrollguard.vision.Sensitivity
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Intent (the chosen closure list): each NSFW closure keeps time, app, rule, body part and score for
 * 7 days, so a wrong one can be explained.
 */
class ClosureLogTest {
    private val day = 24 * 60 * 60_000L
    private val at = 1_798_550_520_000L
    private val picture = Closure(
        at, "com.android.chrome", ClosureRule.STRICT_BROWSER, BodyPart.FEMALE_BREAST_EXPOSED, 0.72f,
    )
    private val label = Closure(at + 60_000L, REDDIT_PACKAGE, ClosureRule.LABEL)

    @Test
    fun `a picture closure and a label closure come back from storage as they went in`() {
        assertEquals(listOf(picture, label), ClosureLog.decode(ClosureLog.encode(listOf(picture, label))))
        assertEquals(emptyList<Closure>(), ClosureLog.decode(""))
    }

    @Test
    fun `a closure is kept up to 7 days and dropped from then on`() {
        assertEquals(listOf(picture, label), ClosureLog.kept(listOf(picture, label), at + 7 * day - 1))
        assertEquals(listOf(label), ClosureLog.kept(listOf(picture, label), at + 7 * day))
    }

    @Test
    fun `the rule names the browser's softer Strict apart, and only Strict has one`() {
        assertEquals(ClosureRule.STRICT_BROWSER, ClosureRule.of(Sensitivity.STRICT, inBrowser = true))
        assertEquals(ClosureRule.STRICT, ClosureRule.of(Sensitivity.STRICT, inBrowser = false))
        assertEquals(ClosureRule.BALANCED, ClosureRule.of(Sensitivity.BALANCED, inBrowser = true))
    }
}
