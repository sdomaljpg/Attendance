package com.wb.attendance.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.wb.attendance.data.model.AttendanceRecord
import com.wb.attendance.data.model.GeofenceCheckResult
import com.wb.attendance.data.model.OfficeSettings
import com.wb.attendance.data.model.SecurityEventType
import com.wb.attendance.data.model.SecuritySeverity
import com.wb.attendance.data.model.UserProfile
import com.wb.attendance.data.repository.AttendanceRepository
import com.wb.attendance.domain.WbOfficeTimingEngine
import com.wb.attendance.location.GeofenceAntiSpoofManager
import com.wb.attendance.ui.components.MunicipalityWatermarkBackground
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeDashboardScreen(
    profile: UserProfile,
    repository: AttendanceRepository,
    geofenceManager: GeofenceAntiSpoofManager,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var officeSettings by remember { mutableStateOf(OfficeSettings()) }
    var geofenceCheck by remember { mutableStateOf<GeofenceCheckResult?>(null) }
    var monthlyRecords by remember { mutableStateOf<List<AttendanceRecord>>(emptyList()) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var activePunchMode by remember { mutableStateOf<String?>(null) } // "CHECK_IN" or "CHECK_OUT"
    var isBusy by remember { mutableStateOf(false) }
    var mustChangePassword by remember(profile.uid) { mutableStateOf(profile.mustChangePassword) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val locGranted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (locGranted) {
            scope.launch {
                officeSettings = repository.getOfficeSettings()
                geofenceCheck = geofenceManager.verifyGeofenceAndAntiSpoofing(officeSettings)
            }
        }
    }

    fun refreshLocationAndChecks() {
        val hasFine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCam = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFine || !hasCam) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.CAMERA
                )
            )
            return
        }
        scope.launch {
            isBusy = true
            try {
                officeSettings = repository.getOfficeSettings()
                val result = geofenceManager.verifyGeofenceAndAntiSpoofing(officeSettings)
                geofenceCheck = result
                if (!result.isAllowed) {
                    val (eventType, severity) = when {
                        !result.isAutoTimeEnabled ->
                            SecurityEventType.AUTO_TIME_DISABLED to SecuritySeverity.WARNING
                        result.isMockProvider ->
                            SecurityEventType.MOCK_GPS_BLOCK to SecuritySeverity.CRITICAL
                        else ->
                            SecurityEventType.GEOFENCE_BREACH to SecuritySeverity.WARNING
                    }
                    repository.logSecurityEvent(
                        eventType = eventType,
                        severity = severity,
                        targetProfile = profile,
                        details = result.blockReason ?: "Geofence pre-flight check blocked"
                    )
                }
            } catch (e: Exception) {
                statusBanner = e.localizedMessage
            } finally {
                isBusy = false
            }
        }
    }

    LaunchedEffect(profile.uid) {
        refreshLocationAndChecks()
    }

    DisposableEffect(profile.uid) {
        val listener = repository.observeEmployeeMonthlyAttendance(
            uid = profile.uid,
            onUpdate = { monthlyRecords = it },
            onError = { statusBanner = it.localizedMessage }
        )
        onDispose { listener.remove() }
    }

    val todayRecord = monthlyRecords.firstOrNull()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Employee Attendance") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                actions = {
                    IconButton(onClick = { showChangePasswordDialog = true }) {
                        Icon(Icons.Default.Key, contentDescription = "Change Password")
                    }
                    IconButton(onClick = { refreshLocationAndChecks() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh GPS")
                    }
                    IconButton(onClick = {
                        repository.signOut()
                        onSignedOut()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign Out")
                    }
                }
            )
        }
    ) { padding ->
        MunicipalityWatermarkBackground(modifier = Modifier.padding(padding)) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(profile.fullName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "${profile.employeeCode} · ${profile.designation} · ${profile.department}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Bound Phone: ${profile.deviceModel ?: "Pending"}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("Monthly Lates: ${profile.monthlyLateCount}", fontWeight = FontWeight.SemiBold)
                            Text(
                                "CL Deducted: ${profile.monthlyClDeducted}",
                                fontWeight = FontWeight.SemiBold,
                                color = if (profile.monthlyClDeducted > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            if (mustChangePassword) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "Default Password Active",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "You logged in with an administrator-issued default password. Change it now to secure your attendance account.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(onClick = { showChangePasswordDialog = true }) {
                                Text("Change Default Password")
                            }
                        }
                    }
                }
            }

            item {
                val geo = geofenceCheck
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (geo?.isAllowed == true) Color(0xFFDCFCE7) else Color(0xFFFEE2E2)
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.LocationOn, contentDescription = "GPS")
                            Text(
                                text = officeSettings.officeName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        if (geo == null) {
                            Text("Acquiring high-accuracy GPS & verifying anti-spoofing checks...")
                        } else {
                            Text(
                                text = "Distance: ${if (geo.distanceMetres.isFinite()) String.format("%.1f m", geo.distanceMetres) else "N/A"} (Limit ${officeSettings.radiusMetres.toInt()} m)",
                                fontFamily = FontFamily.Monospace
                            )
                            if (geo.isLocationServiceEnabled && (geo.latitude != 0.0 || geo.longitude != 0.0)) {
                                Text(
                                    text = "Live Lat/Lng: ${String.format("%.6f, %.6f", geo.latitude, geo.longitude)} (±${geo.accuracyMetres.toInt()}m)",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Text(
                                text = "Location: ${if (geo.isLocationServiceEnabled) "ON" else "OFF"} · Auto Time: ${if (geo.isAutoTimeEnabled) "Enabled" else "DISABLED"} · Mock GPS: ${if (geo.isMockProvider) "DETECTED" else "Clean"}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (geo.blockReason != null) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(geo.blockReason, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium)
                                if (!geo.isLocationServiceEnabled) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    OutlinedButton(
                                        onClick = {
                                            context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                        }
                                    ) {
                                        Text("Turn Location ON in Settings")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                if (!profile.isFaceEnrolled) {
                    Text(
                        text = "Facial landmarks not enrolled yet. Contact Executive Officer to enroll your face vector.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = { activePunchMode = "CHECK_IN" },
                        enabled = !isBusy && geofenceCheck?.isAllowed == true && profile.isFaceEnrolled,
                        modifier = Modifier.weight(1f).height(50.dp)
                    ) {
                        Text("Check-In")
                    }
                    OutlinedButton(
                        onClick = { activePunchMode = "CHECK_OUT" },
                        enabled = !isBusy && geofenceCheck?.isAllowed == true && profile.isFaceEnrolled,
                        modifier = Modifier.weight(1f).height(50.dp)
                    ) {
                        Text("Check-Out")
                    }
                }
            }

            if (statusBanner != null) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = statusBanner!!,
                            modifier = Modifier.padding(14.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Recent Monthly Attendance (IST)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            items(monthlyRecords, key = { it.recordId }) { rec ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(rec.dateIst, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            Text(rec.status, fontWeight = FontWeight.SemiBold)
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                        Text(
                            text = "In: ${WbOfficeTimingEngine.formatTimeIst(rec.checkInTimestamp)} (${rec.checkInDistance?.let { String.format("%.1fm", it) } ?: "—"}) · Out: ${WbOfficeTimingEngine.formatTimeIst(rec.checkOutTimestamp)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        if (rec.checkInLat != null && rec.checkInLng != null) {
                            Text(
                                text = "Stamped GPS: In ${String.format("%.6f, %.6f", rec.checkInLat, rec.checkInLng)}" +
                                    if (rec.checkOutLat != null && rec.checkOutLng != null) {
                                        " · Out ${String.format("%.6f, %.6f", rec.checkOutLat, rec.checkOutLng)}"
                                    } else {
                                        ""
                                    },
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }
        }
    }

    if (activePunchMode != null && geofenceCheck != null) {
        val faceSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activePunchMode = null },
            sheetState = faceSheetState
        ) {
            FaceVerificationSheet(
                title = if (activePunchMode == "CHECK_IN") "Verify Face for Check-In" else "Verify Face for Check-Out",
                enrolledVectorCsv = profile.faceVector,
                enrollmentMode = false,
                onVerificationFailure = { score ->
                    scope.launch {
                        repository.logSecurityEvent(
                            eventType = SecurityEventType.FACE_VERIFICATION_FAILED,
                            severity = SecuritySeverity.CRITICAL,
                            targetProfile = profile,
                            details = "On-device ML Kit facial match failed (${String.format("%.1f", score * 100)}% < 96.5%)"
                        )
                    }
                },
                onVerified = { score, _ ->
                    val mode = activePunchMode
                    activePunchMode = null
                    scope.launch {
                        isBusy = true
                        try {
                            val resultStatus = if (mode == "CHECK_IN") {
                                repository.submitCheckIn(profile.uid, geofenceCheck!!, score)
                            } else {
                                repository.submitCheckOut(profile.uid, geofenceCheck!!)
                            }
                            statusBanner = "Punch Recorded: $resultStatus"
                        } catch (e: Exception) {
                            statusBanner = "Blocked: ${e.localizedMessage}"
                        } finally {
                            isBusy = false
                        }
                    }
                },
                onCancel = { activePunchMode = null }
            )
        }
    }

    if (showChangePasswordDialog) {
        ChangePasswordDialog(
            onDismiss = { showChangePasswordDialog = false },
            onSubmit = { currentPwd, newPwd, onError ->
                scope.launch {
                    val result = repository.changeEmployeePassword(currentPwd, newPwd)
                    if (result.isSuccess) {
                        mustChangePassword = false
                        showChangePasswordDialog = false
                        statusBanner = "Password updated successfully. Use your new password on future logins."
                    } else {
                        onError(result.exceptionOrNull()?.localizedMessage ?: "Failed to update password.")
                    }
                }
            }
        )
    }
}

@Composable
private fun ChangePasswordDialog(
    onDismiss: () -> Unit,
    onSubmit: (currentPassword: String, newPassword: String, onError: (String) -> Unit) -> Unit
) {
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showCurrent by remember { mutableStateOf(false) }
    var showNew by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change Login Password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter your current/default password and choose a new personal password (minimum 6 characters).",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = currentPassword,
                    onValueChange = { currentPassword = it; errorText = null },
                    label = { Text("Current / Default Password") },
                    singleLine = true,
                    visualTransformation = if (showCurrent) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showCurrent = !showCurrent }) {
                            Icon(
                                imageVector = if (showCurrent) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showCurrent) "Hide password" else "Show password"
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it; errorText = null },
                    label = { Text("New Password (min 6 chars)") },
                    singleLine = true,
                    visualTransformation = if (showNew) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showNew = !showNew }) {
                            Icon(
                                imageVector = if (showNew) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showNew) "Hide password" else "Show password"
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it; errorText = null },
                    label = { Text("Confirm New Password") },
                    singleLine = true,
                    visualTransformation = if (showConfirm) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showConfirm = !showConfirm }) {
                            Icon(
                                imageVector = if (showConfirm) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showConfirm) "Hide password" else "Show password"
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        currentPassword.isBlank() -> errorText = "Enter your current password."
                        newPassword.length < 6 -> errorText = "New password must be at least 6 characters."
                        newPassword != confirmPassword -> errorText = "New passwords do not match."
                        else -> onSubmit(currentPassword, newPassword) { errorText = it }
                    }
                }
            ) {
                Text("Update Password")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
