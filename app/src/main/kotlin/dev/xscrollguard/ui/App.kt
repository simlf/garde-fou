package dev.xscrollguard.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.xscrollguard.GuardSettings
import dev.xscrollguard.SettingsStore
import dev.xscrollguard.ThemeSetting
import dev.xscrollguard.engine.DailyUsage
import dev.xscrollguard.engine.Now
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import java.time.ZonedDateTime

internal enum class Destination(val parent: Destination?) {
    HOME(null),
    SOCIAL(HOME),
    SOCIAL_APPS(SOCIAL),
    REELS(HOME),
    PICTURES(HOME),
    APPS(PICTURES),
    REDDIT(PICTURES),
    LIMITS(HOME),
    SETUP(HOME),
    DIAGNOSTICS(SETUP),
}

/** The clock and the phone's side of the state, which no write to the store announces. */
private data class Tick(val now: Now, val device: DeviceState)

@Composable
internal fun App(theme: ThemeSetting) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var at by rememberSaveable { mutableStateOf(Destination.HOME) }

    val tick by produceState<Tick?>(null, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val time = ZonedDateTime.now()
                val now = Now(time.toInstant().toEpochMilli(), time.hour * 60 + time.minute)
                value = Tick(now, DeviceState.read(context))
                delay(2_000L)
            }
        }
    }
    val stored by produceState<Triple<GuardSettings, DailyUsage, DailyUsage>?>(null) {
        val store = SettingsStore(context)
        combine(store.settings, store.reelsUsage, store.socialUsage, ::Triple).collect { value = it }
    }
    val (now, device) = tick ?: return
    val (settings, usage, socialUsage) = stored ?: return
    val state = UiState(settings, usage, socialUsage, device)

    val back: () -> Unit = { at = at.parent ?: Destination.HOME }
    BackHandler(enabled = at.parent != null, onBack = back)
    when (at) {
        Destination.HOME -> HomeScreen(state, now) { at = it }
        Destination.SOCIAL -> SocialScreen(state, back) { at = Destination.SOCIAL_APPS }
        Destination.SOCIAL_APPS -> SocialAppsScreen(state, back)
        Destination.REELS -> ReelsScreen(state, back)
        Destination.PICTURES -> PictureScreen(state, back) { at = it }
        Destination.APPS -> AppsScreen(state, back)
        Destination.REDDIT -> RedditScreen(state, back)
        Destination.LIMITS -> LimitsScreen(state, back)
        Destination.SETUP -> SetupScreen(state, theme, back) { at = Destination.DIAGNOSTICS }
        Destination.DIAGNOSTICS -> DiagnosticsScreen(back)
    }
}
