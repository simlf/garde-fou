package dev.xscrollguard.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.xscrollguard.engine.DailyAllowance

private const val STEP_MINUTES = 5

/** A daily number of minutes: typed or stepped, applied at once, with today's use under it. */
@Composable
internal fun MinutesBlock(caption: String, saved: Int, today: Today, change: ((Int) -> Int) -> Unit) {
    val focus = LocalFocusManager.current
    val range = 0..DailyAllowance.MAX_MINUTES

    @Composable
    fun step(sign: String, by: Int, description: String) {
        OutlinedButton(
            onClick = {
                // Leaving the field first applies what was typed, and the step counts from it.
                focus.clearFocus()
                change { (it + by).coerceIn(range) }
            },
            modifier = Modifier.size(52.dp).semantics { contentDescription = description },
            shape = CircleShape,
            contentPadding = PaddingValues(),
        ) { Text(sign, fontSize = 24.sp, color = LocalPalette.current.inkColor) }
    }

    Block(caption) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            step("−", -STEP_MINUTES, "Less")
            Spacer(Modifier.width(16.dp))
            ApplyField(
                saved.toString(),
                "Minutes a day",
                // A fixed width: the error under the number must not push the plus button away.
                Modifier.width(200.dp),
                unit = "min",
            ) { text ->
                val value = wholeNumber(text, range)
                if (value != null) change { value }
                if (value == null) "Whole number, 0 to ${range.last}" else null
            }
            Spacer(Modifier.width(16.dp))
            step("+", STEP_MINUTES, "More")
        }
        Sub(minutesNote(saved, today), Modifier.padding(top = 8.dp))
        Sub("Today: ${today.usedMinutes} of ${today.allowedMinutes} min used")
    }
}
