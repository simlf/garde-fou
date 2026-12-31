package dev.xscrollguard.detect

/**
 * Renders a screen's node tree as indented text: the in-app equivalent of
 * `adb shell uiautomator dump`, plus what the detector table resolves to on this phone.
 */
object ScreenDump {
    fun render(
        packageName: String?,
        windowClass: String?,
        takenAt: String,
        root: UiNode?,
        strings: AppStrings,
        maxNodes: Int = 5_000,
        surfaces: List<Surface> = Surfaces.all,
    ): String = buildString {
        appendLine("# x-scroll-guard screen dump")
        appendLine("taken_at: $takenAt")
        appendLine("package: ${packageName ?: "?"}")
        appendLine("window_class: ${windowClass ?: "?"}")
        if (packageName != null) {
            appendLine()
            appendLine("## App strings used by the detector table")
            val names = Surfaces.appStringNames(packageName, surfaces)
            if (names.isEmpty()) appendLine("(none for this package)")
            for (name in names) appendLine("$name = ${strings.get(packageName, name)?.let(::quote) ?: "<missing>"}")
            appendLine()
            appendLine("## Detector rows for this package")
            for (s in surfaces.filter { it.packageName == packageName }) appendLine("${s.id}: ${s.matchStatus.label}")
        }
        appendLine()
        appendLine("## Node tree")
        appendLine("# class | id | desc | text | flags | bounds [l,t][r,b]")
        if (root == null) {
            appendLine("(no window content)")
            return@buildString
        }
        var count = 0
        fun walk(node: UiNode, depth: Int) {
            if (count >= maxNodes) return
            count++
            appendLine("  ".repeat(depth) + line(node))
            for (i in 0 until node.childCount) node.child(i)?.let { walk(it, depth + 1) }
        }
        walk(root, 0)
        if (count >= maxNodes) appendLine("(truncated at $maxNodes nodes)")
    }

    fun line(node: UiNode): String {
        val flags = listOfNotNull("selected".takeIf { node.isSelected }, "clickable".takeIf { node.isClickable }, "hidden".takeIf { !node.isVisible })
        val b = node.bounds
        return listOf(
            node.className?.substringAfterLast('.') ?: "?",
            node.viewId?.let { "id=$it" },
            node.contentDescription?.let { "desc=${quote(it)}" },
            node.text?.let { "text=${quote(it)}" },
            flags.takeIf { it.isNotEmpty() }?.joinToString(","),
            "[${b[0]},${b[1]}][${b[2]},${b[3]}]",
        ).filterNotNull().joinToString(" | ")
    }

    private fun quote(s: String): String = "\"" + s.replace("\n", "\\n").take(120) + "\""
}
