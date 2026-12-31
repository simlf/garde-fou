package dev.xscrollguard.engine

/** One app whose reel screens can use the shared daily allowance. */
data class ReelApp(val packageName: String, val label: String)

object ReelApps {
    val all: List<ReelApp> = listOf(
        ReelApp("com.google.android.youtube", "YouTube"),
        ReelApp("com.instagram.android", "Instagram"),
        ReelApp("com.facebook.katana", "Facebook"),
        ReelApp("com.zhiliaoapp.musically", "TikTok"),
        ReelApp("com.snapchat.android", "Snapchat"),
        ReelApp(X_PACKAGE, "X"),
        ReelApp(REDDIT_PACKAGE, "Reddit"),
    )
}
