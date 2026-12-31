package dev.xscrollguard

// Adapted from NoXXX vision/ScreenScanner.kt at fdb1f105 (GPL-3.0); see NOTICE.md.

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresApi
import dev.xscrollguard.engine.NsfwConfig
import dev.xscrollguard.vision.Letterbox
import dev.xscrollguard.vision.Scores
import dev.xscrollguard.vision.Sensitivity
import dev.xscrollguard.vision.Tiles
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Pictures one app window and runs the model on it. The picture stays in memory: nothing here writes
 * it anywhere or logs what it shows.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class ScreenScanner(private val service: AccessibilityService, private val config: NsfwConfig) {
    private val worker = Executors.newSingleThreadExecutor()
    // A picture can still arrive after close(); handing it to a shut-down executor would throw on the
    // main thread and take the service down.
    private val callbacks = Executor { task -> if (!worker.isShutdown) runCatching { worker.execute(task) } }
    private val main = Handler(Looper.getMainLooper())

    /** Counts the apps left, so a picture asked for before the last [forget] is dropped unread. */
    @Volatile
    private var visit = 0

    // The fields below belong to the worker thread.
    private var detector: NudeDetector? = null
    private var lastPixels: IntArray? = null
    private var lastScores: Scores? = null
    private var lastSensitivity: Sensitivity? = null
    private var lastInBrowser = false

    /**
     * Calls [onResult] once on the main thread: what the window shows, or null when it could not be
     * checked (a secure window, or Android refused the picture).
     */
    fun scan(windowId: Int, sensitivity: Sensitivity, inBrowser: Boolean, onResult: (Scores?) -> Unit) {
        val reply = { scores: Scores? -> main.post { onResult(scores) }; Unit }
        val asked = visit
        try {
            service.takeScreenshotOfWindow(windowId, callbacks, object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    val scores = try {
                        if (asked == visit) check(screenshot, sensitivity, inBrowser) else null.also { screenshot.hardwareBuffer.close() }
                    } catch (e: Throwable) {
                        // Throwable: running out of memory or a missing native library must not kill the guard.
                        Log.w(TAG, "picture check failed", e)
                        null
                    }
                    reply(scores)
                }

                override fun onFailure(errorCode: Int) = reply(null)
            })
        } catch (e: Exception) {
            Log.w(TAG, "picture refused", e)
            reply(null)
        }
    }

    /**
     * Drops everything that holds the last picture, once the app it shows is left. The model goes too:
     * its own input buffer keeps a copy.
     */
    fun forget() {
        visit++
        callbacks.execute {
            lastPixels = null
            lastScores = null
            detector?.close()
            detector = null
        }
    }

    fun close() {
        forget()
        worker.shutdown()
    }

    private fun check(screenshot: ScreenshotResult, sensitivity: Sensitivity, inBrowser: Boolean): Scores? {
        val window = screenshot.hardwareBuffer.use { buffer ->
            val hardware = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace) ?: return null
            hardware.copy(Bitmap.Config.ARGB_8888, false).also { hardware.recycle() }
        }
        val model = detector ?: NudeDetector(service, config.modelAsset, config.threads).also { detector = it }
        val side = model.side
        val pixels = IntArray(side * side)
        val (w, h) = Letterbox.fit(window.width, window.height, side)
        read(window, w, h, pixels, side)
        // Compared on the whole window at the model's size: a change too small to show there is not
        // worth another look, closer or not.
        lastScores?.let {
            if (sensitivity == lastSensitivity && inBrowser == lastInBrowser && pixels.contentEquals(lastPixels)) {
                window.recycle()
                return it
            }
        }
        val started = SystemClock.elapsedRealtime()
        var looks = 1
        val scores = model.detect(pixels).lookingCloser(
            sensitivity,
            Tiles.squares(window.width, window.height).asSequence().map { tile ->
                val part = IntArray(side * side)
                val crop = Bitmap.createBitmap(window, tile.x, tile.y, tile.size, tile.size)
                read(crop, side, side, part, side)
                if (crop !== window) crop.recycle()
                looks++
                model.detect(part)
            },
            inBrowser,
        )
        window.recycle()
        Log.d(TAG, "model ran $looks times in ${SystemClock.elapsedRealtime() - started} ms")
        lastPixels = pixels
        lastScores = scores
        lastSensitivity = sensitivity
        lastInBrowser = inBrowser
        return scores
    }

    /** Puts [source], shrunk to [w] x [h], at the top left of the model's [side] square of [pixels]. */
    private fun read(source: Bitmap, w: Int, h: Int, pixels: IntArray, side: Int) {
        val small = shrink(source, w, h)
        small.getPixels(pixels, 0, side, 0, 0, w, h)
        if (small !== source) small.recycle()
    }

    /**
     * Halves until within 2x of the target, then scales the rest of the way: one bilinear step from a
     * phone screen down to 320 px skips most pixels. Leaves [source] to the caller.
     */
    private fun shrink(source: Bitmap, w: Int, h: Int): Bitmap {
        var current = source
        while (current.width > w * 2 && current.height > h * 2) {
            current = scaled(current, current.width / 2, current.height / 2, source)
        }
        return scaled(current, w, h, source)
    }

    private fun scaled(step: Bitmap, w: Int, h: Int, keep: Bitmap): Bitmap =
        Bitmap.createScaledBitmap(step, w, h, true).also { if (it !== step && step !== keep) step.recycle() }

    private companion object {
        const val TAG = "XsgPicture"
    }
}
