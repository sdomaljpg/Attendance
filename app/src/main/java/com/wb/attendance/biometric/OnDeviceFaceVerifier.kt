package com.wb.attendance.biometric

import android.graphics.PointF
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import com.wb.attendance.data.model.LivenessFeedback
import com.wb.attendance.data.model.LivenessStep
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * 100% On-Device ML Kit Face Liveness & Landmark Geometry Verifier.
 * Zero paid APIs, zero Firebase Storage images — stores only a compact CSV float vector in Firestore.
 */
class OnDeviceFaceVerifier(
    private val enrolledVectorCsv: String?,
    private val enrollmentMode: Boolean = false
) {
    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(0.28f)
            .enableTracking()
            .build()
    )

    private var currentStep = LivenessStep.CENTER_FACE
    private var sawEyesClosed = false
    private var sawBlinkCompleted = false
    private var sawHeadTurned = false

    companion object {
        const val MATCH_THRESHOLD = 0.965
    }

    fun reset() {
        currentStep = LivenessStep.CENTER_FACE
        sawEyesClosed = false
        sawBlinkCompleted = false
        sawHeadTurned = false
    }

    @OptIn(ExperimentalGetImage::class)
    fun processFrame(
        imageProxy: ImageProxy,
        onResult: (LivenessFeedback) -> Unit
    ) {
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        detector.process(inputImage)
            .addOnSuccessListener { faces ->
                if (faces.isEmpty()) {
                    onResult(
                        LivenessFeedback(
                            step = currentStep,
                            message = "Position your face inside the front camera frame"
                        )
                    )
                    return@addOnSuccessListener
                }
                if (faces.size > 1) {
                    onResult(
                        LivenessFeedback(
                            step = currentStep,
                            message = "Only one face should be visible in the frame"
                        )
                    )
                    return@addOnSuccessListener
                }

                val face = faces.first()
                onResult(evaluateFace(face))
            }
            .addOnFailureListener { e ->
                onResult(
                    LivenessFeedback(
                        step = currentStep,
                        message = "Face detector error: ${e.localizedMessage ?: "Retry"}"
                    )
                )
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    private fun evaluateFace(face: Face): LivenessFeedback {
        val yaw = face.headEulerAngleY
        val roll = face.headEulerAngleZ
        val leftEyeOpen = face.leftEyeOpenProbability
        val rightEyeOpen = face.rightEyeOpenProbability

        when (currentStep) {
            LivenessStep.CENTER_FACE -> {
                if (abs(yaw) < 10f && abs(roll) < 10f && extractGeometryVector(face) != null) {
                    currentStep = LivenessStep.BLINK_EYES
                    return LivenessFeedback(
                        step = LivenessStep.BLINK_EYES,
                        message = "Liveness Check 1/2: Please blink both eyes naturally"
                    )
                }
                return LivenessFeedback(
                    step = LivenessStep.CENTER_FACE,
                    message = "Look straight at the front camera with good lighting"
                )
            }

            LivenessStep.BLINK_EYES -> {
                if (leftEyeOpen != null && rightEyeOpen != null) {
                    if (leftEyeOpen < 0.25f && rightEyeOpen < 0.25f) {
                        sawEyesClosed = true
                    } else if (sawEyesClosed && leftEyeOpen > 0.70f && rightEyeOpen > 0.70f) {
                        sawBlinkCompleted = true
                        currentStep = LivenessStep.TURN_HEAD
                        return LivenessFeedback(
                            step = LivenessStep.TURN_HEAD,
                            message = "Liveness Check 2/2: Slightly turn head left/right, then look straight"
                        )
                    }
                }
                return LivenessFeedback(
                    step = LivenessStep.BLINK_EYES,
                    message = if (sawEyesClosed) "Now open your eyes" else "Liveness Check 1/2: Blink both eyes"
                )
            }

            LivenessStep.TURN_HEAD -> {
                if (!sawHeadTurned && abs(yaw) >= 12f) {
                    sawHeadTurned = true
                }
                if (sawHeadTurned && abs(yaw) <= 8f) {
                    val liveVector = extractGeometryVector(face)
                        ?: return LivenessFeedback(
                            step = LivenessStep.TURN_HEAD,
                            message = "Hold steady facing forward so landmarks lock"
                        )

                    val csv = serializeVector(liveVector)
                    if (enrollmentMode) {
                        currentStep = LivenessStep.VERIFIED
                        return LivenessFeedback(
                            step = LivenessStep.VERIFIED,
                            message = "Facial landmark vector enrolled successfully",
                            matchScore = 1.0,
                            extractedVector = csv,
                            isMatched = true
                        )
                    }

                    val enrolled = parseVector(enrolledVectorCsv)
                    if (enrolled == null) {
                        return LivenessFeedback(
                            step = LivenessStep.TURN_HEAD,
                            message = "No facial vector enrolled. Contact Executive Officer.",
                            matchScore = 0.0,
                            isMatched = false
                        )
                    }

                    val score = cosineSimilarity(liveVector, enrolled)
                    return if (score >= MATCH_THRESHOLD) {
                        currentStep = LivenessStep.VERIFIED
                        LivenessFeedback(
                            step = LivenessStep.VERIFIED,
                            message = "Face matched (${String.format("%.1f", score * 100)}%)",
                            matchScore = score,
                            extractedVector = csv,
                            isMatched = true
                        )
                    } else {
                        LivenessFeedback(
                            step = LivenessStep.TURN_HEAD,
                            message = "Face mismatch (${String.format("%.1f", score * 100)}%). Center face and retry.",
                            matchScore = score,
                            isMatched = false
                        )
                    }
                }

                return LivenessFeedback(
                    step = LivenessStep.TURN_HEAD,
                    message = if (sawHeadTurned) {
                        "Great! Now face straight forward to verify"
                    } else {
                        "Liveness Check 2/2: Turn head slightly left or right"
                    }
                )
            }

            LivenessStep.VERIFIED -> {
                return LivenessFeedback(
                    step = LivenessStep.VERIFIED,
                    message = "Biometric verification complete",
                    matchScore = 1.0,
                    isMatched = true
                )
            }
        }
    }

    /**
     * Computes scale- and translation-invariant facial landmark ratios normalized by inter-ocular distance.
     */
    fun extractGeometryVector(face: Face): DoubleArray? {
        val leftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position ?: return null
        val rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position ?: return null
        val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position ?: return null
        val mouthLeft = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position ?: return null
        val mouthRight = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position ?: return null
        val mouthBottom = face.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position ?: return null
        val leftCheek = face.getLandmark(FaceLandmark.LEFT_CHEEK)?.position ?: return null
        val rightCheek = face.getLandmark(FaceLandmark.RIGHT_CHEEK)?.position ?: return null

        val eyeSpan = dist(leftEye, rightEye)
        if (eyeSpan < 12f) return null

        val eyeMid = PointF((leftEye.x + rightEye.x) / 2f, (leftEye.y + rightEye.y) / 2f)
        val mouthMid = PointF((mouthLeft.x + mouthRight.x) / 2f, (mouthLeft.y + mouthRight.y) / 2f)

        val raw = doubleArrayOf(
            dist(leftEye, nose) / eyeSpan,
            dist(rightEye, nose) / eyeSpan,
            dist(eyeMid, nose) / eyeSpan,
            dist(nose, mouthMid) / eyeSpan,
            dist(nose, mouthBottom) / eyeSpan,
            dist(mouthLeft, mouthRight) / eyeSpan,
            dist(leftEye, mouthLeft) / eyeSpan,
            dist(rightEye, mouthRight) / eyeSpan,
            dist(leftCheek, rightCheek) / eyeSpan,
            dist(leftCheek, nose) / eyeSpan,
            dist(rightCheek, nose) / eyeSpan,
            dist(eyeMid, mouthBottom) / eyeSpan
        )

        val norm = sqrt(raw.sumOf { it * it })
        if (norm == 0.0) return null
        return raw.map { it / norm }.toDoubleArray()
    }

    private fun dist(a: PointF, b: PointF): Double =
        hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble())

    fun serializeVector(vec: DoubleArray): String =
        vec.joinToString(",") { String.format("%.5f", it) }

    fun parseVector(csv: String?): DoubleArray? {
        if (csv.isNullOrBlank()) return null
        return try {
            val arr = csv.split(",").map { it.trim().toDouble() }.toDoubleArray()
            if (arr.size == 12) arr else null
        } catch (_: Exception) {
            null
        }
    }

    fun cosineSimilarity(a: DoubleArray, b: DoubleArray): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        var dot = 0.0
        var magA = 0.0
        var magB = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            magA += a[i] * a[i]
            magB += b[i] * b[i]
        }
        val denom = sqrt(magA) * sqrt(magB)
        return if (denom == 0.0) 0.0 else (dot / denom).coerceIn(0.0, 1.0)
    }

    fun close() {
        detector.close()
    }
}
