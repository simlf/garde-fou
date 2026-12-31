package dev.xscrollguard.detect

import dev.xscrollguard.engine.REDDIT_PACKAGE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Intent (the captain's ask, and the approved plan's "tagged posts with no picture pass"): r/drugs
 * and tagged text posts no longer close Reddit; a tagged picture elsewhere, and whatever is not
 * recognised, still does.
 *
 * The phone readings hold tagged text, picture and link posts of r/drugs, in the home feed, on its
 * page in the Card and Compact views and opened. A screen of an unlisted subreddit is one of those
 * with the name changed. No tagged picture post has been recorded in the home feed, so that screen
 * lays a recorded picture block into the recorded text post.
 */
class RedditPostsTest {
    /** The screens were read with r/drugs on the list, which is no longer the default. */
    private val drugsListed = RedditExceptions(setOf("drugs"), textPostsPass = true)
    private val textFeed = FixtureTree.load("reddit/phone_tagged_post")
    private val communityPage = FixtureTree.load("reddit/phone_community")
    private val listedFeed = FixtureTree.load("reddit/phone_home_listed")
    private val textPage = FixtureTree.load("reddit/phone_page_text")
    private val mediaPage = FixtureTree.load("reddit/phone_page_media")
    private val compactPage = FixtureTree.load("reddit/phone_page_compact")
    private val openText = FixtureTree.load("reddit/phone_open_text")
    private val openPicture = FixtureTree.load("reddit/phone_open_picture")
    private val openLink = FixtureTree.load("reddit/phone_open_link")

    private fun FakeNode.edit(change: (FakeNode) -> FakeNode): FakeNode =
        change(copy(children = children.map { it.edit(change) }))

    private fun FakeNode.first(id: String): FakeNode? =
        if (viewId == id) this else children.firstNotNullOfOrNull { it.first(id) }

    /** The community post's blocks: description, header, title, picture, footer. */
    private val picture = checkNotNull(communityPage.first("post_unit")).children[3]

    private fun FakeNode.moved(dy: Int): FakeNode = edit {
        val b = it.bounds
        it.copy(bounds = intArrayOf(b[0], b[1] + dy, b[2], b[3] + dy))
    }

    /** The first post with its top or bottom edge moved, and its description, which covers it. */
    private fun FakeNode.withPostEdges(top: Int? = null, bottom: Int? = null, blocks: List<FakeNode>): FakeNode {
        val post = checkNotNull(first("post_unit"))
        val b = post.bounds
        val edges = intArrayOf(b[0], top ?: b[1], b[2], bottom ?: b[3])
        return edit {
            if (it.viewId == "post_unit" && it.bounds.contentEquals(b)) {
                it.copy(bounds = edges, children = listOf(blocks[0].copy(bounds = edges)) + blocks.drop(1))
            } else {
                it
            }
        }
    }

    /** The first post with [block] laid in before its child [at], the ones from there moved down. */
    private fun FakeNode.withBlock(at: Int, block: FakeNode): FakeNode {
        val post = checkNotNull(first("post_unit"))
        val blocks = post.children
        val height = block.bounds[3] - block.bounds[1]
        val laid = block.moved(blocks[at - 1].bounds[3] - block.bounds[1])
        return withPostEdges(
            bottom = post.bounds[3] + height,
            blocks = blocks.take(at) + laid + blocks.drop(at).map { it.moved(height) },
        )
    }

    /** The first post once its header has left the screen: it now starts at its tag row. */
    private fun FakeNode.scrolledPastHeader(): FakeNode {
        val blocks = checkNotNull(first("post_unit")).children
        return withPostEdges(top = blocks[2].bounds[1], blocks = blocks.take(1) + blocks.drop(2))
    }

    /** The recorded tagged post, with a picture between its title and its footer. */
    private val taggedPictureInFeed = textFeed.withBlock(4, picture)

    /** [this] as the same screen of r/[name]: in the page's name and in a post's sentence. */
    private fun FakeNode.of(name: String): FakeNode = edit {
        it.copy(
            text = it.text?.replace("r/\uFEFFDrugs", "r/\uFEFF$name")?.replace("r/Drugs", "r/$name"),
            contentDescription = it.contentDescription
                ?.replace("From Drugs,", "From $name,")
                ?.replace("Posted in r/Drugs,", "Posted in r/$name,"),
        )
    }

    /** The page with its [n]th post and no other, so that one post alone decides. */
    private fun FakeNode.onlyPost(n: Int): FakeNode {
        val kept = posts()[n].bounds
        fun prune(node: FakeNode): FakeNode = node.copy(
            children = node.children
                .filter { it.viewId != "post_unit" || it.bounds.contentEquals(kept) }
                .map(::prune),
        )
        return prune(this)
    }

    private fun FakeNode.posts(): List<FakeNode> =
        (if (viewId == "post_unit") listOf(this) else emptyList()) + children.flatMap { it.posts() }

    /** The screen with [sentence] on the node that describes each post. */
    private fun FakeNode.said(sentence: String): FakeNode {
        val edges = posts().map { it.bounds }
        return edit { node ->
            val sums = node.childCount == 0 && node.contentDescription != null &&
                edges.any { it.contentEquals(node.bounds) }
            if (sums) node.copy(contentDescription = sentence) else node
        }
    }

    private fun verdict(screen: UiNode, reddit: RedditExceptions = drugsListed) =
        TextSignals.verdict(REDDIT_PACKAGE, screen, reddit)

    /** Closes at once: a screen that only waits to be read again is neither this nor [passes]. */
    private fun closes(screen: UiNode, reddit: RedditExceptions = drugsListed) =
        verdict(screen, reddit) == TextSignals.Verdict.CLOSES

    private fun passes(screen: UiNode, reddit: RedditExceptions = drugsListed) =
        verdict(screen, reddit) == TextSignals.Verdict.PASSES

    @Test
    fun `a tagged text post passes, unless text posts are turned off`() {
        assertTrue(passes(textFeed))
        assertTrue(closes(textFeed, drugsListed.copy(textPostsPass = false)))
    }

    @Test
    fun `an unlisted subreddit's picture or link post closes Reddit, in the feed and on its page`() {
        assertTrue("feed", closes(taggedPictureInFeed))
        assertTrue("link post", closes(mediaPage.onlyPost(0).of("elsewhere")))
        assertTrue("picture post", closes(mediaPage.onlyPost(1).of("elsewhere")))
        assertTrue("compact view", closes(compactPage.of("elsewhere")))
    }

    @Test
    fun `a listed subreddit's page stays open, pictures, links and the Compact view included`() {
        assertTrue(passes(mediaPage.onlyPost(0)))
        assertTrue(passes(mediaPage.onlyPost(1)))
        assertTrue(passes(compactPage))
        assertTrue(passes(mediaPage.of("Drugs"), RedditExceptions(setOf("drugs"))))
    }

    @Test
    fun `a listed subreddit's post passes in the home feed, by the name in its sentence`() {
        val listOnly = RedditExceptions(setOf("drugs"))
        assertTrue(passes(listedFeed, listOnly))
        assertTrue(closes(listedFeed.of("elsewhere"), listOnly))
        val pictureSaying = { sentence: String -> taggedPictureInFeed.onlyPost(0).said(sentence) }
        assertTrue(passes(pictureSaying("From Drugs, Posted 10 hours ago, …")))
        assertTrue("a person's post", closes(pictureSaying("From u/Drugs, Posted 10 hours ago, …")))
    }

    @Test
    fun `on a community page the name in a post's sentence is its author and excuses nothing`() {
        val byDrugs = mediaPage.onlyPost(1).of("elsewhere").said("From Drugs, Posted 9 years ago, …")
        assertTrue(closes(byDrugs))
    }

    @Test
    fun `recorded text posts with a flair pass on an unlisted page, unless text posts are turned off`() {
        val page = textPage.of("elsewhere")
        assertTrue(passes(page))
        assertTrue(closes(page, drugsListed.copy(textPostsPass = false)))
    }

    @Test
    fun `an opened post passes when its subreddit is listed or it is text only`() {
        assertTrue(passes(openPicture))
        assertTrue(passes(openLink))
        assertTrue("picture", closes(openPicture.of("elsewhere")))
        assertTrue("link", closes(openLink.of("elsewhere")))
        assertTrue("text", passes(openText.of("elsewhere")))
        assertTrue("text posts off", closes(openText.of("elsewhere"), RedditExceptions(setOf("drugs"))))
    }

    /** The screen without the nodes [gone] picks, as Reddit drops what the top of the screen cuts off. */
    private fun FakeNode.without(gone: (FakeNode) -> Boolean): FakeNode =
        copy(children = children.filterNot(gone).map { it.without(gone) })

    @Test
    fun `an opened post scrolled past its header is judged the same`() {
        val header = { it: FakeNode -> it.viewId == "post_section_key" && it.first("post_header_info") != null }
        assertTrue(passes(openPicture.without(header)))
        assertTrue(passes(openLink.without(header)))
        assertTrue(closes(openPicture.of("elsewhere").without(header)))
        assertTrue("text", passes(openText.of("elsewhere").without(header)))
        val emptied = openText.of("elsewhere").without { it.viewId == "post_header_info" }
        assertTrue("empty section", passes(emptied))
    }

    @Test
    fun `a listed page stays open while neither of its titles is shown`() {
        val folding = mediaPage.without { it.viewId == "subreddit_toolbar_title" }
        assertTrue(passes(folding))
        assertTrue(closes(folding.of("elsewhere")))
        val behind = checkNotNull(mediaPage.first("subreddit_header_title"))
        val twoNames = folding.of("elsewhere").let { it.copy(children = it.children + behind) }
        assertTrue("two names", closes(twoNames))
    }

    @Test
    fun `a text post whose header Reddit has dropped passes on an unlisted page`() {
        val dropped = textPage.of("elsewhere").onlyPost(0).let { page ->
            val header = page.posts()[0].children[1]
            page.without { it.viewId == null && it.bounds.contentEquals(header.bounds) }
        }
        assertTrue(passes(dropped))
    }

    @Test
    fun `an opened post's subreddit is read from the top bar only`() {
        val title = checkNotNull(openPicture.first("title_text"))
        fun FakeNode.withTitleInPage(text: String) = edit {
            if (it.viewId != "post_detail_section_column") return@edit it
            it.copy(children = it.children + title.copy(text = text))
        }
        assertTrue(passes(openPicture.withTitleInPage("Related posts")))
        assertTrue(closes(openPicture.of("elsewhere").withTitleInPage("r/Drugs")))
    }

    /** Intent: a tagged text post passes. The recording is the screen that closed Reddit mid-slide. */
    @Test
    fun `text posts read while the list slides pass`() {
        val sliding = FixtureTree.load("reddit/phone_page_sliding")
        assertTrue(passes(sliding, RedditExceptions(emptySet(), textPostsPass = true)))
    }

    /** Intent: scrolling a list of tagged text posts keeps Reddit open. Recorded as they closed it. */
    @Test
    fun `text posts read out of place while the list scrolls wait for it to be still`() {
        for (name in listOf("phone_page_scrolling", "phone_page_flinging")) {
            val moving = FixtureTree.load("reddit/$name")
            assertEquals(name, TextSignals.Verdict.CLOSES_IF_STILL, verdict(moving, RedditExceptions(emptySet(), true)))
        }
    }

    /**
     * The screen as a moving list answers it: each block once, which is how its tag is found, then
     * what [later] makes of it, null for a refusal.
     */
    private class Moving(
        private val node: UiNode,
        private val later: (parent: UiNode, index: Int, child: UiNode) -> UiNode?,
        private val asked: MutableSet<Pair<UiNode, Int>> = mutableSetOf(),
    ) : UiNode by node {
        override fun child(index: Int): UiNode? {
            val child = node.child(index) ?: return null
            val answer = if (asked.add(node to index)) child else later(node, index, child)
            return answer?.let { Moving(it, later, asked) }
        }
    }

    private fun refusing(screen: UiNode, lost: IntRange, of: String = "post_unit") =
        Moving(screen, { parent, index, child -> child.takeUnless { parent.viewId == of && index in lost } })

    /** Intent: scrolling a list of tagged text posts keeps Reddit open. The phone answered 0 or 3 of 6 blocks. */
    @Test
    fun `a post whose tag row cannot be read back waits for a still screen`() {
        val waits = TextSignals.Verdict.CLOSES_IF_STILL
        val unlisted = RedditExceptions(emptySet(), textPostsPass = true)
        assertEquals("none read", waits, verdict(refusing(textFeed, 0..5), unlisted))
        // With its name read, only the refused tag row can hold the closure back.
        val named = textFeed.said("From elsewhere, Posted 1 day ago, …")
        assertEquals("sentence read", waits, verdict(refusing(named, 1..3), unlisted))
        assertEquals("text posts off", waits, verdict(refusing(textFeed, 0..5), RedditExceptions(setOf("drugs"))))
    }

    /** Intent: tagged text posts pass everywhere. An opened post's sections are a lazy list's too. */
    @Test
    fun `an opened post with a section that cannot be read waits for a still screen`() {
        // Below the tag: with the tag read, only the refusal can hold the closure back.
        val flung = refusing(openText.of("elsewhere"), 0..0, of = "post_content")
        assertEquals(TextSignals.Verdict.CLOSES_IF_STILL, verdict(flung))
    }

    /** Intent: tagged text posts pass everywhere. A scrolled post's column answers without its first sections. */
    @Test
    fun `an opened post whose tag section has scrolled off waits for a still screen`() {
        val scrolled = Moving(openText.of("elsewhere"), { _, _, child ->
            if (child !is FakeNode || child.viewId != "post_detail_section_column") return@Moving child
            val tags = child.children.indexOfFirst { it.first("content_tags") != null }
            child.copy(children = child.children.drop(tags + 1))
        })
        assertEquals(TextSignals.Verdict.CLOSES_IF_STILL, verdict(scrolled))
    }

    /** Intent: tagged text posts pass everywhere. The tag row is still answered, above the screen by then. */
    @Test
    fun `a feed post whose tag row has scrolled off waits for a still screen`() {
        val scrolled = Moving(textFeed, { _, _, child ->
            if (child !is FakeNode || child.viewId != "post_content_tag_row") child
            else child.copy(bounds = intArrayOf(42, -60, 164, -18))
        })
        assertEquals(TextSignals.Verdict.CLOSES_IF_STILL, verdict(scrolled))
    }

    /** Intent: a listed subreddit's post never closes Reddit. The first block is the sentence that names it. */
    @Test
    fun `a home feed post whose sentence cannot be read waits for a still screen`() {
        val post = taggedPictureInFeed.onlyPost(0).said("From Drugs, Posted 10 hours ago, …")
        assertEquals(TextSignals.Verdict.CLOSES_IF_STILL, verdict(refusing(post, 0..0)))
    }

    /** Intent: a tagged picture of an unlisted subreddit closes Reddit, moving or not. */
    @Test
    fun `a picture block closes without waiting`() {
        // Alone on the page: the link post beside it closes Reddit by itself.
        assertTrue(closes(mediaPage.onlyPost(1).of("elsewhere"), RedditExceptions(emptySet(), true)))
    }

    /** A page as a moving sheet or notice leaves it: its posts are read, neither of its titles is. */
    private fun FakeNode.unnamed() = without { it.viewId in setOf("subreddit_header_title", "subreddit_toolbar_title") }

    private fun read(screen: UiNode, pages: PageMemory, nowMs: Long, reddit: RedditExceptions = drugsListed) =
        TextSignals.verdict(REDDIT_PACKAGE, screen, reddit, pages, nowMs)

    /** Intent: an allowed subreddit never closes Reddit. It did on the phone, with a sheet opening. */
    @Test
    fun `a listed page keeps its name while a sheet hides its titles`() {
        val pages = PageMemory()
        assertEquals(TextSignals.Verdict.PASSES, read(mediaPage, pages, 0))
        assertEquals(TextSignals.Verdict.PASSES, read(mediaPage.unnamed(), pages, 1_000))
        assertEquals("held no longer", TextSignals.Verdict.CLOSES_IF_UNNAMED, read(mediaPage.unnamed(), pages, 2_001))
    }

    /** Intent: a tagged picture of an unlisted subreddit closes Reddit, sheet or notice included. */
    @Test
    fun `a name held from an allowed page excuses no other page`() {
        val pages = PageMemory()
        val elsewhere = mediaPage.of("elsewhere")
        read(mediaPage, pages, 0)
        assertEquals("its own title", TextSignals.Verdict.CLOSES, read(elsewhere, pages, 100))
        assertEquals("its titles gone", TextSignals.Verdict.CLOSES, read(elsewhere.unnamed(), pages, 200))
        read(mediaPage, pages, 300)
        assertEquals("home feed", TextSignals.Verdict.CLOSES, read(taggedPictureInFeed, pages, 400))
        // An unlisted page is read between the two, with no tagged post on it.
        read(elsewhere.without { it.viewId == "post_unit" }, pages, 500)
        assertEquals("no tag between", TextSignals.Verdict.CLOSES, read(elsewhere.unnamed(), pages, 600))
    }

    @Test
    fun `a person's page replaces the name held`() {
        val pages = PageMemory()
        read(mediaPage, pages, 0)
        val person = mediaPage.edit { if (it.text?.startsWith("r/") == true) it.copy(text = "u/someone") else it }
        read(person.without { it.viewId == "post_unit" }, pages, 100)
        assertEquals(TextSignals.Verdict.CLOSES, read(mediaPage.unnamed(), pages, 200))
    }

    @Test
    fun `an opened picture post waits for its page's name, then is judged by it`() {
        fun FakeNode.nameless() = without { it.viewId == "title_text" }
        val elsewhere = openPicture.of("elsewhere")
        assertEquals(
            listOf(LabelReading.Action.READ_AGAIN, LabelReading.Action.PASS),
            reads(600, openPicture.nameless(), openPicture),
        )
        assertEquals(
            listOf(LabelReading.Action.READ_AGAIN, LabelReading.Action.CLOSE),
            reads(100, elsewhere.nameless(), elsewhere),
        )
    }

    /** Reads [screens] one after another, each [apartMs] after the last. */
    private fun reads(apartMs: Long, vararg screens: FakeNode, scroll: Boolean = false): List<LabelReading.Action> {
        var now = 0L
        val labels = LabelReading { now }
        return screens.map {
            if (scroll) labels.onScroll()
            now += apartMs
            labels.read(REDDIT_PACKAGE, it, drugsListed)
        }
    }

    /** Intent: an unlisted picture closes Reddit. Its page's name may stay unread for about a second. */
    @Test
    fun `a picture whose page stays unnamed closes at the next read, scrolled or not`() {
        val nameless = mediaPage.of("elsewhere").unnamed()
        val closing = listOf(LabelReading.Action.READ_AGAIN, LabelReading.Action.CLOSE)
        assertEquals("still", closing, reads(600, nameless, nameless))
        assertEquals("scrolled", closing, reads(600, nameless, nameless, scroll = true))
    }

    @Test
    fun `leaving Reddit forgets the page's name`() {
        var now = 0L
        val labels = LabelReading { now }
        labels.read(REDDIT_PACKAGE, mediaPage, drugsListed)
        labels.onFront("com.instagram.android")
        now = 100
        assertEquals(LabelReading.Action.READ_AGAIN, labels.read(REDDIT_PACKAGE, mediaPage.unnamed(), drugsListed))
    }

    @Test
    fun `room taller than a header above the tag closes Reddit`() {
        val page = textPage.of("elsewhere").onlyPost(0)
        val post = page.posts()[0]
        val header = post.children[1]
        val below = post.children.filter { it !== header }.map {
            if (it.bounds.contentEquals(post.bounds)) it else it.moved(600)
        }
        val roomy = page.withPostEdges(bottom = post.bounds[3] + 600, blocks = below)
        assertEquals(TextSignals.Verdict.CLOSES_IF_STILL, verdict(roomy))
    }

    @Test
    fun `an opened text post with anything new in it closes Reddit`() {
        val unlisted = openText.of("elsewhere")
        val inBody = unlisted.edit {
            if (it.viewId == "formatted_fbp_body") it.copy(children = it.children + picture) else it
        }
        assertTrue("a picture in the body", closes(inBody))
        val newSection = unlisted.edit {
            if (it.viewId == "post_flairs") it.copy(viewId = "post_gallery") else it
        }
        assertTrue("a new section", closes(newSection))
    }

    @Test
    fun `a post that only talks about NSFW is not tagged`() {
        val untagged = communityPage.said("From someone, Posted 1 day ago, Is this NSFW, or not, …")
        assertTrue(passes(untagged, RedditExceptions()))
    }

    @Test
    fun `the mature community dialog passes and a mature profile's closes`() {
        // Intent: the user chose to let the notice through, as it names no community.
        assertTrue(passes(FixtureTree.load("reddit/phone_gate_community")))
        assertTrue(closes(FixtureTree.load("reddit/phone_gate_profile")))
    }

    @Test
    fun `a tag outside a post of the recorded screens closes Reddit`() {
        val renamed = { from: String, to: String -> textFeed.edit { if (it.viewId == from) it.copy(viewId = to) else it } }
        assertTrue("an ad", closes(renamed("post_unit", "promoted_post_unit")))
        assertTrue("another screen", closes(renamed("home_screen_surface", "post_detail_surface")))
    }

    @Test
    fun `a block the post has not shown before closes Reddit`() {
        assertTrue(closes(textFeed.withBlock(4, picture.copy(viewId = "post_gallery"))))
    }

    @Test
    fun `room that no block accounts for closes Reddit`() {
        val room = picture.bounds[3] - picture.bounds[1]
        val post = checkNotNull(textFeed.first("post_unit"))
        val blocks = post.children
        val footerMoved = blocks.dropLast(1) + blocks.last().moved(room)
        val waits = TextSignals.Verdict.CLOSES_IF_STILL
        val above = textFeed.withPostEdges(bottom = post.bounds[3] + room, blocks = footerMoved)
        assertEquals("above the footer", waits, verdict(above))
        val below = textFeed.withPostEdges(bottom = post.bounds[3] + room, blocks = blocks.dropLast(1))
        assertEquals("below the title", waits, verdict(below))
    }

    /** The recorded community page with the recorded tagged text post in its post's place, moved down by [dy]. */
    private fun textPostOnPage(dy: Int): FakeNode {
        val there = checkNotNull(communityPage.first("post_unit")).bounds
        val post = checkNotNull(textFeed.first("post_unit"))
        val lay = post.moved(there[1] - post.bounds[1] + dy)
        return communityPage.edit { if (it.viewId == "post_unit" && it.bounds.contentEquals(there)) lay else it }
    }

    @Test
    fun `a tagged text post cut by an edge of the screen passes`() {
        val screen = communityPage.bounds
        val there = checkNotNull(communityPage.first("post_unit")).bounds
        val blocks = checkNotNull(textFeed.first("post_unit")).children
        val top = blocks.first().bounds[1]
        val footerBelow = screen[3] - there[1] - (blocks.last().bounds[1] - top)
        assertTrue("bottom", passes(textPostOnPage(footerBelow)))
        val headerAbove = screen[1] - there[1] - (blocks[1].bounds[3] - top)
        assertTrue("top", passes(textPostOnPage(headerAbove)))
    }

    @Test
    fun `a picture Reddit marks hidden still counts`() {
        assertTrue(closes(textFeed.withBlock(4, picture.copy(isVisible = false))))
    }

    @Test
    fun `with the header scrolled away the picture is not taken for the title`() {
        assertTrue(closes(taggedPictureInFeed.scrolledPastHeader()))
        assertTrue(passes(textFeed.scrolledPastHeader()))
    }

    @Test
    fun `a name is read without r slash, case or Reddit's invisible mark`() {
        assertEquals("drugs", subredditName("r/\uFEFFDrugs"))
        assertEquals("drugs", subredditName("  /r/DRUGS "))
        assertEquals("ask_science", subredditName("Ask_Science"))
        assertNull(subredditName("a"))
        assertNull(subredditName("two words"))
        assertNull(subredditName("r/"))
    }
}
