package dev.xscrollguard.detect

/** A screen node for detector tests. */
data class FakeNode(
    override val className: String? = "android.view.View",
    override val viewId: String? = null,
    override val contentDescription: String? = null,
    override val text: String? = null,
    override val isSelected: Boolean = false,
    override val isClickable: Boolean = false,
    val children: List<FakeNode> = emptyList(),
    override val isVisible: Boolean = true,
    override val bounds: IntArray = intArrayOf(0, 0, 1080, 2400),
) : UiNode {
    override val childCount get() = children.size
    override fun child(index: Int): UiNode? = children.getOrNull(index)
}

/** Reads a layout fixture (both formats: resources/trees/README.md). */
object FixtureTree {
    private val LINE = Regex("""^( *)(\S+) (\S+) (-?\d+),(-?\d+),(-?\d+),(-?\d+) \d+x\d+(.*)$""")

    private val DUMP_LINE = Regex(
        """^( *)([^ |]+)(?: \| id=(.+?))?(?: \| desc="(.*?)")?(?: \| text="(.*?)")?""" +
            """(?: \| ([a-z,]+))? \| \[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]$""",
    )

    private fun lines(name: String): List<String> {
        val stream = checkNotNull(javaClass.getResourceAsStream("/trees/$name.txt")) { "no fixture $name" }
        return stream.bufferedReader().readLines().filter { it.isNotBlank() }
    }

    /** The window class a phone dump recorded, or null. */
    fun windowClass(name: String): String? =
        lines(name).firstOrNull { it.startsWith("window_class: ") }?.substringAfter(": ")?.takeUnless { it == "?" }

    /** A screen dump taken on the phone by the app itself, with post text and names redacted. */
    private fun dump(name: String, lines: List<String>): FakeNode {
        val tree = lines.dropWhile { !it.startsWith("# class |") }.drop(1)
        val rows = tree.map { checkNotNull(DUMP_LINE.matchEntire(it)) { "bad line in $name: $it" }.groups }
        var next = 0
        fun node(depth: Int): FakeNode {
            val row = rows[next++]
            val children = mutableListOf<FakeNode>()
            while (next < rows.size && rows[next][1]!!.value.length > depth) children += node(rows[next][1]!!.value.length)
            val flags = row[6]?.value?.split(',').orEmpty()
            val name = row[2]!!.value
            return FakeNode(
                // The dump keeps only the last part of a class name; these are the ones a detector reads.
                className = FULL_CLASS_NAMES[name] ?: name,
                viewId = row[3]?.value,
                contentDescription = row[4]?.value,
                text = row[5]?.value,
                isSelected = "selected" in flags,
                isClickable = "clickable" in flags,
                isVisible = "hidden" !in flags,
                children = children,
                bounds = IntArray(4) { row[7 + it]!!.value.toInt() },
            )
        }
        return node(0).also { check(next == rows.size) { "$name has more than one root" } }
    }

    private val FULL_CLASS_NAMES = mapOf(
        "FrameLayout" to "android.widget.FrameLayout",
        "RecyclerView" to "androidx.recyclerview.widget.RecyclerView",
        "EditText" to "android.widget.EditText",
        "TextView" to "android.widget.TextView",
    )

    fun load(name: String): FakeNode {
        val all = lines(name)
        if (all.first() == "# x-scroll-guard screen dump") return dump(name, all)
        val rows = all.map { checkNotNull(LINE.matchEntire(it)) { "bad line in $name: $it" }.groupValues }
        var next = 0
        fun node(depth: Int): FakeNode {
            val row = rows[next++]
            val children = mutableListOf<FakeNode>()
            while (next < rows.size && rows[next][1].length > depth) children += node(rows[next][1].length)
            return FakeNode(
                className = row[2],
                viewId = row[3].takeIf { it != "-" },
                children = children,
                isVisible = "hidden" !in row[8].split(' '),
                bounds = IntArray(4) { row[4 + it].toInt() },
            )
        }
        return node(0).also { check(next == rows.size) { "$name has more than one root" } }
    }
}
