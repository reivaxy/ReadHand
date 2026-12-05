package fr.reivaxy.readhand

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import java.util.concurrent.Executors

data class DetectionState(val ready: Boolean = false, val count: Int? = null, val error: String? = null)

/** All inference and model lifetime operations run on one worker, never the UI thread. */
class HandCameraSession(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val previewView: PreviewView,
    private val lens: Int,
    private val onState: (DetectionState) -> Unit
) : AutoCloseable {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = ContextCompat.getMainExecutor(context)
    private val stableCount = StableFingerCount()
    private var landmarker: HandLandmarker? = null
    private var provider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var analysis: ImageAnalysis? = null
    private var lastTimestamp = -1L
    private var lastState: DetectionState? = null
    @Volatile private var closed = false
    @Volatile private var failed = false

    fun start() {
        worker.execute {
            try {
                landmarker = HandLandmarker.createFromOptions(
                    context.applicationContext,
                    HandLandmarker.HandLandmarkerOptions.builder()
                        .setBaseOptions(BaseOptions.builder()
                            .setModelAssetPath("hand_landmarker.task").build())
                        .setRunningMode(RunningMode.VIDEO)
                        .setNumHands(1)
                        .setMinHandDetectionConfidence(0.6f)
                        .setMinHandPresenceConfidence(0.6f)
                        .setMinTrackingConfidence(0.5f)
                        .build()
                )
                main.execute { if (!closed) bindCamera() }
            } catch (e: Exception) {
                fail("Could not start hand detection. Please retry.", e)
            }
        }
    }

    private fun bindCamera() {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (closed) return@addListener
            try {
                val cameraProvider = future.get()
                provider = cameraProvider
                val selector = CameraSelector.Builder().requireLensFacing(lens).build()
                if (!cameraProvider.hasCamera(selector)) {
                    fail("This camera is unavailable. Try flipping the camera.")
                    return@addListener
                }
                val rotation = previewView.display?.rotation ?: android.view.Surface.ROTATION_0
                val cameraPreview = Preview.Builder().setTargetRotation(rotation).build()
                val cameraAnalysis = ImageAnalysis.Builder()
                    .setTargetRotation(rotation)
                    .setResolutionSelector(ResolutionSelector.Builder()
                        .setResolutionStrategy(ResolutionStrategy(Size(640, 480),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
                preview = cameraPreview
                analysis = cameraAnalysis
                cameraPreview.setSurfaceProvider(previewView.surfaceProvider)
                cameraAnalysis.setAnalyzer(worker, ::analyze)
                cameraProvider.bindToLifecycle(owner, selector, cameraPreview, cameraAnalysis)
            } catch (e: Exception) {
                fail("Could not open the camera. Check camera access and retry.", e)
            }
        }, main)
    }

    private fun analyze(frame: ImageProxy) {
        var source: Bitmap? = null
        var upright: Bitmap? = null
        try {
            if (closed || failed) return
            source = frame.toBitmap()
            upright = if (frame.imageInfo.rotationDegrees == 0) source else Bitmap.createBitmap(
                source, 0, 0, source.width, source.height,
                Matrix().apply { postRotate(frame.imageInfo.rotationDegrees.toFloat()) }, true
            )
            val image = BitmapImageBuilder(upright).build()
            try {
                // VIDEO mode preserves tracking; CameraX drops queued frames to keep latency low.
                val timestamp = maxOf(SystemClock.uptimeMillis(), lastTimestamp + 1)
                lastTimestamp = timestamp
                val result = landmarker!!.detectForVideo(image, timestamp)
                val points = result.worldLandmarks().firstOrNull()
                val count = points?.let { hand ->
                    FingerCounter.count(hand.map { HandPoint(it.x(), it.y(), it.z()) })
                }
                publish(DetectionState(ready = true, count = stableCount.update(count, timestamp)))
            } finally {
                image.close()
            }
        } catch (e: Exception) {
            fail("Hand detection stopped. Please retry.", e)
        } finally {
            if (upright !== source) upright?.recycle()
            source?.recycle()
            frame.close()
        }
    }

    private fun publish(state: DetectionState) {
        main.execute {
            if (!closed && state != lastState && (!failed || state.error != null)) {
                lastState = state
                onState(state)
            }
        }
    }

    private fun fail(message: String, error: Exception? = null) {
        failed = true
        Log.e("ReadHand", message, error)
        publish(DetectionState(error = message))
    }

    override fun close() {
        closed = true
        analysis?.clearAnalyzer()
        val bound = listOfNotNull(preview, analysis)
        if (bound.isNotEmpty()) provider?.unbind(*bound.toTypedArray())
        // Close only after any in-flight inference completes.
        worker.execute { landmarker?.close(); landmarker = null }
        worker.shutdown()
    }
}