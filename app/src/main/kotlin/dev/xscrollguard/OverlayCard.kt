package dev.xscrollguard

import android.accessibilityservice.AccessibilityService
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * A short card saying why an app was just left, drawn as an accessibility overlay
 * (no SYSTEM_ALERT_WINDOW needed). Deliberately plain Views and fully guarded: a crash
 * here would make Android mark the whole accessibility service as broken.
 */
class OverlayCard(private val service: AccessibilityService) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var view: View? = null

    var theme = ThemeSetting.LIGHT

    fun show(text: CardText, durationMs: Long = 3_500L) {
        hide()
        try {
            val card = build(text)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.CENTER
                // The shorter side: a card drawn while a full-screen video holds the screen sideways
                // must still fit once it turns upright.
                val screen = service.resources.displayMetrics
                width = (minOf(screen.widthPixels, screen.heightPixels) * 0.88).toInt()
            }
            windowManager.addView(card, params)
            view = card
            handler.postDelayed(::hide, durationMs)
        } catch (e: Exception) {
            Log.w(TAG, "overlay failed", e)
        }
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        view?.let { runCatching { windowManager.removeView(it) } }
        view = null
    }

    private fun build(text: CardText): View {
        val night = service.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val palette = Palette.of(theme.isDark(night == Configuration.UI_MODE_NIGHT_YES))
        fun dp(value: Int) = (value * service.resources.displayMetrics.density).toInt()
        fun line(content: String, size: Float, color: Int) = TextView(service).apply {
            this.text = content
            textSize = size
            setTextColor(color)
        }

        val words = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            addView(line(service.getString(R.string.app_name), 14f, palette.sub))
            addView(
                line(text.title, 19f, palette.ink).apply {
                    typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
                },
            )
            text.detail?.let { addView(line(it, 15f, palette.sub).apply { setPadding(0, dp(3), 0, 0) }) }
        }
        return LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(palette.surface)
                setStroke(dp(1), palette.line)
            }
            addView(
                ImageView(service).apply {
                    setImageResource(R.drawable.ic_guard)
                    setColorFilter(palette.accent)
                },
                LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(14) },
            )
            addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private companion object {
        const val TAG = "XsgOverlay"
    }
}
