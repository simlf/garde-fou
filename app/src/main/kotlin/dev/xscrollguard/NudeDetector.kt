package dev.xscrollguard

// Adapted from NoXXX vision/NudeDetector.kt at fdb1f105 (GPL-3.0); see NOTICE.md.

import android.content.Context
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import dev.xscrollguard.vision.Colour
import dev.xscrollguard.vision.Scores
import dev.xscrollguard.vision.YoloDecoder
import java.io.Closeable
import java.io.File

/** Runs the bundled NudeNet detector with LiteRT on the CPU. Use from one thread. */
class NudeDetector(context: Context, asset: String, threads: Int) : Closeable {
    // CompiledModel, not LiteRT's older Interpreter: that one never hands its thread count to XNNPACK,
    // the engine that does the work, and has no way to ask for half precision.
    private val model = CompiledModel.create(
        context.assets,
        asset,
        CompiledModel.Options(Accelerator.CPU).apply {
            cpuOptions = CompiledModel.CpuOptions(numThreads = threads, xnnPackFlags = xnnPackFlags())
        },
    )
    private val inputs = model.createInputBuffers()
    private val outputs = model.createOutputBuffers()

    /** Edge of the square input. */
    val side: Int = checkNotNull(model.getInputTensorType(INPUT).layout).dimensions[1] // [1, side, side, 3], float32 RGB 0..1
    private val rows = checkNotNull(model.getOutputTensorType(OUTPUT).layout).dimensions[1] // [1, rows, anchors]
    private val input = FloatArray(side * side * 3)

    /** [pixels] is ARGB, side * side: the window letterboxed into the top-left corner on black. */
    fun detect(pixels: IntArray): Scores {
        var at = 0
        for (px in pixels) {
            input[at++] = ((px shr 16) and 0xFF) / 255f
            input[at++] = ((px shr 8) and 0xFF) / 255f
            input[at++] = (px and 0xFF) / 255f
        }
        inputs[0].writeFloat(input)
        model.run(inputs, outputs)
        val output = outputs[0].readFloat()
        val anchors = output.size / rows
        val found = YoloDecoder.decode(Array(rows) { output.copyOfRange(it * anchors, (it + 1) * anchors) })
        return Scores(Colour.mark(found, pixels, side))
    }

    /** The buffers first: they belong to the model. */
    override fun close() {
        (inputs + outputs).forEach { it.close() }
        model.close()
    }

    private companion object {
        // The tensors' names in the bundled model.
        const val INPUT = "images"
        const val OUTPUT = "Identity"

        /** XNNPACK's own default, which any given flags replace: both kinds of 8-bit integers. */
        const val XNNPACK_DEFAULT = 0x3
        const val XNNPACK_FORCE_HALF_PRECISION = 0x4

        /**
         * Half precision where the processor computes in it (ARMv8.2, asimdhp): on a Pixel 6a it takes a third
         * off each run. Forced on any other processor it would not fall back, every run would fail.
         */
        fun xnnPackFlags(): Int {
            val halfPrecision = runCatching { File("/proc/cpuinfo").readText().contains(" asimdhp") }.getOrDefault(false)
            return if (halfPrecision) XNNPACK_DEFAULT or XNNPACK_FORCE_HALF_PRECISION else XNNPACK_DEFAULT
        }
    }
}
