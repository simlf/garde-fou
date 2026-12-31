package dev.xscrollguard.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.xscrollguard.InstalledApps
import dev.xscrollguard.engine.NsfwApps
import dev.xscrollguard.vision.Sensitivity

internal val Sensitivity.title get() = name.lowercase().replaceFirstChar(Char::uppercase)

private val Sensitivity.explained
    get() = when (this) {
        Sensitivity.RELAXED -> "Exposed genitals and anus only, when very sure"
        Sensitivity.BALANCED -> "Adds exposed female breasts and buttocks"
        Sensitivity.STRICT -> "Lower bar, covered parts too, and a closer look. Uses more battery."
    }

@Composable
internal fun PictureScreen(state: UiState, back: () -> Unit, open: (Destination) -> Unit) {
    val context = LocalContext.current
    val nsfw = state.settings.nsfw
    val chosen = state.checkedApps()
    val names = remember(chosen, state.device.browsers) {
        // The order the check was first set up in: its own defaults, then what was added.
        val apps = (NsfwApps.defaults.filter { it in chosen } + (chosen - NsfwApps.defaults))
            .filterNot { it in state.device.browsers }
        appList(apps.map { InstalledApps.label(context, it) }, chosen.count { it in state.device.browsers })
    }

    Screen("Picture check", back) {
        Block {
            SwitchRow("Block adult content", nsfw.enabled) { on -> Changes.nsfw(context) { it.copy(enabled = on) } }
        }
        Block("Sensitivity") {
            Sensitivity.entries.forEach { level ->
                ChoiceRow(level.title, nsfw.sensitivity == level, level.explained) {
                    Changes.nsfw(context) { it.copy(sensitivity = level) }
                }
            }
            Sub(
                "Strict is softer in browsers and the Google app: it has to be surer of a bare breast, and " +
                    "surer still of a breast, buttocks or genitals in grey or black and white.",
                Modifier.padding(top = 4.dp),
            )
        }
        Block {
            ItemRow("Apps to check", names, onClick = { open(Destination.APPS) })
            ItemRow("Reddit's NSFW label", redditSummary(nsfw.reddit), onClick = { open(Destination.REDDIT) })
        }
        Sub(
            if (pictureCheckSupported) {
                "Chosen apps are pictured every 1.5 s and checked on this phone. Browser pages are pictured too, " +
                    "bank and webmail included. No picture is saved or sent. Two flags in a row close the app for " +
                    "10 minutes, and Setup > Diagnostics lists why for 7 days."
            } else {
                "The picture check needs Android 14. On this phone only the NSFW and sensitive-content labels " +
                    "of Reddit and X close an app."
            },
        )
    }
}

@Composable
internal fun AppsScreen(state: UiState, back: () -> Unit) {
    val context = LocalContext.current
    // Chosen apps first, as they were when the screen opened: a row must not move under the finger.
    val apps = remember(state.device.launchable) {
        val chosen = state.checkedApps()
        state.device.launchable
            .map { it to InstalledApps.label(context, it) }
            .sortedWith(compareBy({ it.first !in chosen }, { it.second.lowercase() }))
    }
    val chosen = state.checkedApps()

    Screen("Apps to check", back) {
        Block {
            apps.forEach { (pkg, label) ->
                SwitchRow(label, pkg in chosen) { on ->
                    Changes.nsfw(context) { it.copy(choices = it.choices + (pkg to on)) }
                }
            }
        }
    }
}
