/*
 * Ported to Kotlin from the detector scripts in Curbox,
 * app/src/main/java/neth/iecal/curbox/hardcoded/ReelAppConfig.kt at commit
 * aadf3ee09e21a8716911ea3a990ff371987ed58d (https://github.com/nethical6/curbox).
 * Modified: only the yes/no "is this a reel screen" part is kept, Snapchat stories are left out,
 * and the Facebook walk steps over empty layers.
 * SPDX-License-Identifier: GPL-3.0-only. See NOTICE.md.
 */
package dev.xscrollguard.detect

/** Whether an app's screen is its reel screen. Each function takes the app window's root node. */
object ReelShapes {
    private const val YOUTUBE = "com.google.android.youtube:id/"
    private const val INSTAGRAM = "com.instagram.android:id/"
    private const val TIKTOK = "com.zhiliaoapp.musically:id/"
    private const val SNAPCHAT = "com.snapchat.android:id/"
    private const val FRAME_LAYOUT = "android.widget.FrameLayout"
    private const val RECYCLER_VIEW = "androidx.recyclerview.widget.RecyclerView"
    private const val MAX_NODES = 3_000
    private val X_FOR_YOU = setOf("Pour vous", "For you")

    fun youtubeShorts(root: UiNode): Boolean =
        root.nodes().any { it.viewId == YOUTUBE + "reel_recycler" && it.isOnScreen(root.bounds) }

    fun instagramReels(root: UiNode): Boolean = instagramViewer(root) != null && !inHomeFeed(root)

    fun instagramHomeReels(root: UiNode): Boolean = instagramViewer(root) != null && inHomeFeed(root)

    /** The reel pager, unless the page filling it has no reel controls (so is not a reel). */
    private fun instagramViewer(root: UiNode): UiNode? {
        val screen = root.bounds
        val nodes = root.nodes().toList()
        val viewer = nodes.firstOrNull { it.viewId == INSTAGRAM + "clips_viewer_view_pager" && it.isOnScreen(screen) }
            ?: return null
        // The pager keeps its neighbours attached, so only the page that fills it is current.
        // None fills it mid-swipe, which is still the reel screen.
        val page = nodes.firstOrNull {
            it.viewId == INSTAGRAM + "clips_item_overlay_component" && it.isVisible && it.height >= viewer.height * 0.99
        } ?: return viewer
        val hasControls = nodes.any {
            // Ad controls can overflow the page a little, so match by centre.
            it.viewId == INSTAGRAM + "clips_ufi_component" && it.isOnScreen(screen) &&
                (it.bounds[1] + it.bounds[3]) / 2 in page.bounds[1]..page.bounds[3]
        }
        return viewer.takeIf { hasControls }
    }

    /** The newer Home screen plays reels in its For you tab, inside the Feed and For you pager. */
    private fun inHomeFeed(root: UiNode): Boolean =
        root.nodes().filter { it.viewId == INSTAGRAM + "merged_feed_view_pager" }.any { pager ->
            pager.nodes(maxDepth = 8).any { it.viewId == INSTAGRAM + "clips_viewer_view_pager" }
        }

    fun facebookReels(root: UiNode): Boolean {
        val screen = root.bounds
        val screenWidth = screen[2] - screen[0]
        val screenHeight = screen[3] - screen[1]

        // Following the first child of a reel page leads to a video frame that covers it.
        // Posts in the news feed start with a small header instead.
        fun isReelPage(page: UiNode): Boolean {
            if (!page.isOnScreen(screen) || page.width < screenWidth * 0.9) return false
            var node = page
            repeat(8) {
                // Some reel pages put an empty layer before the one holding the video.
                node = node.children().firstOrNull { it.childCount > 0 || it.className == FRAME_LAYOUT } ?: return false
                if (node.width < page.width * 0.5 || node.height < page.height * 0.5) return false
                if (node.className == FRAME_LAYOUT) return true
            }
            return false
        }

        val viewer = root.nodes().any { list ->
            list.className == RECYCLER_VIEW && list.isOnScreen(screen) &&
                list.width >= screenWidth * 0.9 && list.height >= screenHeight * 0.7 &&
                list.children().any(::isReelPage)
        }
        // Older Facebook versions label the reel screen instead.
        return viewer || root.nodes().any { it.contentDescription == "Reels tab details" && it.isOnScreen(screen) }
    }

    fun tiktok(root: UiNode): Boolean {
        val screen = root.bounds
        val nodes = root.nodes().toList()
        val viewer = nodes.firstOrNull { it.viewId == TIKTOK + "view_pager_layout_wrapper" } ?: return false
        // TikTok reports the video node as hidden even while its full screen viewer is visible.
        if (!viewer.isOnScreen(screen) || nodes.none { it.viewId == TIKTOK + "long_press_layout" }) return false
        if (viewer.width < (screen[2] - screen[0]) * 0.9 || viewer.height < (screen[3] - screen[1]) * 0.75) return false
        // A text field low on the screen is the comment box.
        val editor = nodes.firstOrNull { it.className == "android.widget.EditText" }
        return editor == null || !editor.isOnScreen(screen) || editor.bounds[1] <= (screen[3] - screen[1]) * 0.6
    }

    /**
     * X's home timeline with the For You tab selected. The selected flag sits on the tab's wrapper,
     * and its name on a child of it.
     */
    fun xForYou(root: UiNode): Boolean {
        val screen = root.bounds
        val home = root.nodes().firstOrNull { it.viewId == "scaffold_home_tabbed" && it.isOnScreen(screen) } ?: return false
        return home.nodes().any { tab ->
            tab.isSelected && tab.isOnScreen(screen) &&
                tab.children().any { it.contentDescription in X_FOR_YOU }
        }
    }

    fun snapchatSpotlight(root: UiNode): Boolean = root.nodes().any {
        (it.viewId == SNAPCHAT + "favorite" || it.viewId == SNAPCHAT + "spotlight_container") &&
            it.isOnScreen(root.bounds)
    }

    private val UiNode.width get() = bounds[2] - bounds[0]
    private val UiNode.height get() = bounds[3] - bounds[1]

    private fun UiNode.children(): Sequence<UiNode> = (0 until childCount).asSequence().mapNotNull(::child)

    /** This node and its descendants, breadth first. */
    private fun UiNode.nodes(maxDepth: Int = Int.MAX_VALUE): Sequence<UiNode> = sequence {
        val queue = ArrayDeque<Pair<UiNode, Int>>().apply { add(this@nodes to 0) }
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val (node, depth) = queue.removeFirst()
            visited++
            yield(node)
            if (depth < maxDepth) node.children().forEach { queue.add(it to depth + 1) }
        }
    }
}
