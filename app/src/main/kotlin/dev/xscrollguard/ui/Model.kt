package dev.xscrollguard.ui

import android.content.Context
import android.os.Build
import dev.xscrollguard.GuardCheck
import dev.xscrollguard.GuardService
import dev.xscrollguard.GuardSettings
import dev.xscrollguard.InstalledApps
import dev.xscrollguard.NsfwSettings
import dev.xscrollguard.SettingsStore
import dev.xscrollguard.ThemeSetting
import dev.xscrollguard.engine.AppPolicy
import dev.xscrollguard.engine.DailyUsage
import dev.xscrollguard.engine.NsfwApps
import dev.xscrollguard.engine.SocialApps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/** Everything the screens show, read together. */
internal data class UiState(
    val settings: GuardSettings,
    val usage: DailyUsage,
    val socialUsage: DailyUsage,
    val device: DeviceState,
)

/** What is asked of the phone rather than of the store; read again while the app is in front. */
internal data class DeviceState(
    val serviceEnabled: Boolean,
    val serviceRunning: Boolean,
    val notificationsAllowed: Boolean,
    val launchable: Set<String>,
    val browsers: Set<String>,
    val neverBudgeted: Set<String>,
) {
    val guardOn get() = serviceEnabled && serviceRunning
    val toFix get() = listOf(guardOn, notificationsAllowed).count { !it }

    companion object {
        fun read(context: Context) = DeviceState(
            serviceEnabled = GuardCheck.isServiceEnabled(context),
            serviceRunning = GuardService.instance != null,
            notificationsAllowed = context.getSystemService(android.app.NotificationManager::class.java)
                .areNotificationsEnabled(),
            launchable = InstalledApps.launchable(context),
            browsers = InstalledApps.browsers(context),
            neverBudgeted = InstalledApps.neverBudgeted(context),
        )
    }
}

internal val pictureCheckSupported get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

/** The chosen apps that are installed, the ones "Apps to check" lists. */
internal fun UiState.checkedApps(): Set<String> =
    NsfwApps.picked(device.browsers, settings.nsfw.choices).intersect(device.launchable)

/** [apps] as the budget's screens can show them: offered by name, or installed and closable. */
internal fun UiState.budgetable(apps: Set<String>): List<String> {
    val named = SocialApps.named.map { it.packageName }
    return (named.filter { it in apps } + apps.filter { it !in named && it in device.launchable }.sorted())
        .filterNot { it in device.neverBudgeted }
}

/** The name the screens use: the short one for an app offered by name, else the phone's. */
internal fun appName(context: Context, packageName: String) =
    SocialApps.named.firstOrNull { it.packageName == packageName }?.label
        ?: InstalledApps.label(context, packageName)

internal fun today() = LocalDate.now().toEpochDay()

/**
 * Writes one change at a time, each on top of what is stored by then, so that two quick taps cannot
 * undo one another. Its scope outlives the screen: a field applied as the app closes is still saved.
 */
internal object Changes {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutex = Mutex()

    private fun write(context: Context, change: suspend SettingsStore.(GuardSettings) -> Unit) {
        val store = SettingsStore(context)
        scope.launch { mutex.withLock { store.change(store.settings.first()) } }
    }

    fun minutes(context: Context, next: (saved: Int) -> Int) = write(context) { settings ->
        saveReels(next(settings.allowance.minutes), emptyMap(), today())
    }

    fun reelApp(context: Context, packageName: String, on: Boolean) = write(context) { settings ->
        saveReels(settings.allowance.minutes, mapOf(packageName to on), today())
    }

    fun socialMinutes(context: Context, next: (saved: Int) -> Int) = write(context) { settings ->
        saveSocialMinutes(next(settings.social.allowance.minutes), today())
    }

    fun socialApp(context: Context, packageName: String, on: Boolean) = write(context) {
        saveSocialApp(packageName, on, today())
    }

    fun nsfw(context: Context, change: (NsfwSettings) -> NsfwSettings) = write(context) { settings ->
        saveNsfw(change(settings.nsfw))
    }

    fun policy(context: Context, packageName: String, change: (AppPolicy) -> AppPolicy) = write(context) { settings ->
        savePolicy(change(settings.policy(packageName)))
    }

    fun theme(context: Context, theme: ThemeSetting) = write(context) { saveTheme(theme) }

    fun eraseClosures(context: Context) = write(context) { eraseClosures() }
}
