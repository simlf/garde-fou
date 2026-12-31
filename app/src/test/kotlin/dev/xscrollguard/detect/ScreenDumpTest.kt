package dev.xscrollguard.detect

import dev.xscrollguard.engine.X_PACKAGE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Intent: a dump from the phone carries what is needed to fix a selector (README, "Fixing selectors"). */
class ScreenDumpTest {
    @Test
    fun `dump shows resolved app strings, row statuses and an indented tree`() {
        val root = FakeNode(
            className = "android.widget.FrameLayout",
            children = listOf(FakeNode(className = "android.widget.TextView", contentDescription = "For you", isSelected = true, isClickable = true)),
        )
        val strings = AppStrings { _, name -> if (name == "guide_tab_title_for_you") "For you" else null }
        val rows = listOf(
            Surface(
                "row", X_PACKAGE, "row", listOf(Predicate.Node(desc = Text.AppString("guide_tab_title_for_you")),
                    Predicate.Node(desc = Text.AppString("guide_tab_title_following"))),
                SelectorStatus.CURBOX_REELS, KickAction.Back, "test",
            ),
        )
        val dump = ScreenDump.render(
            X_PACKAGE, "com.twitter.app.main.MainActivity", "2026-10-27T12:00", root, strings, surfaces = rows,
        )

        assertTrue(dump, dump.contains("guide_tab_title_for_you = \"For you\""))
        assertTrue(dump, dump.contains("guide_tab_title_following = <missing>"))
        assertTrue(dump, dump.contains("row: UNVERIFIED: ported from Curbox"))
        assertTrue(dump, dump.contains("window_class: com.twitter.app.main.MainActivity"))
        assertTrue(dump, dump.contains("\nFrameLayout | [0,0][1080,2400]\n"))
        assertTrue(dump, dump.contains("\n  TextView | desc=\"For you\" | selected,clickable | [0,0][1080,2400]\n"))
    }

    @Test
    fun `node line includes id and escapes newlines`() {
        val node = FakeNode(className = "a.B", viewId = "android:id/list", text = "two\nlines")
        assertEquals("B | id=android:id/list | text=\"two\\nlines\" | [0,0][1080,2400]", ScreenDump.line(node))
    }

    @Test
    fun `a hidden node is marked, as detectors skip it`() {
        assertEquals("View | hidden | [0,0][1080,2400]", ScreenDump.line(FakeNode(isVisible = false)))
    }

    @Test
    fun `dump without a window says so`() {
        val dump = ScreenDump.render(null, null, "t", null, AppStrings { _, _ -> null })
        assertTrue(dump, dump.contains("(no window content)"))
    }
}
