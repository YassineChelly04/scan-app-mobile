package com.scanni.app.ui.scanner

import android.annotation.SuppressLint
import android.content.Context
import android.util.Size
import android.view.MotionEvent
import android.view.OrientationEventListener
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.common.util.concurrent.ListenableFuture
import com.scanni.app.core.geometry.Quad
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** Owns the CameraX use cases for the scanner screen. */
class ScannerCameraController {

    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var previewView: PreviewView? = null
    private var orientation: OrientationEventListener? = null
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var focusedAt: Quad? = null

    /** Clockwise turn (0/90/180/270) that makes a photo upright for how the phone is held. */
    var heldRotation = 0
        private set

    /** All three outputs are 4:3, so the outline, the preview and the photo line up. */
    @SuppressLint("ClickableViewAccessibility")
    suspend fun bind(
        context: Context,
        lifecycleOwner: LifecycleOwner,
        view: PreviewView,
        analyzer: ImageAnalysis.Analyzer,
    ) {
        val cameraProvider = ProcessCameraProvider.getInstance(context).await(context)
        provider = cameraProvider
        previewView = view

        val fourByThree = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        val preview = Preview.Builder()
            .setResolutionSelector(fourByThree.build())
            .build()
            .also { it.setSurfaceProvider(view.surfaceProvider) }
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(960, 720),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                        ),
                    )
                    .build(),
            )
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { it.setAnalyzer(analysisExecutor, analyzer) }
        val capture = ImageCapture.Builder()
            .setResolutionSelector(fourByThree.build())
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setJpegQuality(95)
            .build()
        imageCapture = capture

        cameraProvider.unbindAll()
        camera = cameraProvider.bindToLifecycle(
            lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis,
        )

        orientation = object : OrientationEventListener(context) {
            override fun onOrientationChanged(degrees: Int) {
                // Unknown while the phone lies flat over a table: keep the last answer.
                if (degrees == ORIENTATION_UNKNOWN) return
                val nearest = ((degrees + 45) / 90 * 90) % 360
                val off = minOf(Math.floorMod(degrees - nearest, 360), Math.floorMod(nearest - degrees, 360))
                if (off <= 30) heldRotation = nearest
            }
        }.also { if (it.canDetectOrientation()) it.enable() }

        view.setOnTouchListener { v, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                focus(event.x, event.y)
                v.performClick()
            }
            true
        }
    }

    fun takePicture(context: Context, target: File, onSaved: (File) -> Unit, onError: (Exception) -> Unit) {
        val capture = imageCapture ?: return onError(IllegalStateException("Camera not bound"))
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(target).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) = onSaved(target)
                override fun onError(exception: ImageCaptureException) = onError(exception)
            },
        )
    }

    fun setTorch(enabled: Boolean) {
        camera?.cameraControl?.enableTorch(enabled)
    }

    /** Focuses and exposes for a newly found page, not for every small movement. */
    fun focusOn(quad: Quad) {
        val view = previewView ?: return
        val before = focusedAt
        if (before != null && before.maxCornerDistance(quad) < 0.2f) return
        focusedAt = quad
        val x = quad.corners.map { it.x }.average().toFloat()
        val y = quad.corners.map { it.y }.average().toFloat()
        focus(x * view.width, y * view.height)
    }

    private fun focus(x: Float, y: Float) {
        val view = previewView ?: return
        val control = camera?.cameraControl ?: return
        val point = view.meteringPointFactory.createPoint(x, y)
        control.startFocusAndMetering(
            FocusMeteringAction.Builder(point).setAutoCancelDuration(3, TimeUnit.SECONDS).build(),
        )
    }

    fun release() {
        orientation?.disable()
        runCatching { provider?.unbindAll() }
        analysisExecutor.shutdown()
        camera = null
        imageCapture = null
        provider = null
        previewView = null
    }
}

private suspend fun <T> ListenableFuture<T>.await(context: Context): T =
    suspendCancellableCoroutine { continuation ->
        addListener(
            {
                try {
                    continuation.resume(get())
                } catch (t: Throwable) {
                    continuation.resumeWithException(t)
                }
            },
            ContextCompat.getMainExecutor(context),
        )
        continuation.invokeOnCancellation { cancel(false) }
    }
