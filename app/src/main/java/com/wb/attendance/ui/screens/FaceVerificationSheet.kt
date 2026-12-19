package com.wb.attendance.ui.screens

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wb.attendance.biometric.OnDeviceFaceVerifier
import com.wb.attendance.data.model.LivenessFeedback
import com.wb.attendance.data.model.LivenessStep
import java.util.concurrent.Executors

/**
 * Guided Live Front-Camera CameraX + ML Kit Face Sheet.
 *
 * - Compatible PreviewView rendering (prevents black screen inside bottom sheets on OEM phones).
 * - Visual oval alignment guide that turns green when centered & captured.
 * - Live Left/Right eye-openness indicator bars so users can confirm blink detection works.
 * - Registration mode offers both "Blink Auto-Capture" AND instant "Capture Still Photo" button
 *   once a face is centered (ideal for eyeglasses or dim lighting).
 */
@Composable
fun FaceVerificationSheet(
    title: String,
    enrolledVectorCsv: String?,
    enrollmentMode: Boolean,
    onVerified: (matchScore: Double, extractedVectorCsv: String) -> Unit,
    onVerificationFailure: (matchScore: Double) -> Unit = {},
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

    val verifier = remember(enrolledVectorCsv, enrollmentMode) {
        OnDeviceFaceVerifier(enrolledVectorCsv = enrolledVectorCsv, enrollmentMode = enrollmentMode)
    }

    var stillPhotoOnlyMode by remember { mutableStateOf(false) }
    var feedback by remember {
        mutableStateOf(
            LivenessFeedback(
                step = LivenessStep.CENTER_FACE,
                message = "Look straight into the oval guide with good lighting"
            )
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var completedDispatched by remember { mutableStateOf(false) }
    var failureDispatched by remember { mutableStateOf(false) }
    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var isDisposed by remember { mutableStateOf(false) }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose {
            isDisposed = true
            try {
                cameraProviderRef?.unbindAll()
            } catch (_: Exception) {
                // Ignore unbind errors during teardown
            }
            verifier.close()
            analysisExecutor.shutdown()
        }
    }

    fun dispatchManualCapture() {
        val vector = verifier.getLatestCapturedVector()
        if (vector != null && !completedDispatched) {
            completedDispatched = true
            onVerified(1.0, vector)
        }
    }

    val guideColor = when {
        feedback.isMatched -> Color(0xFF22C55E)
        feedback.faceDetected && feedback.step == LivenessStep.BLINK_EYES -> Color(0xFFFB923C)
        feedback.faceDetected -> Color(0xFFF59E0B)
        else -> Color.White.copy(alpha = 0.80f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (enrollmentMode) {
                "Guided Front Camera · Still Photo or Slow Eye Blink"
            } else {
                "On-Device ML Kit Liveness & Landmark Verification"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        if (enrollmentMode) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = !stillPhotoOnlyMode,
                    onClick = { stillPhotoOnlyMode = false },
                    label = { Text("Blink Auto-Capture") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
                FilterChip(
                    selected = stillPhotoOnlyMode,
                    onClick = { stillPhotoOnlyMode = true },
                    label = { Text("Still Photo Only") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Camera Preview with Guided Oval Overlay
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black)
        ) {
            if (cameraError != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Front Camera Could Not Start",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = cameraError!!,
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        val previewView = PreviewView(ctx).apply {
                            // COMPATIBLE (TextureView) prevents blank black preview inside Compose ModalBottomSheet
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                        }
                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                        cameraProviderFuture.addListener({
                            if (isDisposed) return@addListener
                            try {
                                val cameraProvider = cameraProviderFuture.get()
                                cameraProviderRef = cameraProvider
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                val analysis = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                    .also { imageAnalysis ->
                                        imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                            verifier.processFrame(imageProxy) { result ->
                                                mainExecutor.execute {
                                                    if (isDisposed) return@execute
                                                    feedback = result
                                                    if (
                                                        !stillPhotoOnlyMode &&
                                                        result.isMatched &&
                                                        !completedDispatched &&
                                                        result.extractedVector != null
                                                    ) {
                                                        completedDispatched = true
                                                        onVerified(
                                                            result.matchScore ?: 1.0,
                                                            result.extractedVector
                                                        )
                                                    } else if (
                                                        !result.isMatched &&
                                                        !enrollmentMode &&
                                                        result.matchScore != null &&
                                                        !failureDispatched
                                                    ) {
                                                        failureDispatched = true
                                                        onVerificationFailure(result.matchScore)
                                                    }
                                                }
                                            }
                                        }
                                    }

                                cameraProvider.unbindAll()
                                val selector = if (
                                    cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                                ) {
                                    CameraSelector.DEFAULT_FRONT_CAMERA
                                } else {
                                    CameraSelector.DEFAULT_BACK_CAMERA
                                }
                                cameraProvider.bindToLifecycle(
                                    lifecycleOwner,
                                    selector,
                                    preview,
                                    analysis
                                )
                                cameraError = null
                            } catch (e: Exception) {
                                cameraError = e.localizedMessage
                                    ?: "Close other camera apps and tap Retry."
                            }
                        }, mainExecutor)
                        previewView
                    }
                )

                // Oval Face Alignment Overlay
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val ovalW = size.width * 0.68f
                    val ovalH = size.height * 0.62f
                    val topLeft = Offset((size.width - ovalW) / 2f, (size.height - ovalH) / 2f - size.height * 0.03f)
                    drawOval(
                        color = guideColor,
                        topLeft = topLeft,
                        size = Size(ovalW, ovalH),
                        style = Stroke(
                            width = if (feedback.faceDetected) 8f else 5f,
                            pathEffect = if (feedback.isMatched) null else PathEffect.dashPathEffect(
                                floatArrayOf(18f, 12f)
                            )
                        )
                    )
                }

                // Step Guide Banner inside bottom of camera preview
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.60f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    val bannerText = when {
                        feedback.isMatched -> "Captured! Saving your registration..."
                        stillPhotoOnlyMode && feedback.canManualCapture ->
                            "Face detected! Tap 'Capture Still Photo' below."
                        stillPhotoOnlyMode ->
                            "Keep your face inside the oval guide."
                        else -> feedback.message
                    }
                    Text(
                        text = bannerText,
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Live Step Progress & Eye-Openness Readout
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = if (feedback.isMatched) {
                    Color(0xFFDCFCE7)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            )
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val stepLabel = when {
                        stillPhotoOnlyMode && feedback.canManualCapture -> "Ready to Capture Still Photo"
                        stillPhotoOnlyMode -> "Step 1/1: Align Face Inside Oval"
                        feedback.isMatched -> "Captured Successfully"
                        feedback.step == LivenessStep.CENTER_FACE -> "Step 1: Center Face"
                        feedback.step == LivenessStep.BLINK_EYES -> "Step 2: Blink Both Eyes"
                        else -> "Step 3: Turn Head Slightly"
                    }
                    Text(
                        text = stepLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (feedback.blinkDetected || feedback.isMatched) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Detected",
                            tint = Color(0xFF15803D),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Live Eye Tracking Bars so users can confirm the camera sees their blink
                if (!stillPhotoOnlyMode && feedback.leftEyeOpenProb != null && feedback.rightEyeOpenProb != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Left Eye Open: ${(feedback.leftEyeOpenProb!! * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            LinearProgressIndicator(
                                progress = { feedback.leftEyeOpenProb!!.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Right Eye Open: ${(feedback.rightEyeOpenProb!! * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            LinearProgressIndicator(
                                progress = { feedback.rightEyeOpenProb!!.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                    }
                } else if (feedback.faceDetected && !stillPhotoOnlyMode) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Tip: Face a brighter light or remove dark glasses for blink tracking, or tap 'Capture Still Photo'.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Primary manual capture button for registration so users are never stuck
        if (enrollmentMode) {
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                enabled = feedback.canManualCapture && !completedDispatched,
                onClick = { dispatchManualCapture() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    if (feedback.canManualCapture) {
                        "Capture Still Photo Now"
                    } else {
                        "Align Face Inside Oval to Capture"
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = {
                    completedDispatched = false
                    failureDispatched = false
                    cameraError = null
                    verifier.reset()
                    feedback = LivenessFeedback(
                        step = LivenessStep.CENTER_FACE,
                        message = "Look straight into the oval guide with good lighting"
                    )
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text("Retry Scan")
            }
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.weight(1f)
            ) {
                Text("Close")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}
