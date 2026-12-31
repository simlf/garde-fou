package dev.xscrollguard.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dev.xscrollguard.InstalledApps
import dev.xscrollguard.detect.MESSAGES_PACKAGE
import dev.xscrollguard.engine.SocialApps

@Composable
internal fun SocialScreen(state: UiState, back: () -> Unit, otherApps: () -> Unit) {
    val context = LocalContext.current
    val social = state.settings.social
    val today = Today.of(social.allowance, state.socialUsage, today())
    val named = SocialApps.named.map { it.packageName }
    val others = state.budgetable(social.apps.picked).filterNot { it in named }

    Screen("Social time", back) {
        MinutesBlock("Minutes a day, all chosen apps together", social.allowance.minutes, today) { next ->
            Changes.socialMinutes(context, next)
        }
        Block("Count time in") {
            SocialApps.named.forEach { app -> SocialAppRow(state, app.packageName, app.label) }
            ItemRow(
                "Other installed apps",
                others.takeIf { it.isNotEmpty() }?.let { apps -> shortList(apps.map { appName(context, it) }) },
                onClick = otherApps,
            )
        }
        Sub(socialCounts(MESSAGES_PACKAGE in social.apps.picked))
    }
}

@Composable
internal fun SocialAppsScreen(state: UiState, back: () -> Unit) {
    val context = LocalContext.current
    // Chosen apps first, as they were when the screen opened: a row must not move under the finger.
    val apps = remember(state.device.launchable, state.device.neverBudgeted) {
        val counted = state.settings.social.apps.countedOn(today())
        (state.device.launchable - SocialApps.named.map { it.packageName }.toSet() - state.device.neverBudgeted)
            .map { it to InstalledApps.label(context, it) }
            .sortedWith(compareBy({ it.first !in counted }, { it.second.lowercase() }))
    }

    Screen("Other installed apps", back) {
        Block {
            apps.forEach { (pkg, label) -> SocialAppRow(state, pkg, label) }
        }
    }
}

@Composable
private fun SocialAppRow(state: UiState, packageName: String, label: String) {
    val context = LocalContext.current
    val apps = state.settings.social.apps
    val picked = packageName in apps.picked
    val leaving = !picked && packageName in apps.countedOn(today())
    SwitchRow(label, picked, if (leaving) "Counted until midnight" else null) { on ->
        Changes.socialApp(context, packageName, on)
    }
}
