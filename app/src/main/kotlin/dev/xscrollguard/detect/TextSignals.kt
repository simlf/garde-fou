package dev.xscrollguard.detect

import dev.xscrollguard.engine.REDDIT_PACKAGE
import dev.xscrollguard.engine.X_PACKAGE

/**
 * The adult-content labels Reddit and X write on screen themselves, read from the layout with no
 * picture and no model.
 *
 * Seen on the phone: Reddit's NSFW tag and its mature-content dialog of a profile (in English), and
 * X's notice on a hidden post (in French). X's English wording is not verified.
 * A label is matched one node at a time, against the whole node or its start, so a post that merely
 * talks about NSFW, being 18 or sensitive content does not match.
 * Reddit's tag on a post is the one label that may pass, as [RedditExceptions] says. A link post and
 * the Compact view carry it in the post's sentence, which [RedditPosts] reads.
 * The dialog of a mature community is no label here: it names no community, so closing on it would
 * close an allowed one too. What it covers is judged once it is gone.
 */
object TextSignals {
    private class Rules(
        /** The node has one of these view ids, whatever it says. */
        val ids: List<String> = emptyList(),
        /** The whole node is one of these. */
        val exact: List<String> = emptyList(),
        /** The node starts with one of these. */
        val prefixes: List<String> = emptyList(),
    ) {
        fun matches(label: String): Boolean =
            label.trimEnd('.', '?', '!', ' ') in exact || prefixes.any(label::startsWith)
    }

    private val rules = mapOf(
        REDDIT_PACKAGE to Rules(
            // The tag by its id: "NSFW" alone is also something people write as a comment.
            ids = listOf("contentTag_label_nsfw"),
            exact = listOf(
                "this profile contains mature content",
            ),
        ),
        X_PACKAGE to Rules(
            exact = listOf(
                "avertissement sur le contenu : contenu explicite",
                "x a marqué ce post pour indiquer qu'il comporte du contenu cru",
                // Short warnings that people also type to start a post, so only the whole label counts.
                "this media may contain sensitive content",
                "this media may contain sensitive material",
                "this post may contain sensitive content",
                "this post may contain sensitive material",
                "content warning: adult content",
                "content warning: nudity",
                "content warning: sensitive content",
            ),
            // Prefixes, because X's own setting "Display media that may contain sensitive content"
            // holds the same words as the notice.
            prefixes = listOf(
                "the following media includes potentially sensitive content",
                "the following media may contain sensitive content",
            ),
        ),
    )

    private const val MAX_LABEL_LENGTH = 160
    private const val MAX_NODES = 3_000

    /** A node still to read, and what the nodes above it say about a tag found on it. */
    private class Pending(
        val node: UiNode,
        /** The feed it is in, one of the two that have been recorded. */
        val feed: String? = null,
        val post: UiNode? = null,
        val openPage: UiNode? = null,
    )

    /** What the labels on a screen ask for. */
    enum class Verdict {
        PASSES,
        /** Closes only if it still asks once the screen is still: see [PostRead.ODD_PLACE] and [PostRead.UNREAD]. */
        CLOSES_IF_STILL,
        /** As [CLOSES], but the page's name could not be read: it is read again once before it closes. */
        CLOSES_IF_UNNAMED,
        CLOSES,
    }

    /**
     * What the adult-content labels of [packageName] on screen under [root] ask for. [pages] keeps the
     * page's name from one read, made at [nowMs], to the next.
     */
    fun verdict(
        packageName: String,
        root: UiNode,
        reddit: RedditExceptions = RedditExceptions(),
        pages: PageMemory = PageMemory(),
        nowMs: Long = 0,
    ): Verdict {
        val wanted = rules[packageName] ?: return Verdict.PASSES
        val screen = root.bounds
        // Held as soon as it is read: a closure can end the walk before the titles it met are remembered.
        val community by lazy { RedditPosts.community(root, MAX_NODES)?.also { pages.remember(it, nowMs) } }
        fun judgeRead(read: PostRead, textPostsPass: Boolean) = when {
            // Before the switch: a listed subreddit's post may be one that could not be read.
            read == PostRead.UNREAD -> Verdict.CLOSES_IF_STILL
            !textPostsPass || read == PostRead.OTHER -> Verdict.CLOSES
            read == PostRead.TEXT -> Verdict.PASSES
            else -> Verdict.CLOSES_IF_STILL
        }
        fun unlessUnnamed(asked: Verdict, unnamed: Boolean) =
            if (unnamed && asked == Verdict.CLOSES) Verdict.CLOSES_IF_UNNAMED else asked
        fun judge(tag: Pending): Verdict {
            val post = tag.post ?: return Verdict.CLOSES
            if (post.viewId == RedditPosts.OPEN_POST) {
                val page = tag.openPage?.let(RedditPosts::fromOfOpenPage)
                if (page?.subreddit in reddit.allowed) return Verdict.PASSES
                return unlessUnnamed(judgeRead(RedditPosts.readOpen(post), reddit.textPostsPass), page == null)
            }
            val children = RedditPosts.blocksOf(post)
            val inHomeFeed = tag.feed != RedditPosts.COMMUNITY_FEED
            val page = if (inHomeFeed) null else community ?: pages.recall(nowMs)
            val from = if (inHomeFeed) RedditPosts.fromInHomeFeed(post, children) else page?.subreddit
            if (from in reddit.allowed) return Verdict.PASSES
            // The sentence that names it may be among the refused blocks.
            val nameUnread = inHomeFeed && from == null && children.size < post.childCount
            val read = if (nameUnread) PostRead.UNREAD else RedditPosts.read(post, children, screen)
            return unlessUnnamed(judgeRead(read, reddit.textPostsPass), !inHomeFeed && page == null)
        }

        val queue = ArrayDeque<Pending>().apply { add(Pending(root)) }
        var visited = 0
        var found = Verdict.PASSES
        val titles = mutableListOf<String?>()
        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val next = queue.removeFirst()
            val node = next.node
            visited++
            if (node.viewId in RedditPosts.COMMUNITY_TITLES) titles += node.text
            val said = listOfNotNull(node.text, node.contentDescription).any {
                // X puts no-break spaces before French colons and after its own name.
                val label = it.replace('\u00a0', ' ').replace('\u202f', ' ').trim().lowercase()
                label.length <= MAX_LABEL_LENGTH && wanted.matches(label)
            }
            val tagged = node.viewId in wanted.ids ||
                (packageName == REDDIT_PACKAGE && next.post != null && RedditPosts.saysTagged(node, next.post))
            if ((said || tagged) && node.isOnScreen(screen)) {
                val asked = if (said) Verdict.CLOSES else judge(next)
                if (asked == Verdict.CLOSES) return asked
                found = maxOf(found, asked)
            }
            val feed = node.viewId?.takeIf { it == RedditPosts.HOME_FEED || it == RedditPosts.COMMUNITY_FEED }
                ?: next.feed
            val post = next.post ?: node.takeIf {
                it.viewId == RedditPosts.OPEN_POST || (it.viewId == RedditPosts.POST && feed != null)
            }
            val openPage = next.openPage ?: node.takeIf { it.viewId == RedditPosts.OPEN_PAGE }
            for (i in 0 until node.childCount) node.child(i)?.let { queue.add(Pending(it, feed, post, openPage)) }
        }
        // Taken from every page, tagged posts or not, so that another page's name replaces the held one.
        RedditPosts.pageName(titles)?.let { pages.remember(it, nowMs) }
        return found
    }
}
