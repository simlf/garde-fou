package dev.xscrollguard

import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import dev.xscrollguard.detect.AppStrings
import dev.xscrollguard.detect.UiNode

/** Adapts an AccessibilityNodeInfo to the detector's [UiNode]. */
class A11yNode(val info: AccessibilityNodeInfo) : UiNode {
    override val className: String? get() = info.className?.toString()
    override val viewId: String? get() = info.viewIdResourceName
    override val contentDescription: String? get() = info.contentDescription?.toString()
    override val text: String? get() = info.text?.toString()
    override val isSelected: Boolean get() = info.isSelected
    override val isClickable: Boolean get() = info.isClickable
    override val isVisible: Boolean get() = info.isVisibleToUser
    override val bounds: IntArray
        get() = Rect().also(info::getBoundsInScreen).let { intArrayOf(it.left, it.top, it.right, it.bottom) }
    override val childCount: Int get() = info.childCount
    override fun child(index: Int): UiNode? = info.getChild(index)?.let(::A11yNode)
}

/** Resolves X's and Reddit's string resources by name, cached until [clear]. */
class PackageStrings(private val packageManager: PackageManager) : AppStrings {
    private val resources = HashMap<String, Resources?>()
    private val values = HashMap<String, String?>()

    override fun get(packageName: String, name: String): String? {
        val key = "$packageName/$name"
        if (key in values) return values[key]
        val value = runCatching {
            val res = resources.getOrPut(packageName) {
                runCatching { packageManager.getResourcesForApplication(packageName) }.getOrNull()
            } ?: return@runCatching null
            val id = res.getIdentifier(name, "string", packageName)
            if (id == 0) null else res.getString(id)
        }.getOrNull()
        values[key] = value
        return value
    }

    /** Drops the cache, e.g. after an app update or a locale change. */
    fun clear() {
        resources.clear()
        values.clear()
    }
}
