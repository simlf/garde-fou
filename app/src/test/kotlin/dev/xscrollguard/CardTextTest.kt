package dev.xscrollguard

import dev.xscrollguard.engine.BlockReason
import dev.xscrollguard.engine.Decision
import dev.xscrollguard.engine.Messages
import dev.xscrollguard.engine.Now
import dev.xscrollguard.engine.X_PACKAGE
import org.junit.Assert.assertEquals
import org.junit.Test

/** Intent: the redesign as approved. The block card has a title and a detail line, one wording per reason. */
class CardTextTest {
    @Test
    fun `spent reels`() {
        assertEquals(
            CardText("Reels are done for today", "10 of 10 min used. Back at midnight."),
            CardText.reelsSpent(10),
        )
    }

    @Test
    fun `spent social budget and the heads-up before it`() {
        assertEquals(
            CardText("Social apps are done for today", "30 of 30 min used. Back at midnight."),
            CardText.socialSpent(30),
        )
        assertEquals(CardText("5 min of social apps left today", "25 of 30 min used."), CardText.socialLow(5, 30))
    }

    /** Intent: the approved preview's block card when Instagram's messages stay open. */
    @Test
    fun `spent social budget where messages stay open`() {
        assertEquals(
            CardText("Social apps are done for today", "30 of 30 min used. Messages stay open."),
            CardText.socialSpent(30, messagesStayOpen = true),
        )
    }

    @Test
    fun `an app closed by the picture check or by a label`() {
        assertEquals(
            CardText("Chrome is closed for 10 min", "The picture check saw nudity."),
            CardText.nsfwBlocked("Chrome", fromPicture = true, closedMinutes = 10),
        )
        assertEquals(
            CardText("Reddit is closed for 10 min", "An adult-content label was on screen."),
            CardText.nsfwBlocked("Reddit", fromPicture = false, closedMinutes = 10),
        )
    }

    @Test
    fun `a limit message is split after its first sentence`() {
        val now = Now(1_798_550_000_000L, 14 * 60)
        val spent = Decision.GoHome(X_PACKAGE, BlockReason.SCROLL_BUDGET_SPENT, now.epochMs + 30 * 60_000L)

        assertEquals(CardText("X: scroll budget used", "Back in 30 min."), CardText.of(Messages.card(spent, now)!!))
    }

    @Test
    fun `a single sentence is a title alone`() {
        val kicked = Decision.LeaveSurface(X_PACKAGE, "x.for_you")

        assertEquals(
            CardText("X: X For You blocked"),
            CardText.of(Messages.card(kicked, Now(0L, 0)) { "X For You" }!!),
        )
    }
}
