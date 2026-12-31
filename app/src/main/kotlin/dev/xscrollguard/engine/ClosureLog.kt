package dev.xscrollguard.engine

import dev.xscrollguard.vision.BodyPart
import dev.xscrollguard.vision.Sensitivity

/** What closed the app: its own adult-content label, or the picture check at one of its settings. */
enum class ClosureRule {
    LABEL, RELAXED, BALANCED, STRICT, STRICT_BROWSER;

    companion object {
        /** The picture check's rule; only Strict has a softer one for browsers. */
        fun of(sensitivity: Sensitivity, inBrowser: Boolean): ClosureRule = when (sensitivity) {
            Sensitivity.RELAXED -> RELAXED
            Sensitivity.BALANCED -> BALANCED
            Sensitivity.STRICT -> if (inBrowser) STRICT_BROWSER else STRICT
        }
    }
}

/**
 * One closure by the adult-content check, kept so that a wrong one can be explained. Nothing of what was
 * on screen: no picture, address, search or text. [part] and [score] are the picture check's read.
 */
data class Closure(
    val atMs: Long,
    val packageName: String,
    val rule: ClosureRule,
    val part: BodyPart? = null,
    val score: Float? = null,
)

/** The closures of the last 7 days, stored one to a line. */
object ClosureLog {
    private const val KEEP_MS = 7 * 24 * 60 * 60_000L

    fun kept(closures: List<Closure>, nowMs: Long): List<Closure> = closures.filter { nowMs - it.atMs < KEEP_MS }

    fun encode(closures: List<Closure>): String = closures.joinToString("\n") {
        listOf(it.atMs, it.packageName, it.rule.name, it.part?.name.orEmpty(), it.score ?: "").joinToString(" ")
    }

    /** A line another version wrote in another shape is dropped. */
    fun decode(stored: String): List<Closure> = stored.lines().mapNotNull { line ->
        val fields = line.split(' ')
        if (fields.size != 5) return@mapNotNull null
        Closure(
            atMs = fields[0].toLongOrNull() ?: return@mapNotNull null,
            packageName = fields[1],
            rule = ClosureRule.entries.firstOrNull { it.name == fields[2] } ?: return@mapNotNull null,
            part = BodyPart.entries.firstOrNull { it.name == fields[3] },
            score = fields[4].toFloatOrNull(),
        )
    }
}
