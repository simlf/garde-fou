package dev.xscrollguard.ui

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.xscrollguard.GuardService
import dev.xscrollguard.InstalledApps
import dev.xscrollguard.R
import dev.xscrollguard.SettingsStore
import dev.xscrollguard.ThemeSetting
import dev.xscrollguard.detect.KickAction
import dev.xscrollguard.detect.Surfaces
import dev.xscrollguard.engine.Closure
import dev.xscrollguard.engine.ClosureLog
import java.time.ZoneId

/** A tick when this is in order, an exclamation mark when it is not. */
@Composable
private fun Mark(ok: Boolean) {
    val palette = LocalPalette.current
    Box(
        Modifier.size(24.dp).clip(CircleShape).background(if (ok) palette.accentColor else palette.warnColor),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (ok) "✓" else "!",
            color = Color(if (ok) palette.onAccent else palette.background),
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
internal fun SetupScreen(state: UiState, theme: ThemeSetting, back: () -> Unit, diagnostics: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val device = state.device
    var themeOpen by rememberSaveable { mutableStateOf(false) }

    Screen("Setup", back) {
        Block {
            ItemRow(
                "Notifications",
                if (device.notificationsAllowed) "Allowed" else "Not allowed",
                subColor = if (device.notificationsAllowed) palette.subColor else palette.warnColor,
                leading = { Mark(device.notificationsAllowed) },
                onClick = if (device.notificationsAllowed) {
                    null
                } else {
                    {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    }
                },
            )
            ItemRow(
                "Accessibility service",
                when {
                    device.guardOn -> "On"
                    device.serviceEnabled -> "Enabled but not running. Turn it off and on again."
                    else -> "Off. Turn on \"${stringResource(R.string.app_name)}\" under Installed apps."
                },
                subColor = if (device.guardOn) palette.subColor else palette.warnColor,
                leading = { Mark(device.guardOn) },
            )
            if (!device.guardOn) {
                AccentButton("Open accessibility settings", Modifier.padding(top = 4.dp, bottom = 6.dp)) {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
            }
        }
        Block {
            ItemRow("Theme", theme.label, onClick = { themeOpen = !themeOpen })
            if (themeOpen) {
                ThemeSetting.entries.forEach { choice ->
                    ChoiceRow(choice.label, theme == choice) { Changes.theme(context, choice) }
                }
            }
            ItemRow("Diagnostics", "Closures, screen dump and detector table", onClick = diagnostics)
        }
        Sub("No internet permission. Pictures and settings never leave this phone.")
    }
}

@Composable
internal fun DiagnosticsScreen(back: () -> Unit) {
    val context = LocalContext.current

    Screen("Diagnostics", back) {
        Closures()
        Block {
            AccentButton("Dump screen in 5 s") {
                val service = GuardService.instance
                service?.armDump(5_000L, fromNotification = false)
                val said = if (service == null) "Turn the guard on first" else "Switch to the app. Dumping in 5 s"
                Toast.makeText(context, said, Toast.LENGTH_SHORT).show()
            }
            Gap(8)
            SelectionContainer {
                Sub(
                    "Dumps go to ${GuardService.dumpDir(context).absolutePath}" +
                        (GuardService.lastDumpPath?.let { "\nLast: $it" } ?: ""),
                )
            }
        }
        Block("Detector table") {
            SelectionContainer {
                Sub(
                    Surfaces.all.joinToString("\n\n") { s ->
                        val target = (s.action as? KickAction.Click)?.let { "\n  click target: ${it.targetStatus.label}" } ?: ""
                        "${s.id} (${s.label}): ${s.matchStatus.label}$target\n  ${s.note}"
                    },
                )
            }
        }
    }
}

/** Why the adult-content check closed an app, for the last 7 days. */
@Composable
private fun Closures() {
    val context = LocalContext.current
    val stored by produceState(emptyList<Closure>()) { SettingsStore(context).closures.collect { value = it } }
    val closures = ClosureLog.kept(stored, System.currentTimeMillis()).asReversed()

    Block("Adult-content closures, last 7 days") {
        if (closures.isEmpty()) Sub("None.")
        closures.forEach { closure ->
            val (title, why) = closureLines(closure, InstalledApps.label(context, closure.packageName), ZoneId.systemDefault())
            ItemRow(title, why)
        }
        if (closures.isNotEmpty()) {
            OutlinedButton(
                onClick = { Changes.eraseClosures(context) },
                modifier = Modifier.padding(top = 4.dp),
                shape = RoundedCornerShape(8.dp),
            ) { Text("Erase") }
        }
    }
}
