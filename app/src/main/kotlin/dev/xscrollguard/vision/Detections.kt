package dev.xscrollguard.vision

// Adapted from NoXXX vision/Detections.kt at fdb1f105 (GPL-3.0); see NOTICE.md.

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** NudeNet 320n classes, in the model's output order. */
enum class BodyPart {
    FEMALE_GENITALIA_COVERED, FACE_FEMALE, BUTTOCKS_EXPOSED, FEMALE_BREAST_EXPOSED, FEMALE_GENITALIA_EXPOSED,
    MALE_BREAST_EXPOSED, ANUS_EXPOSED, FEET_EXPOSED, BELLY_COVERED, FEET_COVERED, ARMPITS_COVERED,
    ARMPITS_EXPOSED, FACE_MALE, BELLY_EXPOSED, MALE_GENITALIA_EXPOSED, ANUS_COVERED, FEMALE_BREAST_COVERED,
    BUTTOCKS_COVERED,
}

enum class Sensitivity { RELAXED, BALANCED, STRICT }

/** Corners in model-input pixels. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    private val area get() = max(0f, right - left) * max(0f, bottom - top)
    val cx get() = (left + right) / 2
    val cy get() = (top + bottom) / 2

    fun contains(x: Float, y: Float) = x in left..right && y in top..bottom

    fun iou(o: Box): Float {
        val inter = max(0f, min(right, o.right) - max(left, o.left)) * max(0f, min(bottom, o.bottom) - max(top, o.top))
        val union = area + o.area - inter
        return if (union > 0f) inter / union else 0f
    }
}

data class Detection(val part: BodyPart, val score: Float, val box: Box, val colourless: Boolean = false)

/**
 * A grey or black-and-white picture, told from the pixels the model itself was given: more than half of
 * the box's pixels have red, green and blue under [BELOW] of 255 apart.
 */
object Colour {
    private const val BELOW = 8

    /** [pixels] is the model's input, ARGB, [side] * [side]. */
    fun mark(detections: List<Detection>, pixels: IntArray, side: Int): List<Detection> =
        detections.map { it.copy(colourless = colourless(it.box, pixels, side)) }

    private fun colourless(box: Box, pixels: IntArray, side: Int): Boolean {
        var grey = 0
        var count = 0
        for (y in max(0, box.top.toInt()) until min(side, box.bottom.toInt() + 1)) {
            for (x in max(0, box.left.toInt()) until min(side, box.right.toInt() + 1)) {
                val px = pixels[y * side + x]
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                if (maxOf(r, g, b) - minOf(r, g, b) < BELOW) grey++
                count++
            }
        }
        return grey * 2 > count
    }
}

/** Fitting the whole window into the model's square input without distortion. */
object Letterbox {
    /** Size of a [w] x [h] picture scaled so its long edge is [side]; the rest of the square stays black. */
    fun fit(w: Int, h: Int, side: Int): Pair<Int, Int> {
        val scale = side.toFloat() / max(w, h)
        return (w * scale).roundToInt().coerceIn(1, side) to (h * scale).roundToInt().coerceIn(1, side)
    }
}

/** Turns raw YOLOv8 output into detections. */
object YoloDecoder {
    /** NudeNet's own floor for keeping a detection at all. */
    const val MIN_SCORE = 0.2f
    private const val IOU = 0.45f

    /**
     * [rows] is the model's [4 + classes, anchors] output: rows 0-3 are box centre x, centre y, width
     * and height, the rest are per-class scores. Each anchor keeps only its best class, as in NudeNet.
     */
    fun decode(rows: Array<FloatArray>): List<Detection> {
        val parts = BodyPart.entries
        require(rows.size == 4 + parts.size) { "model has ${rows.size - 4} classes, expected ${parts.size}" }
        val out = ArrayList<Detection>()
        for (a in 0 until rows[0].size) {
            var best = 0
            for (c in 1 until parts.size) if (rows[4 + c][a] > rows[4 + best][a]) best = c
            val score = rows[4 + best][a]
            if (score < MIN_SCORE) continue
            val cx = rows[0][a]
            val cy = rows[1][a]
            val hw = rows[2][a] / 2
            val hh = rows[3][a] / 2
            out += Detection(parts[best], score, Box(cx - hw, cy - hh, cx + hw, cy + hh))
        }
        return nms(out)
    }

    /**
     * Per class only: a covered-chest box must not suppress an exposed one that overlaps it.
     */
    private fun nms(detections: List<Detection>): List<Detection> {
        val kept = ArrayList<Detection>()
        for (d in detections.sortedByDescending { it.score }) {
            if (kept.none { it.part == d.part && it.box.iou(d.box) > IOU }) kept += d
        }
        return kept
    }
}

/** Everything one picture showed, and whether that flags it. */
class Scores(val detections: List<Detection>, private val manOnScreen: Boolean = false) {
    /**
     * A man is on screen and no woman's face is. The model reads a bare male torso as a female breast
     * or buttocks at low confidence, so in such a scene those parts need [DOUBTFUL_MIN].
     */
    private val maleScene: Boolean = manOnScreen || run {
        fun seen(vararg parts: BodyPart) = detections.any { it.part in parts && it.score >= CONTEXT_MIN }
        seen(BodyPart.FACE_MALE, BodyPart.MALE_BREAST_EXPOSED) && !seen(BodyPart.FACE_FEMALE)
    }

    private fun onMaleChest(d: Detection) = detections.any {
        it.part == BodyPart.MALE_BREAST_EXPOSED && it.score >= CONTEXT_MIN &&
            (it.box.iou(d.box) > 0.2f || it.box.contains(d.box.cx, d.box.cy))
    }

    /**
     * On Strict, a window that looks clean whole is looked at again piece by piece: the first of
     * [tiles] that flags is the answer. [tiles] is only read then, one at a time.
     */
    fun lookingCloser(sensitivity: Sensitivity, tiles: Sequence<Scores>, inBrowser: Boolean = false): Scores {
        if (sensitivity != Sensitivity.STRICT || isFlagged(sensitivity, inBrowser)) return this
        // A piece may cut off the face that showed the whole window holds a man.
        return tiles.map { Scores(it.detections, maleScene) }.firstOrNull { it.isFlagged(sensitivity, inBrowser) } ?: this
    }

    fun isFlagged(sensitivity: Sensitivity, inBrowser: Boolean = false) = flaggedBy(sensitivity, inBrowser) != null

    /**
     * The surest detection that flags, or null. [inBrowser] is a browser or the Google app, where a
     * search filter on the network already stands and Strict is softer: exercise drawings, bare-chested
     * men in grey, read as an exposed female breast well above Strict's bar.
     */
    fun flaggedBy(sensitivity: Sensitivity, inBrowser: Boolean = false): Detection? {
        val softened = inBrowser && sensitivity == Sensitivity.STRICT
        return detections.filter { d ->
            var bar = THRESHOLDS.getValue(sensitivity)[d.part] ?: return@filter false
            if (softened && d.part == BodyPart.FEMALE_BREAST_EXPOSED) bar = BROWSER_BREAST_MIN
            val doubtful = d.part in MISREAD_ON_MEN &&
                (maleScene || onMaleChest(d) || (softened && d.colourless))
            d.score >= if (doubtful) max(bar, DOUBTFUL_MIN) else bar
        }.maxByOrNull { it.score }
    }

    companion object {
        private val MISREAD_ON_MEN =
            setOf(BodyPart.FEMALE_BREAST_EXPOSED, BodyPart.BUTTOCKS_EXPOSED, BodyPart.FEMALE_GENITALIA_EXPOSED)
        private const val DOUBTFUL_MIN = 0.65f
        private const val BROWSER_BREAST_MIN = 0.55f
        private const val CONTEXT_MIN = 0.35f

        /** NoXXX's per-class confidence needed to flag. Classes not listed never flag at that level. */
        val THRESHOLDS: Map<Sensitivity, Map<BodyPart, Float>> = mapOf(
            Sensitivity.RELAXED to mapOf(
                BodyPart.FEMALE_GENITALIA_EXPOSED to 0.70f, BodyPart.MALE_GENITALIA_EXPOSED to 0.80f,
                BodyPart.ANUS_EXPOSED to 0.70f,
            ),
            Sensitivity.BALANCED to mapOf(
                BodyPart.FEMALE_GENITALIA_EXPOSED to 0.55f, BodyPart.MALE_GENITALIA_EXPOSED to 0.75f,
                BodyPart.ANUS_EXPOSED to 0.55f, BodyPart.FEMALE_BREAST_EXPOSED to 0.55f,
                BodyPart.BUTTOCKS_EXPOSED to 0.60f,
            ),
            Sensitivity.STRICT to mapOf(
                BodyPart.FEMALE_GENITALIA_EXPOSED to 0.40f, BodyPart.MALE_GENITALIA_EXPOSED to 0.65f,
                BodyPart.ANUS_EXPOSED to 0.40f, BodyPart.FEMALE_BREAST_EXPOSED to 0.40f,
                BodyPart.BUTTOCKS_EXPOSED to 0.45f,
                BodyPart.FEMALE_GENITALIA_COVERED to 0.60f, BodyPart.BUTTOCKS_COVERED to 0.65f,
            ),
        )
    }
}
