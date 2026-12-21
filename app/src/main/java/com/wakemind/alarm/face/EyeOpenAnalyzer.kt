package com.wakemind.alarm.face

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.atomic.AtomicBoolean

class EyeOpenAnalyzer(
    private val listener: Listener
) : ImageAnalysis.Analyzer {

    enum class State {
        NO_FACE,
        EYES_CLOSED,
        EYES_OPEN
    }

    interface Listener {
        fun onFaceState(state: State, heldMillis: Long)
        fun onVerified()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val verified = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)

    @Volatile
    private var eyesOpenSince = 0L

    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
            .setMinFaceSize(0.2f)
            .build()
    )

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {

        val media = imageProxy.image

        if (media == null || verified.get() || closed.get()) {
            imageProxy.close()
            return
        }

        val image = InputImage.fromMediaImage(
            media,
            imageProxy.imageInfo.rotationDegrees
        )

        detector.process(image)
            .addOnSuccessListener { faces ->
                handleFaces(faces)
            }
            .addOnFailureListener {
                eyesOpenSince = 0L
                postState(State.NO_FACE, 0L)
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    private fun handleFaces(faces: List<Face>) {

        if (verified.get() || closed.get()) return

        val face = faces.maxByOrNull {
            it.boundingBox.width() * it.boundingBox.height()
        }

        if (face == null) {
            eyesOpenSince = 0L
            postState(State.NO_FACE, 0L)
            return
        }

        val left = face.leftEyeOpenProbability
        val right = face.rightEyeOpenProbability

        val bothOpen = left != null &&
            right != null &&
            left > EYE_OPEN_THRESHOLD &&
            right > EYE_OPEN_THRESHOLD

        if (!bothOpen) {
            eyesOpenSince = 0L
            postState(State.EYES_CLOSED, 0L)
            return
        }

        val now = SystemClock.elapsedRealtime()

        if (eyesOpenSince == 0L) {
            eyesOpenSince = now
        }

        val held = now - eyesOpenSince

        if (held >= REQUIRED_MILLIS) {
            if (verified.compareAndSet(false, true)) {
                mainHandler.post {
                    listener.onFaceState(State.EYES_OPEN, REQUIRED_MILLIS)
                    listener.onVerified()
                }
            }
            return
        }

        postState(State.EYES_OPEN, held)
    }

    private fun postState(state: State, held: Long) {
        if (verified.get() || closed.get()) return
        mainHandler.post {
            if (!verified.get() && !closed.get()) {
                listener.onFaceState(state, held)
            }
        }
    }

    fun close() {
        if (closed.compareAndSet(false, true)) {
            try {
                detector.close()
            } catch (e: Exception) {
            }
        }
    }

    companion object {
        const val EYE_OPEN_THRESHOLD = 0.7f
        const val REQUIRED_MILLIS = 1500L
    }
}
