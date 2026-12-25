package com.eskerra.go.perf

import android.app.Activity
import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.PixelCopy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Samples what the window really shows as fast as PixelCopy allows and keeps each distinct picture.
 * One user action should produce one visual change; every further one is a visible pop-in.
 */
internal class FrameRecorder(private val activity: Activity) : AutoCloseable {
    class Change(val atMs: Long, val changedPercent: Double, val bitmap: Bitmap)
    class Recording(val changes: List<Change>, val samples: Int)

    private val thread = HandlerThread("frame-recorder").apply { start() }
    private val handler = Handler(thread.looper)

    /**
     * [action] runs on the UI thread, or here when [onUiThread] is false (accessibility clicks).
     * Ends early once the picture has changed and then stood still for [quietMs].
     */
    fun record(
        durationMs: Long,
        onUiThread: Boolean = true,
        quietMs: Long = durationMs,
        action: () -> Unit
    ): Recording {
        var previous = capture()
        val changes = mutableListOf<Change>()
        var samples = 0
        val start = SystemClock.uptimeMillis()
        if (onUiThread) activity.runOnUiThread(action) else action()
        fun settled(now: Long) = changes.any { it.changedPercent > NOISE_PERCENT } &&
            now - changes.last().atMs > quietMs
        while (true) {
            val now = SystemClock.uptimeMillis() - start
            if (now >= durationMs || settled(now)) break
            val frame = capture()
            val at = SystemClock.uptimeMillis() - start
            samples++
            val percent = changedPercent(previous, frame)
            if (percent > 0.0) {
                changes += Change(at, percent, frame)
                previous = frame
            }
        }
        return Recording(changes, samples)
    }

    private fun capture(): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        if (activity.window.peekDecorView()?.isAttachedToWindow != true) return bitmap
        val done = CountDownLatch(1)
        var result = -1
        try {
            PixelCopy.request(activity.window, bitmap, {
                result = it
                done.countDown()
            }, handler)
        } catch (_: IllegalArgumentException) {
            return bitmap // No surface yet.
        }
        check(done.await(5, TimeUnit.SECONDS)) { "PixelCopy timed out" }
        // Before its first frame the window has nothing to copy; that is an empty picture.
        check(result == PixelCopy.SUCCESS || result == PixelCopy.ERROR_SOURCE_NO_DATA) {
            "PixelCopy failed: $result"
        }
        return bitmap
    }

    private fun changedPercent(a: Bitmap, b: Bitmap): Double {
        val left = IntArray(WIDTH * HEIGHT).also { a.getPixels(it, 0, WIDTH, 0, 0, WIDTH, HEIGHT) }
        val right = IntArray(WIDTH * HEIGHT).also { b.getPixels(it, 0, WIDTH, 0, 0, WIDTH, HEIGHT) }
        return left.indices.count { left[it] != right[it] } * 100.0 / left.size
    }

    override fun close() {
        thread.quitSafely()
    }

    private companion object {
        /** The back button's own change, which comes ahead of the content. */
        const val NOISE_PERCENT = 0.1
        const val WIDTH = 270
        const val HEIGHT = 600
    }
}
