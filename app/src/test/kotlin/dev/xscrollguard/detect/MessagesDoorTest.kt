package dev.xscrollguard.detect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Intent, as the user chose: once time is spent, opening Instagram taps its messages tab for them. */
class MessagesDoorTest {
    private fun newDoor() = MessagesDoor(SurfaceDetector(strings = { _, _ -> null }))
    private val door = newDoor()
    private val home = FixtureTree.load("instagram/home")

    private fun tabOnLook(packageName: String = MESSAGES_PACKAGE, screen: UiNode = home) =
        door.look(packageName, screen)?.viewId

    @Test
    fun `opening Instagram gives its messages tab, once`() {
        assertEquals("com.instagram.android:id/direct_tab", tabOnLook())
        assertNull(tabOnLook())
    }

    @Test
    fun `coming back after leaving is opening it again`() {
        tabOnLook()
        door.left()
        assertEquals("com.instagram.android:id/direct_tab", tabOnLook())
    }

    @Test
    fun `no tab is offered in another app, or on a screen without one`() {
        assertNull(tabOnLook(packageName = "com.reddit.frontpage", screen = FixtureTree.load("reddit/phone_community")))
        assertNull(tabOnLook(screen = FixtureTree.load("instagram/message_thread")))
    }

    /** A door of its own for each screen: one that follows a message screen counts as one for a while. */
    private fun open(screen: String, packageName: String = MESSAGES_PACKAGE) =
        newDoor().isOpen(packageName, FixtureTree.load("instagram/$screen"), nowMs = 0L)

    @Test
    fun `the message list and a conversation are message screens`() {
        assertTrue(open("phone_inbox"))
        assertTrue(open("phone_thread"))
    }

    /** Intent: with social time spent, both closed like the feed, and are to stay open. */
    @Test
    fun `message requests and a new message are message screens`() {
        assertTrue(open("requests"))
        assertTrue(open("new_message"))
    }

    @Test
    fun `the feed, a reel, a profile and another app's screen are not`() {
        assertFalse(open("home"))
        assertFalse(open("phone_reel"))
        assertFalse(open("profile"))
        assertFalse(open("phone_inbox", packageName = "com.twitter.android"))
    }

    /** Read on the phone: an opening conversation had its header up and no field yet, and went home. */
    @Test
    fun `a conversation still loading is a message screen`() {
        fun FakeNode.without(id: String): FakeNode =
            copy(children = children.filterNot { it.viewId == id }.map { it.without(id) })
        val loading = FixtureTree.load("instagram/phone_thread")
            .without("com.instagram.android:id/row_thread_composer_edittext")

        assertTrue(door.isOpen(MESSAGES_PACKAGE, loading, nowMs = 0L))
    }

    /** Read on the phone: opening a conversation passed through a screen that was neither. */
    @Test
    fun `a screen in between is let settle, one that stays is closed`() {
        fun openAt(screen: String, ms: Long) =
            door.isOpen(MESSAGES_PACKAGE, FixtureTree.load("instagram/$screen"), ms)

        openAt("phone_inbox", 0L)
        assertTrue(openAt("home", 5_000L))
        assertTrue(openAt("home", 5_900L))
        assertFalse(openAt("home", 6_000L))
        assertFalse(openAt("home", 6_100L))
    }

    @Test
    fun `leaving the app ends the settling`() {
        door.isOpen(MESSAGES_PACKAGE, FixtureTree.load("instagram/phone_inbox"), 0L)
        door.left()
        assertFalse(door.isOpen(MESSAGES_PACKAGE, home, 100L))
    }
}
