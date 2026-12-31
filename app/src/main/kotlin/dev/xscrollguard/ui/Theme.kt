package dev.xscrollguard.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.xscrollguard.Palette

/** The palette of the theme on screen, for what Material's colour roles do not name. */
internal val LocalPalette = staticCompositionLocalOf { Palette.of(darkTheme = false) }

internal val Palette.inkColor get() = Color(ink)
internal val Palette.subColor get() = Color(sub)
internal val Palette.lineColor get() = Color(line)
internal val Palette.accentColor get() = Color(accent)
internal val Palette.warnColor get() = Color(warn)

/** Serif titles and numbers over the system's own sans serif; no font is shipped. */
internal object Type {
    val title = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 32.sp)
    val number = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, fontSize = 68.sp, lineHeight = 70.sp)
    /** A number that shares its row with another. */
    val meter = number.copy(fontSize = 48.sp, lineHeight = 52.sp)
    val body = TextStyle(fontSize = 16.sp, lineHeight = 22.sp)
    val strong = body.copy(fontWeight = FontWeight.Medium)
    val small = TextStyle(fontSize = 14.sp, lineHeight = 20.sp)
}

@Composable
internal fun GuardTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val palette = Palette.of(darkTheme)
    val base = if (darkTheme) darkColorScheme() else lightColorScheme()
    val colors = base.copy(
        primary = palette.accentColor,
        onPrimary = Color(palette.onAccent),
        background = Color(palette.background),
        onBackground = palette.inkColor,
        surface = Color(palette.background),
        onSurface = palette.inkColor,
        onSurfaceVariant = palette.subColor,
        surfaceContainerHighest = Color(palette.surface),
        outline = palette.subColor,
        outlineVariant = palette.lineColor,
        error = palette.warnColor,
    )
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = colors, typography = Typography(bodyLarge = Type.body), shapes = Shapes(), content = content)
    }
}
