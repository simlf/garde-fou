package dev.xscrollguard.detect

// Plain Kotlin, like the engine: the detector table and its matcher run on a bare JVM.

/** A read-only view of one node of an app's screen (AccessibilityNodeInfo on the device). */
interface UiNode {
    val className: String?
    val viewId: String?
    val contentDescription: String?
    val text: String?
    val isSelected: Boolean
    val isClickable: Boolean
    /** False for nodes kept in the tree but not shown, such as the next page of a pager. */
    val isVisible: Boolean
    /** left, top, right, bottom in screen pixels. */
    val bounds: IntArray
    val childCount: Int
    fun child(index: Int): UiNode?
}

/** Looks up a target app's own string resource by name, in the phone's locale. */
fun interface AppStrings {
    fun get(packageName: String, name: String): String?
}

/** Text to compare a node's text or content description against. */
sealed interface Text {
    /**
     * The target app's string resource with this name. Locale-independent; breaks only
     * when the app renames the resource. A missing resource never matches.
     */
    data class AppString(val name: String) : Text

    /** Any of these literal values, compared ignoring case. Locale-dependent: list each language. */
    data class Literal(val values: List<String>) : Text {
        constructor(vararg values: String) : this(values.toList())
    }
}

/** How much a selector has been checked against the phone. */
enum class SelectorStatus(val label: String) {
    /** Seen on the captain's phone in an in-app dump. */
    DEVICE_VERIFIED("verified on device"),

    /** Ported from Curbox's reel detectors (see ReelShapes). Not dumped on the phone. */
    CURBOX_REELS("UNVERIFIED: ported from Curbox"),
}

sealed interface Predicate {
    /** The last TYPE_WINDOW_STATE_CHANGED class name of the app (usually its activity) contains [fragment]. */
    data class WindowClass(val fragment: String) : Predicate

    /** Some node in the tree matches every non-null field. Mirrors Curbox's find(id=, desc=, selected=). */
    data class Node(
        val id: String? = null,
        val desc: Text? = null,
        val text: Text? = null,
        val selected: Boolean? = null,
        val className: String? = null,
        /** Also require the node to be visible and inside the screen. */
        val onScreen: Boolean = false,
    ) : Predicate

    data class Not(val predicate: Predicate) : Predicate

    /** A rule about how the whole tree is laid out, for screens no single node identifies. */
    data class Shape(val test: (root: UiNode) -> Boolean) : Predicate
}

sealed interface KickAction {
    data object Back : KickAction
    data object Home : KickAction

    /** Click the node matching [target] (or its nearest clickable ancestor); do [fallback] if it is missing. */
    data class Click(val target: Predicate.Node, val targetStatus: SelectorStatus, val fallback: KickAction) : KickAction
}

/**
 * One surface of one app, recognised when every predicate in [match] holds. A [reel] surface
 * uses the daily reels allowance and gets [action] only once that is spent; any other surface
 * gets [action] at once. This table and ReelShapes are what to edit when an app changes its layout.
 */
data class Surface(
    val id: String,
    val packageName: String,
    val label: String,
    val match: List<Predicate>,
    val matchStatus: SelectorStatus,
    val action: KickAction,
    val note: String,
    val reel: Boolean = false,
    /** The reel counts only after a vertical swipe, for a feed the app opens on by itself. */
    val afterSwipe: Boolean = false,
)
