package dev.xscrollguard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.xscrollguard.detect.MESSAGES_PACKAGE
import dev.xscrollguard.InstalledApps
import dev.xscrollguard.R
import dev.xscrollguard.engine.Now
import dev.xscrollguard.engine.ReelApps

@Composable
internal fun HomeScreen(state: UiState, now: Now, open: (Destination) -> Unit) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val settings = state.settings
    val guardOn = state.device.guardOn

    Screen(stringResource(R.string.app_name)) {
        if (guardOn) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Fou(palette, asleep = false, width = 48.dp)
                Spacer(Modifier.width(14.dp))
                Text("Guard is on", style = Type.strong, color = palette.inkColor)
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(palette.warnTint))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Fou(palette, asleep = true, width = 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Guard is off", style = Type.strong, color = palette.inkColor)
                    Sub("Nothing is limited or checked.")
                }
                Spacer(Modifier.width(12.dp))
                AccentButton("Turn on") { open(Destination.SETUP) }
            }
        }

        val today = Today.of(settings.allowance, state.usage, today())
        val social = Today.of(settings.social.allowance, state.socialUsage, today())
        val counted = state.budgetable(settings.social.apps.countedOn(today()))
        Column(Modifier.alpha(if (guardOn) 1f else 0.4f)) {
            Block {
                Row {
                    Column(Modifier.weight(1f)) {
                        if (counted.isEmpty()) {
                            Sub("Social apps today")
                            Text("No app chosen", Modifier.padding(top = 12.dp), style = Type.strong, color = palette.inkColor)
                        } else {
                            Meter("Social apps today", social)
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) { Meter("Reels today", today) }
                }
                Gap(8)
                Sub("Both reset at midnight.")
            }
        }

        val socialSpent = social.spent && counted.isNotEmpty()
        val closed = closedApps(settings, now, if (socialSpent) counted.toSet() else emptySet()) {
            InstalledApps.label(context, it)
        }
        if (socialSpent || closed.isNotEmpty()) {
            Block {
                if (socialSpent) {
                    ItemRow(
                        socialClosed(counted.map { appName(context, it) }),
                        socialClosedReason(MESSAGES_PACKAGE in counted),
                    )
                }
                closed.forEach { ItemRow("${it.label} is closed until ${it.until}", it.reason) }
            }
        }

        Block {
            val picked = state.budgetable(settings.social.apps.picked)
            ItemRow(
                "Social time",
                "${settings.social.allowance.minutes} min a day, ${count(picked.size, "app")}",
                onClick = { open(Destination.SOCIAL) },
            )
            ItemRow(
                "Reels limit",
                "${today.allowedMinutes} min a day, ${count(ReelApps.all.count { it.packageName in settings.reelPackages }, "app")}",
                onClick = { open(Destination.REELS) },
            )
            val level = settings.nsfw.sensitivity.title
            ItemRow(
                "Picture check",
                if (settings.nsfw.enabled) "$level, ${count(state.checkedApps().size, "app")}" else "Off",
                onClick = { open(Destination.PICTURES) },
            )
            ItemRow("X and Reddit", limitsSummary(settings.policies), onClick = { open(Destination.LIMITS) })
            val toFix = state.device.toFix
            ItemRow(
                "Setup",
                if (toFix == 0) "All set" else "${count(toFix, "thing")} to fix",
                subColor = if (toFix == 0) palette.subColor else palette.warnColor,
                onClick = { open(Destination.SETUP) },
            )
        }
    }
}

@Composable
private fun Meter(label: String, today: Today) {
    val palette = LocalPalette.current
    Sub(label)
    Row {
        Text("${today.leftMinutes}", Modifier.alignByBaseline(), style = Type.meter, color = palette.inkColor)
        Text("min left", Modifier.alignByBaseline().padding(start = 4.dp), style = Type.small, color = palette.subColor)
    }
    Gap(10)
    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(9.dp)).background(palette.lineColor)) {
        Box(Modifier.fillMaxWidth(today.fraction).fillMaxHeight().background(palette.accentColor))
    }
    Gap(8)
    Sub(today.line)
}
