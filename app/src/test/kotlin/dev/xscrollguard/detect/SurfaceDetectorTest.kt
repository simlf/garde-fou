package dev.xscrollguard.detect

import dev.xscrollguard.engine.GuardedApps
import dev.xscrollguard.engine.REDDIT_PACKAGE
import dev.xscrollguard.engine.ReelApps
import dev.xscrollguard.engine.X_PACKAGE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Intent: x-scroll-guard v1's For You kick-out stays (For You switches to Following), as the daily
 * reels allowance work asked, and works on the X layout the phone check read.
 */
class SurfaceDetectorTest {
    private val noStrings = AppStrings { _, _ -> null }
    private val detector = SurfaceDetector(noStrings)
    private val forYou = FixtureTree.load("x/phone_home")

    /** A table of one row, for the matching rules no shipped row uses at the moment. */
    private fun table(predicate: Predicate) = listOf(
        Surface("row", X_PACKAGE, "row", listOf(predicate), SelectorStatus.DEVICE_VERIFIED, KickAction.Back, "test"),
    )

    /** The same screen with the Following tab selected: the For You tab's wrapper loses its flag. */
    private fun FakeNode.followingSelected(): FakeNode {
        val names = children.map { it.contentDescription }
        return copy(
            isSelected = when {
                "Pour vous" in names -> false
                "Abonnements" in names -> true
                else -> isSelected
            },
            children = children.map { it.followingSelected() },
        )
    }

    @Test
    fun `X For You is detected when its tab is selected over the timeline`() {
        assertEquals("x.for_you", detector.detect(X_PACKAGE, null, forYou)?.id)
    }

    @Test
    fun `X Following is not a forbidden surface`() {
        assertNull(detector.detect(X_PACKAGE, null, forYou.followingSelected()))
    }

    @Test
    fun `a missing app string never matches`() {
        val rows = table(Predicate.Node(desc = Text.AppString("title")))
        val root = FakeNode(contentDescription = "Title")
        assertNull(SurfaceDetector(noStrings, rows).detect(X_PACKAGE, null, root))
        assertEquals("row", SurfaceDetector(AppStrings { _, _ -> "Title" }, rows).detect(X_PACKAGE, null, root)?.id)
    }

    @Test
    fun `the For You redirect target is the Following tab`() {
        val click = Surfaces.byId("x.for_you")!!.action as KickAction.Click
        assertEquals("Abonnements", detector.find(click.target, X_PACKAGE, forYou)?.contentDescription)
    }

    @Test
    fun `literal text matches ignoring case`() {
        val rows = table(Predicate.Node(desc = Text.Literal("Video", "Vidéo")))
        val root = FakeNode(children = listOf(FakeNode(contentDescription = "vidéo")))
        assertEquals("row", SurfaceDetector(noStrings, rows).detect(X_PACKAGE, null, root)?.id)
    }

    @Test
    fun `window class predicates match on a fragment of the class name`() {
        val rows = SurfaceDetector(noStrings, table(Predicate.WindowClass("Player")))
        assertEquals("row", rows.detect(X_PACKAGE, "com.example.VideoPlayerActivity", FakeNode())?.id)
        assertNull(rows.detect(X_PACKAGE, "com.example.MainActivity", FakeNode()))
        assertNull(rows.detect(X_PACKAGE, null, FakeNode()))
    }

    @Test
    fun `surfaces of one app never match another`() {
        assertNull(detector.detect(REDDIT_PACKAGE, null, forYou))
    }

    @Test
    fun `search stops at the node limit`() {
        val deep = (1..50).fold(FakeNode(viewId = "target")) { child, _ -> FakeNode(children = listOf(child)) }
        assertTrue(SurfaceDetector(noStrings, maxNodes = 100).find(Predicate.Node(id = "target"), X_PACKAGE, deep) != null)
        assertNull(SurfaceDetector(noStrings, maxNodes = 10).find(Predicate.Node(id = "target"), X_PACKAGE, deep))
    }

    @Test
    fun `the table is well formed`() {
        val ids = Surfaces.all.map { it.id }
        assertEquals(ids.distinct(), ids)
        val guarded = (GuardedApps.defaults.map { it.packageName } + ReelApps.all.map { it.packageName }).toSet()
        for (s in Surfaces.all) {
            assertTrue(s.id, s.packageName in guarded)
            assertTrue(s.id, s.match.isNotEmpty())
            assertTrue(s.id, s.note.isNotBlank())
        }
    }

    @Test
    fun `app string names are listed for dumps`() {
        val rows = table(Predicate.Node(desc = Text.AppString("title")))
        assertEquals(listOf("title"), Surfaces.appStringNames(X_PACKAGE, rows))
        assertEquals(emptyList<String>(), Surfaces.appStringNames(REDDIT_PACKAGE, rows))
    }
}
