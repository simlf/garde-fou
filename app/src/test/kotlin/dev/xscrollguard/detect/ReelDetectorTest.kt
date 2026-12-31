package dev.xscrollguard.detect

import dev.xscrollguard.engine.REDDIT_PACKAGE
import dev.xscrollguard.engine.ReelApps
import dev.xscrollguard.engine.X_PACKAGE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Intent: the daily reels allowance covers each app's reel screen, and messages, search,
 * ordinary videos and posts never use it.
 */
class ReelDetectorTest {
    private val detector = SurfaceDetector(AppStrings { _, _ -> null })

    private fun detect(packageName: String, root: FakeNode, windowClass: String? = null) =
        detector.detect(packageName, windowClass, root)?.id

    private fun detect(packageName: String, fixture: String) = detect(packageName, FixtureTree.load(fixture))

    @Test
    fun `every app the allowance lists has a reel detector, and no other app has one`() {
        assertEquals(
            ReelApps.all.map { it.packageName }.toSet(),
            Surfaces.all.filter { it.reel }.map { it.packageName }.toSet(),
        )
    }

    @Test
    fun `YouTube Shorts is a reel screen and a watch page is not`() {
        assertEquals("youtube.shorts", detect(YOUTUBE, "youtube/shorts"))
        assertNull(detect(YOUTUBE, "youtube/watch"))
        assertNull(detect(YOUTUBE, "youtube/home"))
    }

    @Test
    fun `Instagram's Home feed is not a reel screen`() {
        assertNull(detect(INSTAGRAM, "instagram/home"))
    }

    @Test
    fun `an Instagram reel is a reel screen and a message thread is not`() {
        assertEquals("instagram.reels", detect(INSTAGRAM, "instagram/reel"))
        assertEquals("instagram.reels", detect(INSTAGRAM, "instagram/phone_reel"))
        assertNull(detect(INSTAGRAM, "instagram/message_thread"))
        assertNull(detect(INSTAGRAM, "instagram/page_without_controls"))
    }

    @Test
    fun `a reel in Instagram's Home feed is told apart, so opening the app is free`() {
        assertEquals("instagram.home_reels", detect(INSTAGRAM, "instagram/home_reel"))
    }

    @Test
    fun `Facebook reels are recognised by shape and the news feed is not`() {
        for (video in listOf("video-1", "video-2", "video-3")) {
            assertEquals(video, "facebook.reels", detect(FACEBOOK, "facebook/$video"))
        }
        assertNull(detect(FACEBOOK, "facebook/home"))
        assertEquals("facebook.reels", detect(FACEBOOK, "facebook/phone_reels"))
        assertNull(detect(FACEBOOK, "facebook/phone_home"))
    }

    @Test
    fun `TikTok's video feed is a reel screen, its comments and inbox are not`() {
        assertEquals("tiktok.feed", detect(TIKTOK, "tiktok/feed"))
        assertNull(detect(TIKTOK, "tiktok/comments"))
        assertNull(detect(TIKTOK, "tiktok/inbox"))
    }

    @Test
    fun `Snapchat Spotlight is a reel screen and a chat is not`() {
        assertEquals("snapchat.spotlight", detect(SNAPCHAT, "snapchat/spotlight"))
        assertNull(detect(SNAPCHAT, "snapchat/chat"))
    }

    @Test
    fun `X's video feed is a reel screen, the timeline and a post are not`() {
        for (video in listOf("video-1", "video-2", "video-3")) {
            assertEquals(video, "x.video_feed", detect(X_PACKAGE, "x/$video"))
        }
        assertNull(detect(X_PACKAGE, "x/home"))
        assertNull(detect(X_PACKAGE, "x/comments"))
    }

    @Test
    fun `a post opened over X's video feed is not a reel`() {
        val video = FixtureTree.load("x/video-1")
        val post = FixtureTree.load("x/comments")
        assertNull(detect(X_PACKAGE, video.copy(children = video.children + post)))
    }

    @Test
    fun `a selected Videos tab on a profile is not X's video tab`() {
        val profileTab = FakeNode(children = listOf(FakeNode(contentDescription = "Videos", isSelected = true)))
        assertNull(detect(X_PACKAGE, profileTab))
    }

    @Test
    fun `Reddit's and X's full-screen video players use the allowance`() {
        assertEquals("reddit.fullscreen_video", detect(REDDIT_PACKAGE, "reddit/phone_video"))
        assertEquals("x.video_feed", detect(X_PACKAGE, "x/phone_video"))
        for (ordinary in listOf("reddit/phone_community", "reddit/phone_tagged_post")) {
            assertNull(ordinary, detect(REDDIT_PACKAGE, ordinary))
        }
        assertNull(detect(X_PACKAGE, "x/phone_post"))
        assertNull(detect(X_PACKAGE, "x/phone_sensitive"))
    }

    private companion object {
        const val YOUTUBE = "com.google.android.youtube"
        const val INSTAGRAM = "com.instagram.android"
        const val FACEBOOK = "com.facebook.katana"
        const val TIKTOK = "com.zhiliaoapp.musically"
        const val SNAPCHAT = "com.snapchat.android"
    }
}
