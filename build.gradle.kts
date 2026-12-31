plugins {
    id("com.android.application") version "9.4.1" apply false
    // Not applied: the Android plugin compiles Kotlin itself, with the 2.2 compiler it brings unless a
    // newer one is named here. LiteRT 2.3 and later can only be read by Kotlin 2.4.
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    // Must equal the Kotlin version above.
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
