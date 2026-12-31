package dev.xscrollguard.detect

/** Visible and overlapping [screen], the bounds of the app window's root. */
internal fun UiNode.isOnScreen(screen: IntArray): Boolean = isVisible && overlaps(screen)

internal fun UiNode.overlaps(screen: IntArray): Boolean {
    val b = bounds
    return b[2] > screen[0] && b[0] < screen[2] && b[3] > screen[1] && b[1] < screen[3]
}

/** Evaluates the [Surfaces] table against an app's current screen. */
class SurfaceDetector(
    private val strings: AppStrings,
    private val surfaces: List<Surface> = Surfaces.all,
    private val maxNodes: Int = 3_000,
) {
    /** The first surface of [packageName] whose predicates all hold, or null. */
    fun detect(packageName: String, windowClass: String?, root: UiNode?): Surface? =
        surfaces.firstOrNull { surface ->
            surface.packageName == packageName && surface.match.all { matches(it, packageName, windowClass, root) }
        }

    /** The first node under [root] that satisfies [selector], breadth first. */
    fun find(selector: Predicate.Node, packageName: String, root: UiNode?): UiNode? {
        if (root == null) return null
        // Resolve app strings once per search, not once per node.
        val desc = selector.desc?.let { resolve(it, packageName) ?: return null }
        val text = selector.text?.let { resolve(it, packageName) ?: return null }
        val queue = ArrayDeque<UiNode>().apply { add(root) }
        var visited = 0
        while (queue.isNotEmpty() && visited < maxNodes) {
            val node = queue.removeFirst()
            visited++
            if (nodeMatches(node, selector, desc, text) && (!selector.onScreen || node.isOnScreen(root.bounds))) return node
            for (i in 0 until node.childCount) node.child(i)?.let(queue::add)
        }
        return null
    }

    private fun matches(predicate: Predicate, packageName: String, windowClass: String?, root: UiNode?): Boolean =
        when (predicate) {
            is Predicate.WindowClass -> windowClass?.contains(predicate.fragment) == true
            is Predicate.Node -> find(predicate, packageName, root) != null
            is Predicate.Not -> !matches(predicate.predicate, packageName, windowClass, root)
            is Predicate.Shape -> root != null && predicate.test(root)
        }

    private fun nodeMatches(node: UiNode, selector: Predicate.Node, desc: List<String>?, text: List<String>?): Boolean {
        if (selector.id != null && node.viewId != selector.id) return false
        if (selector.className != null && node.className != selector.className) return false
        if (selector.selected != null && node.isSelected != selector.selected) return false
        if (desc != null && !equalsAny(node.contentDescription, desc)) return false
        if (text != null && !equalsAny(node.text, text)) return false
        return true
    }

    /** The candidate values for [text], or null when an app string does not resolve (never matches). */
    private fun resolve(text: Text, packageName: String): List<String>? = when (text) {
        is Text.AppString -> strings.get(packageName, text.name)?.let(::listOf)
        is Text.Literal -> text.values
    }

    private fun equalsAny(value: String?, candidates: List<String>): Boolean {
        val v = value?.trim() ?: return false
        return candidates.any { it.trim().equals(v, ignoreCase = true) }
    }
}
