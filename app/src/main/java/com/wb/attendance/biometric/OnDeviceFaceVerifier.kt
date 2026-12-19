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
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 100% On-Device ML Kit Face Liveness & Landmark Geometry Verifier.
 * Zero paid APIs, zero Firebase Storage images — stores only a compact CSV float vector in Firestore.
 *
 * Enrollment mode uses a streamlined guided flow:
 *   1. Center face inside oval guide
 *   2. Slow natural eye blink (forgiving thresholds tuned for real phones/glasses)
 *      — OR instant manual still-photo capture once face is detected.
 *
 * Verification mode (daily punch) keeps blink + gentle head-turn anti-spoofing.
 */
class OnDeviceFaceVerifier(
    private val enrolledVectorCsv: String?,
    private val enrollmentMode: Boolean = false
) {
    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(0.18f)
            .enableTracking()
            .build()
    )

    private var currentStep = LivenessStep.CENTER_FACE
    private var sawEyesClosed = false
    private var sawBlinkCompleted = false
    private var sawHeadTurned = false
    private var lastValidVectorCsv: String? = null
    private var lastCenteredTimestampMs: Long = 0L
    private var isClosed = false

    companion object {
        const val MATCH_THRESHOLD = 0.965

        // Real-world blink thresholds tuned for mobile front cameras, dim lighting & eyeglasses
        private const val EYE_CLOSED_BOTH_THRESHOLD = 0.42f
        private const val EYE_CLOSED_SINGLE_THRESHOLD = 0.30f
        private const val EYE_CLOSED_AVG_THRESHOLD = 0.45f
        private const val EYE_REOPEN_THRESHOLD = 0.55f
    }

    fun reset() {
        currentStep = LivenessStep.CENTER_FACE
        sawEyesClosed = false
        sawBlinkCompleted = false
        sawHeadTurned = false
        lastValidVectorCsv = null
        lastCenteredTimestampMs = 0L
    }

    /**
     * Returns the most recently extracted valid 12-dimension facial landmark vector
     * for manual still-photo registration capture.
     */
    fun getLatestCapturedVector(): String? = lastValidVectorCsv

    @OptIn(ExperimentalGetImage::class)
    fun processFrame(
        imageProxy: ImageProxy,
        onResult: (LivenessFeedback) -> Unit
    ) {
        if (isClosed) {
            imageProxy.close()
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        detector.process(inputImage)
            .addOnSuccessListener { faces ->
                if (isClosed) return@addOnSuccessListener
                if (faces.isEmpty()) {
                    onResult(
                        LivenessFeedback(
                            step = currentStep,
                            message = "Center your face inside the oval guide with good lighting",
                            faceDetected = false,
                            canManualCapture = enrollmentMode && lastValidVectorCsv != null
                        )
                    )
                    return@addOnSuccessListener
                }
                if (faces.size > 1) {
                    onResult(
                        LivenessFeedback(
                            step = currentStep,
                            message = "Only one face should be visible in the camera frame",
                            faceDetected = false,
                            canManualCapture = false
                        )
                    )
                    return@addOnSuccessListener
                }

                val face = faces.first()
                onResult(evaluateFace(face))
            }
            .addOnFailureListener { e ->
                if (isClosed) return@addOnFailureListener
                onResult(
                    LivenessFeedback(
                        step = currentStep,
                        message = "Camera scan issue: ${e.localizedMessage ?: "Hold steady and retry"}",
                        faceDetected = false,
                        canManualCapture = enrollmentMode && lastValidVectorCsv != null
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

        // Always cache the best available facial vector when the user looks reasonably straight
        val extracted = extractGeometryVector(face)
        if (extracted != null && abs(yaw) < 22f && abs(roll) < 22f) {
            lastValidVectorCsv = serializeVector(extracted)
            lastCenteredTimestampMs = System.currentTimeMillis()
        }

        val canManual = enrollmentMode && lastValidVectorCsv != null

        when (currentStep) {
            LivenessStep.CENTER_FACE -> {
                if (abs(yaw) < 18f && abs(roll) < 18f && lastValidVectorCsv != null) {
                    currentStep = LivenessStep.BLINK_EYES
                    return LivenessFeedback(
                        step = LivenessStep.BLINK_EYES,
                        message = if (enrollmentMode) {
                            "Face aligned! Now blink both eyes slowly (or tap Capture Photo)."
                        } else {
                            "Liveness 1/2: Please blink both eyes slowly"
                        },
                        faceDetected = true,
                        leftEyeOpenProb = leftEyeOpen,
                        rightEyeOpenProb = rightEyeOpen,
                        canManualCapture = canManual
                    )
                }

                val guidance = when {
                    abs(yaw) >= 18f -> "Turn your face slightly to look straight ahead"
                    abs(roll) >= 18f -> "Hold your phone upright so your face is level"
                    else -> "Move closer and keep your face inside the oval guide"
                }

                return LivenessFeedback(
                    step = LivenessStep.CENTER_FACE,
                    message = guidance,
                    faceDetected = true,
                    leftEyeOpenProb = leftEyeOpen,
                    rightEyeOpenProb = rightEyeOpen,
                    canManualCapture = canManual
                )
            }

            LivenessStep.BLINK_EYES -> {
                val eyeDataAvailable = leftEyeOpen != null && rightEyeOpen != null
                if (eyeDataAvailable) {
                    val left = leftEyeOpen!!
                    val right = rightEyeOpen!!
                    val avg = (left + right) / 2f
                    val eyesClosedNow =
                        (left < EYE_CLOSED_BOTH_THRESHOLD && right < EYE_CLOSED_BOTH_THRESHOLD) ||
                            (min(left, right) < EYE_CLOSED_SINGLE_THRESHOLD && avg < EYE_CLOSED_AVG_THRESHOLD)
                    val eyesOpenNow = left > EYE_REOPEN_THRESHOLD && right > EYE_REOPEN_THRESHOLD

                    if (!sawEyesClosed && eyesClosedNow) {
                        sawEyesClosed = true
                        return LivenessFeedback(
                            step = LivenessStep.BLINK_EYES,
                            message = "Eyes closed detected! Now open your eyes...",
                            faceDetected = true,
                            leftEyeOpenProb = left,
                            rightEyeOpenProb = right,
                            blinkDetected = false,
                            canManualCapture = canManual
                        )
                    } else if (sawEyesClosed && eyesOpenNow) {
                        sawBlinkCompleted = true

                        // For employee self-registration, complete right after blink!
                        if (enrollmentMode) {
                            val csv = extracted?.let { serializeVector(it) } ?: lastValidVectorCsv
                            if (csv != null) {
                                currentStep = LivenessStep.VERIFIED
                                return LivenessFeedback(
                                    step = LivenessStep.VERIFIED,
                                    message = "Blink detected! Registration photo & face data captured.",
                                    matchScore = 1.0,
                                    extractedVector = csv,
                                    isMatched = true,
                                    faceDetected = true,
                                    leftEyeOpenProb = left,
                                    rightEyeOpenProb = right,
                                    blinkDetected = true,
                                    canManualCapture = true
                                )
                            }
                        }

                        // Attendance check-in/out keeps gentle head turn step
                        currentStep = LivenessStep.TURN_HEAD
                        return LivenessFeedback(
                            step = LivenessStep.TURN_HEAD,
                            message = "Blink verified! Liveness 2/2: Slightly turn head left or right.",
                            faceDetected = true,
                            leftEyeOpenProb = left,
                            rightEyeOpenProb = right,
                            blinkDetected = true,
                            canManualCapture = canManual
                        )
                    }
                }

                val blinkHint = when {
                    !eyeDataAvailable && enrollmentMode ->
                        "Face aligned. Blink tracking unavailable in this lighting — tap 'Capture Still Photo' below."
                    !eyeDataAvailable ->
                        "Hold steady facing a brighter light so your eyes are clearly visible."
                    sawEyesClosed ->
                        "Almost done! Open your eyes wide to capture."
                    enrollmentMode ->
                        "Blink slowly once (close for half a second, then open), or tap Capture Still Photo."
                    else ->
                        "Liveness 1/2: Blink both eyes slowly (remove dark glasses if needed)."
                }

                return LivenessFeedback(
                    step = LivenessStep.BLINK_EYES,
                    message = blinkHint,
                    faceDetected = true,
                    leftEyeOpenProb = leftEyeOpen,
                    rightEyeOpenProb = rightEyeOpen,
                    blinkDetected = sawBlinkCompleted,
                    canManualCapture = canManual
                )
            }

            LivenessStep.TURN_HEAD -> {
                if (!sawHeadTurned && abs(yaw) >= 10f) {
                    sawHeadTurned = true
                }
                if (sawHeadTurned && abs(yaw) <= 10f) {
                    val liveVector = extracted
                        ?: return LivenessFeedback(
                            step = LivenessStep.TURN_HEAD,
                            message = "Hold steady facing forward so landmarks lock",
                            faceDetected = true,
                            leftEyeOpenProb = leftEyeOpen,
                            rightEyeOpenProb = rightEyeOpen,
                            blinkDetected = true
                        )

                    val csv = serializeVector(liveVector)
                    if (enrollmentMode) {
                        currentStep = LivenessStep.VERIFIED
                        return LivenessFeedback(
                            step = LivenessStep.VERIFIED,
                            message = "Facial landmark vector enrolled successfully",
                            matchScore = 1.0,
                            extractedVector = csv,
                            isMatched = true,
                            faceDetected = true,
                            leftEyeOpenProb = leftEyeOpen,
                            rightEyeOpenProb = rightEyeOpen,
                            blinkDetected = true,
                            canManualCapture = true
                        )
                    }

                    val enrolled = parseVector(enrolledVectorCsv)
                    if (enrolled == null) {
                        return LivenessFeedback(
                            step = LivenessStep.TURN_HEAD,
                            message = "No facial vector enrolled. Contact Executive Officer.",
                            matchScore = 0.0,
                            isMatched = false,
                            faceDetected = true,
                            blinkDetected = true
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
                            isMatched = true,
                            faceDetected = true,
                            leftEyeOpenProb = leftEyeOpen,
                            rightEyeOpenProb = rightEyeOpen,
                            blinkDetected = true
                        )
                    } else {
                        LivenessFeedback(
                            step = LivenessStep.TURN_HEAD,
                            message = "Face mismatch (${String.format("%.1f", score * 100)}%). Center face and retry.",
                            matchScore = score,
                            isMatched = false,
                            faceDetected = true,
                            blinkDetected = true
                        )
                    }
                }

                return LivenessFeedback(
                    step = LivenessStep.TURN_HEAD,
                    message = if (sawHeadTurned) {
                        "Great! Now face straight forward to verify"
                    } else {
                        "Liveness 2/2: Turn head slightly left or right"
                    },
                    faceDetected = true,
                    leftEyeOpenProb = leftEyeOpen,
                    rightEyeOpenProb = rightEyeOpen,
                    blinkDetected = true
                )
            }

            LivenessStep.VERIFIED -> {
                return LivenessFeedback(
                    step = LivenessStep.VERIFIED,
                    message = "Biometric verification complete",
                    matchScore = 1.0,
                    isMatched = true,
                    faceDetected = true,
                    leftEyeOpenProb = leftEyeOpen,
                    rightEyeOpenProb = rightEyeOpen,
                    blinkDetected = true,
                    canManualCapture = true
                )
            }
        }
    }

    /**
     * Computes scale- and translation-invariant facial landmark ratios normalized by inter-ocular distance.
     * Falls back to bounding-box symmetry ratios if cheek landmarks are briefly obscured.
     */
    fun extractGeometryVector(face: Face): DoubleArray? {
        val leftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position ?: return null
        val rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position ?: return null
        val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position ?: return null
        val mouthLeft = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position ?: return null
        val mouthRight = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position ?: return null
        val mouthBottom = face.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position ?: mouthLeft

        val eyeSpan = dist(leftEye, rightEye)
        if (eyeSpan < 10f) return null

        val bounds = face.boundingBox
        val leftCheek = face.getLandmark(FaceLandmark.LEFT_CHEEK)?.position
            ?: PointF(bounds.left.toFloat() + bounds.width() * 0.18f, nose.y)
        val rightCheek = face.getLandmark(FaceLandmark.RIGHT_CHEEK)?.position
            ?: PointF(bounds.right.toFloat() - bounds.width() * 0.18f, nose.y)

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
        isClosed = true
        detector.close()
    }
}
