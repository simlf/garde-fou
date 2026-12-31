package dev.xscrollguard.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.xscrollguard.Palette

private const val FEET = "M25 54L8 65q4 5 7 1q3 5 6 1q3 4 7 0zM39 54l17 11q-4 5-7 1q-3 5-6 1q-3 4-7 0z"
private const val BODY = "M32 5c-6 0-9 5-8.500 11 .5 7-8.500 13-8.500 28 0 11 7 19 17 19s17-8 17-19c0-15-9-21-8.500-28C41 10 38 5 32 5z"
private const val WINGS = "M17.500 36c-4 9-3 18 3 23-.5-8-1.500-16-3-23zM46.500 36c4 9 3 18-3 23 .5-8 1.500-16 3-23z"
private const val BEAK = "M28.500 15h7L32 33z"
private const val EYES = "M24.4 14a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0zM34.4 14a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0z"
private const val PUPILS = "M26.2 14.2a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0zM35.4 14.2a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z"
private const val CLOSED_EYES = "M25 14q2 1.800 4 0M35 14q2 1.800 4 0"

private val FEET_BLUE = Color(0xFF2A98C4)
private val IRIS = Color(0xFFF4C531)

/** Fou, the blue-footed booby: awake while the guard is on, eyes closed while it is off. Never moves. */
@Composable
internal fun Fou(palette: Palette, asleep: Boolean, width: Dp, modifier: Modifier = Modifier) {
    val vector = remember(palette, asleep) { fou(palette, asleep) }
    // Says nothing to a screen reader: the line beside it gives the guard's state in words.
    Image(rememberVectorPainter(vector), contentDescription = null, modifier.size(width, width * 72 / 64))
}

private fun fou(palette: Palette, asleep: Boolean): ImageVector {
    val builder = ImageVector.Builder(
        defaultWidth = 64.dp, defaultHeight = 72.dp, viewportWidth = 64f, viewportHeight = 72f,
    )
    fun path(data: String, fill: Color? = null, stroke: Color? = null, strokeWidth: Float = 0f) {
        builder.addPath(
            pathData = addPathNodes(data),
            fill = fill?.let(::SolidColor),
            stroke = stroke?.let(::SolidColor),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    path(FEET, fill = FEET_BLUE, stroke = FEET_BLUE, strokeWidth = 2f)
    path(BODY, fill = Color(palette.mascotBody), stroke = Color(palette.mascotOutline), strokeWidth = 2.5f)
    path(WINGS, fill = Color(palette.mascotWing))
    path(BEAK, fill = Color(palette.mascotBeak))
    if (asleep) {
        path(CLOSED_EYES, stroke = Color(palette.mascotEye), strokeWidth = 1.8f)
    } else {
        path(EYES, fill = IRIS)
        path(PUPILS, fill = Color(palette.mascotEye))
    }
    return builder.build()
}
