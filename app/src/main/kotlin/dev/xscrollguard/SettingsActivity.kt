package dev.xscrollguard

import android.Manifest
import android.app.UiModeManager
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.lifecycleScope
import dev.xscrollguard.ui.App
import dev.xscrollguard.ui.GuardTheme
import kotlinx.coroutines.launch

/** The app's one activity: the screens in ui/. */
class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = SettingsStore(this)
        setContent {
            val stored by produceState<ThemeSetting?>(null) { store.theme.collect { value = it } }
            // Nothing is drawn until the choice is read: a dark frame must not flash before a light one.
            val theme = stored ?: return@setContent
            val dark = theme.isDark(isSystemInDarkTheme())
            LaunchedEffect(theme) { followInSystem(theme) }
            LaunchedEffect(dark) {
                val bars = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(bars, bars)
            }
            GuardTheme(dark) { App(theme) }
        }
        GuardCheck.schedule(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { GuardCheck.run(this@SettingsActivity) }
    }

    /**
     * Tells Android the choice too, so that the window it shows while the app starts, before any
     * screen is drawn, already has the right colour.
     */
    private fun followInSystem(theme: ThemeSetting) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (theme) {
                ThemeSetting.LIGHT -> UiModeManager.MODE_NIGHT_NO
                ThemeSetting.DARK -> UiModeManager.MODE_NIGHT_YES
                ThemeSetting.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            },
        )
    }
}
