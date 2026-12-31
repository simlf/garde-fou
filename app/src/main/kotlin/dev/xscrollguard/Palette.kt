package dev.xscrollguard

/**
 * The colours of the screens and the block card, as ARGB. Plain numbers so that the Compose
 * screens and the card's plain Views read the same ones.
 */
data class Palette(
    val background: Int,
    val surface: Int,
    val ink: Int,
    val sub: Int,
    val line: Int,
    val accent: Int,
    val onAccent: Int,
    val warn: Int,
    val warnTint: Int,
    val mascotBody: Int,
    val mascotOutline: Int,
    val mascotWing: Int,
    val mascotEye: Int,
    val mascotBeak: Int,
) {
    companion object {
        private fun rgb(value: Long): Int = (0xFF000000L or value).toInt()

        private val light = Palette(
            background = rgb(0xF5F1E8),
            surface = rgb(0xFFFDF7),
            ink = rgb(0x201D19),
            sub = rgb(0x6B6459),
            line = rgb(0xD9D1C1),
            accent = rgb(0x1B6770),
            onAccent = rgb(0xFFFFFF),
            warn = rgb(0xA5401C),
            warnTint = rgb(0xF6E3D8),
            mascotBody = rgb(0xFFFDF7),
            mascotOutline = rgb(0x201D19),
            mascotWing = rgb(0x201D19),
            mascotEye = rgb(0x201D19),
            mascotBeak = rgb(0x6F8597),
        )

        private val dark = Palette(
            background = rgb(0x181715),
            surface = rgb(0x24221F),
            ink = rgb(0xECE6DA),
            sub = rgb(0xA39B8D),
            line = rgb(0x3B3832),
            accent = rgb(0x86C5C9),
            onAccent = rgb(0x10292C),
            warn = rgb(0xF0926C),
            warnTint = rgb(0x43261B),
            mascotBody = rgb(0xECE6DA),
            mascotOutline = rgb(0xECE6DA),
            mascotWing = rgb(0x8D8678),
            mascotEye = rgb(0x181715),
            mascotBeak = rgb(0x5F7486),
        )

        fun of(darkTheme: Boolean): Palette = if (darkTheme) dark else light
    }
}
