package dev.xscrollguard.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import dev.xscrollguard.engine.ReelApps

@Composable
internal fun ReelsScreen(state: UiState, back: () -> Unit) {
    val context = LocalContext.current
    val allowance = state.settings.allowance
    val today = Today.of(allowance, state.usage, today())

    Screen("Reels limit", back) {
        MinutesBlock("Minutes a day, all apps together", allowance.minutes, today) { next ->
            Changes.minutes(context, next)
        }
        Block("Count reels in") {
            ReelApps.all.forEach { app ->
                SwitchRow(app.label, app.packageName in state.settings.reelPackages) { on ->
                    Changes.reelApp(context, app.packageName, on)
                }
            }
        }
    }
}
