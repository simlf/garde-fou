package dev.xscrollguard.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import dev.xscrollguard.engine.AppPolicy
import dev.xscrollguard.engine.TimeWindows
import dev.xscrollguard.engine.X_PACKAGE

private enum class Field { BUDGET, SESSION, HOURS }

@Composable
internal fun LimitsScreen(state: UiState, back: () -> Unit) {
    // Which row is open for typing, as "package/field".
    var open by rememberSaveable { mutableStateOf<String?>(null) }

    Screen("X and Reddit", back) {
        state.settings.policies.forEach { policy ->
            App(policy, open) { key -> open = key.takeIf { it != open } }
        }
    }
}

@Composable
private fun App(policy: AppPolicy, open: String?, toggle: (String) -> Unit) {
    val context = LocalContext.current
    val pkg = policy.packageName
    fun change(next: (AppPolicy) -> AppPolicy) = Changes.policy(context, pkg, next)

    /** A whole number of one limit, applied to the stored policy. */
    fun number(text: String, set: AppPolicy.(Int) -> AppPolicy): String? {
        val value = wholeNumber(text) ?: return "Whole number, 0 or more"
        change { it.set(value) }
        return null
    }

    @Composable
    fun row(field: Field, title: String, line: String, editor: @Composable () -> Unit) {
        val key = "$pkg/$field"
        ItemRow(title, line, onClick = { toggle(key) })
        if (open == key) editor()
    }

    val wide = Modifier.fillMaxWidth().padding(bottom = 8.dp)

    Block(policy.label) {
        SwitchRow("Limit ${policy.label}", policy.enabled) { on -> change { it.copy(enabled = on) } }
        row(Field.BUDGET, "Scroll budget", budgetLine(policy)) {
            ApplyField(policy.scrollBudgetScreens.toString(), "Screens a session (0: none)", wide) { text ->
                number(text) { copy(scrollBudgetScreens = it) }
            }
        }
        row(Field.SESSION, "Session length", sessionLine(policy)) {
            ApplyField(policy.maxSessionMinutes.toString(), "Minutes a session (0: none)", wide) { text ->
                number(text) { copy(maxSessionMinutes = it) }
            }
            ApplyField(policy.cooldownMinutes.toString(), "Then closed for, in minutes", wide) { text ->
                number(text) { copy(cooldownMinutes = it) }
            }
        }
        row(Field.HOURS, "Allowed hours", hoursLine(policy)) {
            ApplyField(
                TimeWindows.format(policy.windows),
                "Time windows (empty: any time)",
                wide,
                number = false,
                placeholder = "12:00-12:20, 19:00-19:30",
            ) { text ->
                when (val parsed = TimeWindows.parse(text)) {
                    is TimeWindows.Parsed.Error -> parsed.message
                    is TimeWindows.Parsed.Ok -> {
                        change { it.copy(windows = parsed.windows) }
                        null
                    }
                }
            }
        }
        if (pkg == X_PACKAGE) {
            SwitchRow("Leave For You", policy.shortVideoKickOut, "Switches to Following") { on ->
                change { it.copy(shortVideoKickOut = on) }
            }
        }
    }
}
