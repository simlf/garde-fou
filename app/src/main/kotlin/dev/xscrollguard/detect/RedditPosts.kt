package dev.xscrollguard.detect

/** What the user lets past Reddit's NSFW tag. The default lets nothing past. */
data class RedditExceptions(
    /** Names as [subredditName] gives them. */
    val allowed: Set<String> = emptySet(),
    val textPostsPass: Boolean = false,
) {
    companion object {
        /** What the app starts with. */
        val DEFAULT = RedditExceptions(textPostsPass = true)
    }
}

/** "r/Drugs", as Reddit writes it with an invisible U+FEFF, and "drugs" are one name. Null when it is none. */
fun subredditName(written: String): String? =
    written.replace("\uFEFF", "").trim().lowercase().removePrefix("/").removePrefix("r/")
        .takeIf { SUBREDDIT_NAME.matches(it) }

private val SUBREDDIT_NAME = Regex("[a-z0-9_]{2,21}")

/** What a post's blocks show. */
internal enum class PostRead {
    TEXT,
    /** Text blocks only, but not where a still screen puts them. */
    ODD_PLACE,
    /** Not all of it could be read, and what was read does not show what it is. */
    UNREAD,
    /** A block that no text post has, or no tag row. */
    OTHER,
}

/** What a page's title says: [subreddit] is null for a page that is not one subreddit's. */
internal data class PageName(val subreddit: String?)

/**
 * Reads Reddit's posts to tell which NSFW tags may pass. Only what a recorded screen has shown is
 * trusted: a post of the home feed, of a community page or opened on its own.
 */
internal object RedditPosts {
    const val POST = "post_unit"
    const val OPEN_POST = "post_detail_section"
    /** One opened post's page: its app bar and its post. The pages beside it are swiped to. */
    const val OPEN_PAGE = "post_detail_scaffold"
    private const val OPEN_BAR = "post_detail_app_bar"
    private const val OPEN_BAR_TITLE = "title_text"
    private const val OPEN_TAGS = "content_tags"
    const val HOME_FEED = "home_screen_surface"
    const val COMMUNITY_FEED = "subreddit_screen_surface"
    /** The page's name, in its header and then, once that has scrolled away, in its toolbar. */
    val COMMUNITY_TITLES = setOf("subreddit_header_title", "subreddit_toolbar_title")
    private const val FLAIR = "flair_box"
    private const val OPEN_COLUMN = "post_detail_section_column"
    private const val OPEN_SECTION = "post_section_key"
    private val OPEN_TEXT_SECTIONS = setOf("post_header_info", "content_tags", "post_title", "post_flairs")
    private const val OPEN_CONTENT = "post_content"
    private const val OPEN_SELF_CONTENT = "post_self_content"
    private const val OPEN_BODY = "formatted_fbp_body"
    private val VOTE_BAR = Regex("[0-9.,kKmM]+ votes?, .*")

    /** A home feed post's sentence starts with its subreddit; on a community page, with its author. */
    private val HOME_FROM = Regex("^From ([^, ]+), Posted .*")

    /**
     * Where a link post and the Compact view write the tag: in the post's sentence only, their tag
     * having no id of its own. Held to its place after the time, so a title that mentions NSFW
     * further on does not count.
     */
    private val TAGGED_SENTENCE =
        Regex("^From [^,]+, Posted (?:Now|[^,]+ ago), (?:Link domain: [^,]+, )?NSFW, .*", RegexOption.DOT_MATCHES_ALL)
    private const val TAG_ROW = "post_content_tag_row"
    private const val HEADER = "post_header"
    private const val PREVIEW = "post_preview_text"
    private const val FOOTER = "post_footer"
    /** Pixels between a post's blocks on the Pixel 6a: 11 at most in the recordings, plus rounding. */
    private const val MAX_GAP = 16
    /** Pixels from a post's top to its tag row: 111 on the recorded screens, plus larger text. */
    private const val MAX_HEADER_ROOM = 170

    /** True when [node] is the sentence of [post] and it says the post is tagged. */
    fun saysTagged(node: UiNode, post: UiNode): Boolean =
        post.viewId == POST && node.summarises(post) &&
            TAGGED_SENTENCE.matches(node.contentDescription.orEmpty())

    /**
     * The blocks of [post] that can be read: Reddit can refuse some while its list is flung. A feed
     * post is asked once, so that its name and its layout are judged from the same answers.
     */
    fun blocksOf(post: UiNode): List<UiNode> = post.children()

    /** The subreddit a home feed [post] says it is from, or null, as for a post from a person. */
    fun fromInHomeFeed(post: UiNode, children: List<UiNode>): String? = children
        .firstOrNull { it.summarises(post) }
        ?.let { HOME_FROM.matchEntire(it.contentDescription.orEmpty().replace('\n', ' ')) }
        ?.let { subredditName(it.groupValues[1]) }

    /**
     * The subreddit of an opened post's [page], from its app bar: Reddit keeps that title, marked
     * hidden until the post's header is gone, while it drops the header as the screen cuts it off.
     * Only "r/" names count, not a person's page. Null when no title can be read.
     */
    fun fromOfOpenPage(page: UiNode): PageName? = page.descendants()
        .firstOrNull { it.viewId == OPEN_BAR }
        ?.descendants()?.firstOrNull { it.viewId == OPEN_BAR_TITLE }
        ?.let { title -> pageName(listOf(title.text?.takeIf { it.startsWith("r/") })) }

    /** What the [titles] read on one page say, or null when none was read: two that disagree name no page. */
    fun pageName(titles: List<String?>): PageName? =
        if (titles.isEmpty()) null else PageName(titles.map { it?.let(::subredditName) }.toSet().singleOrNull())

    /**
     * [PostRead.TEXT] when an opened [post] shows its header, tag, title, flair, written body and votes
     * at most. A section or a part of the body that no recording has shown fails.
     */
    fun readOpen(post: UiNode): PostRead {
        var unread = false
        val answered = { node: UiNode -> node.children().also { if (it.size < node.childCount) unread = true } }
        val text = isOpenTextOnly(post, answered) { unread = true }
        return when {
            text -> PostRead.TEXT
            unread -> PostRead.UNREAD
            else -> PostRead.OTHER
        }
    }

    private fun isOpenTextOnly(post: UiNode, children: (UiNode) -> List<UiNode>, unread: () -> Unit): Boolean {
        val column = children(post).singleOrNull()?.takeIf { it.viewId == OPEN_COLUMN } ?: return false
        // The header's section is left empty, or goes, once the screen's top has cut it off.
        val sections = children(column)
        val tags = sections.indexOfFirst { section -> children(section).any { it.viewId == OPEN_TAGS } }
        // The tag was just found in this post, so a column without its section has scrolled since.
        if (tags < 0) {
            unread()
            return false
        }
        return sections.filterIndexed { i, section -> i > tags || section.childCount > 0 }.all { section ->
            val part = children(section).singleOrNull() ?: return@all false
            section.viewId == OPEN_SECTION && when (part.viewId) {
                in OPEN_TEXT_SECTIONS -> true
                OPEN_CONTENT -> isWritten(part, children)
                null -> part.contentDescription?.let(VOTE_BAR::matches) == true
                else -> false
            }
        }
    }

    private fun isWritten(content: UiNode, children: (UiNode) -> List<UiNode>): Boolean {
        val self = children(content).singleOrNull()?.takeIf { it.viewId == OPEN_SELF_CONTENT } ?: return false
        val body = children(self).singleOrNull()?.takeIf { it.viewId == OPEN_BODY } ?: return false
        return body.descendants().all { it.className?.endsWith("TextView") == true }
    }

    private fun UiNode.children(): List<UiNode> = (0 until childCount).mapNotNull(::child)

    private fun UiNode.descendants(): Sequence<UiNode> =
        children().asSequence().flatMap { sequenceOf(it) + it.descendants() }

    /**
     * What the titles of the page under [root] say. Neither title need be on screen while the header
     * folds away, so hidden ones count too.
     */
    fun community(root: UiNode, maxNodes: Int): PageName? {
        val queue = ArrayDeque<UiNode>().apply { add(root) }
        val titles = mutableListOf<String?>()
        var visited = 0
        while (queue.isNotEmpty() && visited < maxNodes) {
            val node = queue.removeFirst()
            visited++
            if (node.viewId in COMMUNITY_TITLES) titles += node.text
            for (i in 0 until node.childCount) node.child(i)?.let(queue::add)
        }
        return pageName(titles)
    }

    /**
     * [PostRead.TEXT] when [post] shows its header, tag row, title, flair, text preview and footer at most. The header
     * and the title carry no id, so they are told by where they are: the header inset, above the tag
     * row, and the title first below it, across the post. A picture, video or anything new fails as
     * one block more, or as room in the post that no block accounts for, bar the room of a header
     * Reddit has dropped because the screen's top cuts it off. A thumbnail drawn inside the title's
     * own block would not be seen: no such post has been recorded.
     *
     * What a block is can be trusted on any read. Where it sits cannot while the list moves: Android
     * reads the blocks one after the other, so they overlap or leave room that is not there. A post
     * that fails by place only is therefore [PostRead.ODD_PLACE], to be read again once still.
     */
    fun read(post: UiNode, children: List<UiNode>, screen: IntArray): PostRead {
        // Mid-slide the blocks agree with the summary's place, not with the post's.
        val edges = children.firstOrNull { it.summarises(post) }?.bounds ?: post.bounds
        // Blocks Reddit marks hidden count too: it does so to some that are drawn.
        val blocks = children
            .filter { it.hasArea() && it.overlaps(screen) }
            .filterNot { it.summarises(post) }
        val tagRow = blocks.indexOfFirst { it.viewId == TAG_ROW }
        // The tag was just found in this post: a tag row refused, or answered off the screen, means the
        // post moved. A post that never had one, as in the Compact view, is judged at once.
        if (tagRow < 0) {
            val moved = children.size < post.childCount || children.any { it.viewId == TAG_ROW }
            return if (moved) PostRead.UNREAD else PostRead.OTHER
        }

        val above = blocks.take(tagRow)
        val headerOnly = above.size <= 1 && above.all {
            it.viewId == HEADER || (it.viewId == null && it.childCount == 0)
        }
        var titles = 0
        val textBelow = blocks.drop(tagRow + 1).all {
            when (it.viewId) {
                FOOTER, FLAIR -> true
                PREVIEW -> it.childCount == 0
                null -> ++titles == 1 && it.childCount == 0
                else -> false
            }
        }
        val visibleTop = maxOf(edges[1], screen[1])
        val first = blocks.first().bounds[1]
        val headerDropped = above.isEmpty() && first - visibleTop <= MAX_HEADER_ROOM
        val top = if (headerDropped) first else visibleTop
        if (!headerOnly || !textBelow) return PostRead.OTHER
        val inPlace = above.all { it.viewId == HEADER || it.bounds[0] > edges[0] } &&
            blocks.drop(tagRow + 1).all { it.viewId != null || (it.bounds[0] == edges[0] && it.bounds[2] == edges[2]) } &&
            fill(blocks, top, minOf(edges[3], screen[3]))
        return if (inPlace) PostRead.TEXT else PostRead.ODD_PLACE
    }

    /**
     * True when [blocks] follow one another down the part of the post on screen. A post runs past the
     * screen's edges with its full height, while its blocks wholly off screen are not judged.
     */
    private fun fill(blocks: List<UiNode>, top: Int, bottom: Int): Boolean {
        var reached = top
        for (block in blocks) {
            if (block.bounds[1] - reached > MAX_GAP) return false
            reached = maxOf(reached, block.bounds[3])
        }
        return bottom - reached <= MAX_GAP
    }

    /** The node that covers the whole post and describes it in one sentence. */
    private fun UiNode.summarises(post: UiNode): Boolean {
        val said = contentDescription ?: return false
        // While Reddit slides or presses a list, the node is read pixels off the post it covers, so
        // its sentence tells it too.
        return childCount == 0 && (
            HOME_FROM.matches(said.replace('\n', ' ')) ||
                bounds[1] <= post.bounds[1] && bounds[3] >= post.bounds[3]
            )
    }

    private fun UiNode.hasArea(): Boolean = bounds[2] > bounds[0] && bounds[3] > bounds[1]
}
