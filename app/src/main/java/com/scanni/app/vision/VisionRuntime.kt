package com.scanni.app.vision

import android.util.Log
import org.opencv.android.OpenCVLoader
import org.opencv.core.Core

/**
 * Loads the bundled OpenCV native library once. Every OpenCV call site checks
 * [isAvailable] so the app keeps working (without edge detection/perspective
 * correction) on the rare devices where the native library fails to load.
 */
object VisionRuntime {

    @Volatile
    var isAvailable: Boolean = false
        private set

    private var tried = false

    /** Loads once; later calls wait for that load, so call it off the main thread. */
    @Synchronized
    fun init() {
        if (tried || isAvailable) return
        tried = true
        isAvailable = runCatching { OpenCVLoader.initLocal() }
            .onFailure { Log.e(TAG, "OpenCV failed to load", it) }
            .getOrDefault(false)
        // More threads mostly spin while waiting for each other on phone processors.
        if (isAvailable) Core.setNumThreads(THREADS)
        Log.i(TAG, "OpenCV available: $isAvailable")
    }

    private const val TAG = "VisionRuntime"
    private const val THREADS = 2
}
