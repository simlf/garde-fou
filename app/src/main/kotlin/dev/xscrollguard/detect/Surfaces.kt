package dev.xscrollguard.detect

import dev.xscrollguard.engine.REDDIT_PACKAGE
import dev.xscrollguard.engine.X_PACKAGE
import dev.xscrollguard.detect.Predicate.Node
import dev.xscrollguard.detect.Predicate.Not
import dev.xscrollguard.detect.Predicate.Shape
import dev.xscrollguard.detect.Text.AppString
import dev.xscrollguard.detect.Text.Literal

/**
 * The reel screen / For You detector table. Reel rows come first: a reel drawn over the home
 * timeline must win over For You, whose tab can stay in the tree behind it.
 *
 * Each row's [Surface.matchStatus] says whether it was seen on the phone or only where it comes from.
 * To fix or confirm one, take a dump (README, "Fixing selectors"), edit the row, and set its status
 * to DEVICE_VERIFIED.
 *
 * A selector that stops matching lets that feed play without using the allowance; X's and
 * Reddit's scroll budget and time windows keep working because they use the package name only.
 */
object Surfaces {
    val all: List<Surface> = listOf(
        Surface(
            id = "youtube.shorts",
            packageName = "com.google.android.youtube",
            label = "Shorts",
            match = listOf(Shape(ReelShapes::youtubeShorts)),
            matchStatus = SelectorStatus.DEVICE_VERIFIED,
            action = KickAction.Back,
            reel = true,
            note = "Curbox ReelAppConfig.kt @aadf3ee. The Shorts pager. Seen on YouTube 21.51.370.",
        ),
        Surface(
            id = "instagram.reels",
            packageName = "com.instagram.android",
            label = "Reels",
            match = listOf(Shape(ReelShapes::instagramReels)),
            matchStatus = SelectorStatus.DEVICE_VERIFIED,
            action = KickAction.Back,
            reel = true,
            note = "Curbox ReelAppConfig.kt @aadf3ee. Includes a reel opened from a message. Seen on 460.0.0.45.74.",
        ),
        Surface(
            id = "instagram.home_reels",
            packageName = "com.instagram.android",
            label = "Home reels",
            match = listOf(Shape(ReelShapes::instagramHomeReels)),
            matchStatus = SelectorStatus.CURBOX_REELS,
            action = KickAction.Back,
            reel = true,
            afterSwipe = true,
            note = "Curbox ReelAppConfig.kt @aadf3ee. Reels in Home's For you tab, from the first swipe.",
        ),
        Surface(
            id = "facebook.reels",
            packageName = "com.facebook.katana",
            label = "Reels",
            match = listOf(Shape(ReelShapes::facebookReels)),
            matchStatus = SelectorStatus.DEVICE_VERIFIED,
            action = KickAction.Back,
            reel = true,
            note = "Curbox ReelAppConfig.kt @aadf3ee. Recognised by shape: Facebook strips view ids. Seen on 591.1.0.",
        ),
        Surface(
            id = "tiktok.feed",
            packageName = "com.zhiliaoapp.musically",
            label = "videos",
            match = listOf(Shape(ReelShapes::tiktok)),
            matchStatus = SelectorStatus.CURBOX_REELS,
            action = KickAction.Back,
            reel = true,
            note = "Curbox ReelAppConfig.kt @aadf3ee. The full-screen video pager.",
        ),
        Surface(
            id = "snapchat.spotlight",
            packageName = "com.snapchat.android",
            label = "Spotlight",
            match = listOf(Shape(ReelShapes::snapchatSpotlight)),
            matchStatus = SelectorStatus.CURBOX_REELS,
            action = KickAction.Back,
            reel = true,
            note = "Curbox ReelAppConfig.kt @aadf3ee. Spotlight videos, not stories.",
        ),
        Surface(
            id = "x.video_feed",
            packageName = X_PACKAGE,
            label = "video feed",
            match = listOf(
                Node(id = "VideoTab", onScreen = true),
                Not(Node(id = "PostDetail", onScreen = true)),
            ),
            matchStatus = SelectorStatus.DEVICE_VERIFIED,
            action = KickAction.Back,
            reel = true,
            note = "shorts-braker com.twitter.android.json @bf1f625. Seen on X 12.54.3.",
        ),
        Surface(
            id = "reddit.fullscreen_video",
            packageName = REDDIT_PACKAGE,
            label = "full-screen video",
            // The player's swipe pager. Its window class (com.reddit.fullbleedplayer.common.FbpActivity)
            // is only known from a window change, which a restarted service has not seen.
            match = listOf(Node(id = "fbp_vertical_pager", onScreen = true)),
            matchStatus = SelectorStatus.DEVICE_VERIFIED,
            action = KickAction.Back,
            reel = true,
            note = "Phone dump of Reddit 2026.50.0.",
        ),
        Surface(
            id = "x.for_you",
            packageName = X_PACKAGE,
            label = "For You",
            match = listOf(Shape(ReelShapes::xForYou)),
            matchStatus = SelectorStatus.DEVICE_VERIFIED,
            action = KickAction.Click(
                target = Node(desc = Literal("Abonnements", "Following")),
                targetStatus = SelectorStatus.DEVICE_VERIFIED,
                fallback = KickAction.Back,
            ),
            note = "Phone dump of X 12.54.3, in French; the English tab names are not seen on a phone.",
        ),
    )
    fun byId(id: String): Surface? = all.firstOrNull { it.id == id }

    fun forPackage(packageName: String): List<Surface> = all.filter { it.packageName == packageName }

    /** Every string-resource name [table] uses for [packageName], so a dump can show what each resolves to. */
    fun appStringNames(packageName: String, table: List<Surface> = all): List<String> =
        table.filter { it.packageName == packageName }.flatMap { surface ->
            val nodes = surface.match.filterIsInstance<Node>() +
                listOfNotNull((surface.action as? KickAction.Click)?.target)
            nodes.flatMap { listOfNotNull(it.desc, it.text) }
        }.filterIsInstance<AppString>().map { it.name }.distinct()
}
