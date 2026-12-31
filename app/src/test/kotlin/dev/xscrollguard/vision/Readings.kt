package dev.xscrollguard.vision

import java.util.zip.GZIPInputStream

/**
 * The model's stand-in: what it really put out for a freely licensed picture, recorded on the host by
 * tools/record_model_readings.py, run through the app's own decoder. Where the model's input was
 * recorded too, the app's own colour check reads it.
 */
object Readings {
    fun of(name: String): Scores {
        val stream = checkNotNull(javaClass.getResourceAsStream("/model/$name.txt")) { "no reading $name" }
        val anchors = stream.bufferedReader().readLines()
            .filterNot { it.startsWith("#") || it.isBlank() }
            .map { line -> line.split(' ').map(String::toFloat) }
        val rows = Array(4 + BodyPart.entries.size) { row -> FloatArray(anchors.size) { anchors[it][row] } }
        val found = YoloDecoder.decode(rows)
        val pixels = pixels(name) ?: return Scores(found)
        return Scores(Colour.mark(found, pixels, SIDE))
    }

    private const val SIDE = 320

    /** The recorded input as ARGB, as the app holds it. */
    private fun pixels(name: String): IntArray? {
        val stream = javaClass.getResourceAsStream("/model/$name.rgb.gz") ?: return null
        val rgb = GZIPInputStream(stream).use { it.readBytes() }
        check(rgb.size == SIDE * SIDE * 3) { "$name holds ${rgb.size} bytes" }
        return IntArray(SIDE * SIDE) { i ->
            fun channel(k: Int) = rgb[i * 3 + k].toInt() and 0xFF
            (0xFF shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
        }
    }

    val neutral = listOf(
        "neutral-mona-lisa", "neutral-earth", "neutral-great-wave", "neutral-milkmaid",
        "neutral-grande-jatte", "neutral-boxer",
    )
}
