package com.wb.attendance.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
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
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.wb.attendance.R
import com.wb.attendance.data.model.AttendanceRecord
import com.wb.attendance.data.model.GeofenceCheckResult
import com.wb.attendance.data.model.OfficeSettings
import com.wb.attendance.data.model.SecurityEventType
import com.wb.attendance.data.model.SecuritySeverity
import com.wb.attendance.data.model.UserProfile
import com.wb.attendance.data.repository.AttendanceRepository
import com.wb.attendance.domain.WbOfficeTimingEngine
import com.wb.attendance.export.PdfReportExporter
import com.wb.attendance.location.GeofenceAntiSpoofManager
import com.wb.attendance.ui.components.MunicipalityWatermarkBackground
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private enum class EmployeeTab {
    HOME,
    TODAY,
    MONTHLY
}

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

    val todayIst = remember {
        LocalDate.now(WbOfficeTimingEngine.IST_ZONE).format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
    }
    val currentMonthLabel = remember {
        LocalDate.now(WbOfficeTimingEngine.IST_ZONE).format(DateTimeFormatter.ofPattern("MMM yyyy"))
    }
    val currentMonthPrefix = remember { todayIst.substring(0, 7) }

    var activeTab by remember { mutableStateOf(EmployeeTab.HOME) }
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

    fun downloadMyMonthlyPdf() {
        val safeCode = profile.employeeCode.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "EMP" }
        PdfReportExporter.exportEmployeePersonalMonthlyPdf(
            context = context,
            title = "Attendance_${safeCode}_$currentMonthPrefix",
            monthLabel = currentMonthLabel,
            office = officeSettings,
            employee = profile,
            records = monthlyRecords
        )
    }

    fun downloadLatestApk() {
        scope.launch {
            statusBanner = "Checking for the latest app update..."
            val latest = repository.getLatestAppReleaseUrl()
            if (latest != null) {
                statusBanner = "Opening latest app APK (v${latest.first})..."
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(latest.second)))
            } else {
                statusBanner = "No APK update is published yet. Ask your Executive Officer to upload one."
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

    val todayRecord = monthlyRecords.firstOrNull { it.dateIst == todayIst }
    val checkInTimeText = todayRecord?.checkInTimestamp?.let { WbOfficeTimingEngine.formatTimeIst(it) } ?: "--:--"
    val checkOutTimeText = todayRecord?.checkOutTimestamp?.let { WbOfficeTimingEngine.formatTimeIst(it) } ?: "--:--"
    val onTimeCount = monthlyRecords.count { it.checkInStatus == WbOfficeTimingEngine.STATUS_ON_TIME }
    val lateCount = monthlyRecords.count { it.checkInStatus == WbOfficeTimingEngine.STATUS_LATE }
    val earlyCount = monthlyRecords.count { it.earlyDeparture }
    val canPunch = !isBusy && geofenceCheck?.isAllowed == true && profile.isFaceEnrolled

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_mal_municipality_logo),
                            contentDescription = "Mal Municipality Crest",
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            when (activeTab) {
                                EmployeeTab.HOME -> "Staff Attendance"
                                EmployeeTab.TODAY -> "Today's Attendance"
                                EmployeeTab.MONTHLY -> "Monthly Report"
                            }
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                actions = {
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
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                NavigationBarItem(
                    selected = activeTab == EmployeeTab.HOME,
                    onClick = { activeTab = EmployeeTab.HOME },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text("Home") }
                )
                NavigationBarItem(
                    selected = activeTab == EmployeeTab.TODAY,
                    onClick = { activeTab = EmployeeTab.TODAY },
                    icon = { Icon(Icons.Default.Schedule, contentDescription = null) },
                    label = { Text("Today") }
                )
                NavigationBarItem(
                    selected = activeTab == EmployeeTab.MONTHLY,
                    onClick = { activeTab = EmployeeTab.MONTHLY },
                    icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                    label = { Text("Monthly PDF") }
                )
            }
        }
    ) { padding ->
        MunicipalityWatermarkBackground(modifier = Modifier.padding(padding)) {
            when (activeTab) {
                EmployeeTab.HOME -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Employee Greeting Header Card
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = profile.fullName,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "${profile.employeeCode} · ${profile.designation} · ${profile.department}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Bound Phone: ${profile.deviceModel ?: "Pending"}" +
                                            if (profile.mobileNumber.isNotBlank()) " · Mob: ${profile.mobileNumber}" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }

                        // Today's Check-In / Check-Out Highlight Boxes
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                )
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Today · $todayIst",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = todayRecord?.status ?: "Not Checked In",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (todayRecord?.checkInStatus == WbOfficeTimingEngine.STATUS_ON_TIME) {
                                                Color(0xFF15803D)
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            }
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        TodayTimeBox(
                                            label = "Check-In (IST)",
                                            time = checkInTimeText,
                                            accent = Color(0xFF15803D),
                                            modifier = Modifier.weight(1f)
                                        )
                                        TodayTimeBox(
                                            label = "Check-Out (IST)",
                                            time = checkOutTimeText,
                                            accent = Color(0xFFC2410C),
                                            modifier = Modifier.weight(1f)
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
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Default Password Active",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "Change it now to secure your account.",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Button(onClick = { showChangePasswordDialog = true }) {
                                            Text("Change")
                                        }
                                    }
                                }
                            }
                        }

                        if (statusBanner != null) {
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEDD5))
                                ) {
                                    Text(
                                        text = statusBanner!!,
                                        modifier = Modifier.padding(12.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        // Phone App-Style 2x3 Action Tile Grid ("box box options")
                        item {
                            Text(
                                text = "Quick Menu",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AppMenuTile(
                                    title = "Check-In",
                                    subtitle = if (todayRecord?.checkInTimestamp != null) {
                                        "In: $checkInTimeText"
                                    } else if (canPunch) {
                                        "Tap to punch in"
                                    } else {
                                        "Move near office"
                                    },
                                    icon = Icons.Default.Login,
                                    badgeBg = Color(0xFFDCFCE7),
                                    badgeTint = Color(0xFF15803D),
                                    enabled = canPunch,
                                    onClick = { activePunchMode = "CHECK_IN" },
                                    modifier = Modifier.weight(1f)
                                )
                                AppMenuTile(
                                    title = "Check-Out",
                                    subtitle = if (todayRecord?.checkOutTimestamp != null) {
                                        "Out: $checkOutTimeText"
                                    } else if (canPunch) {
                                        "Tap to punch out"
                                    } else {
                                        "Move near office"
                                    },
                                    icon = Icons.Default.Logout,
                                    badgeBg = Color(0xFFFFEDD5),
                                    badgeTint = Color(0xFFC2410C),
                                    enabled = canPunch,
                                    onClick = { activePunchMode = "CHECK_OUT" },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AppMenuTile(
                                    title = "Daily Status",
                                    subtitle = geofenceCheck?.let {
                                        if (it.distanceMetres.isFinite()) {
                                            "GPS: ${String.format("%.0fm", it.distanceMetres)} away"
                                        } else {
                                            "Tap to check GPS"
                                        }
                                    } ?: "Checking GPS...",
                                    icon = Icons.Default.Schedule,
                                    badgeBg = Color(0xFFDBEAFE),
                                    badgeTint = Color(0xFF1D4ED8),
                                    enabled = true,
                                    onClick = { activeTab = EmployeeTab.TODAY },
                                    modifier = Modifier.weight(1f)
                                )
                                AppMenuTile(
                                    title = "Monthly Report",
                                    subtitle = "${monthlyRecords.size} days logged",
                                    icon = Icons.Default.CalendarMonth,
                                    badgeBg = Color(0xFFFEF3C7),
                                    badgeTint = Color(0xFFB45309),
                                    enabled = true,
                                    onClick = { activeTab = EmployeeTab.MONTHLY },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AppMenuTile(
                                    title = "Download PDF",
                                    subtitle = "$currentMonthLabel Report",
                                    icon = Icons.Default.PictureAsPdf,
                                    badgeBg = Color(0xFFFEE2E2),
                                    badgeTint = Color(0xFFB91C1C),
                                    enabled = true,
                                    onClick = { downloadMyMonthlyPdf() },
                                    modifier = Modifier.weight(1f)
                                )
                                AppMenuTile(
                                    title = "Change Password",
                                    subtitle = "Security settings",
                                    icon = Icons.Default.Key,
                                    badgeBg = Color(0xFFE0E7FF),
                                    badgeTint = Color(0xFF4338CA),
                                    enabled = true,
                                    onClick = { showChangePasswordDialog = true },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AppMenuTile(
                                    title = "Download APK",
                                    subtitle = "Latest app update",
                                    icon = Icons.Default.Download,
                                    badgeBg = Color(0xFFDCFCE7),
                                    badgeTint = Color(0xFF166534),
                                    enabled = true,
                                    onClick = { downloadLatestApk() },
                                    modifier = Modifier.weight(1f)
                                )
                                AppMenuTile(
                                    title = "Sign Out",
                                    subtitle = "Exit safely",
                                    icon = Icons.AutoMirrored.Filled.Logout,
                                    badgeBg = Color(0xFFF5F5F4),
                                    badgeTint = Color(0xFF57534E),
                                    enabled = true,
                                    onClick = {
                                        repository.signOut()
                                        onSignedOut()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // Compact Monthly Counters Strip
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MiniKpiBox("On-Time", onTimeCount.toString(), Color(0xFF15803D), Modifier.weight(1f))
                                MiniKpiBox("Late", lateCount.toString(), Color(0xFFB45309), Modifier.weight(1f))
                                MiniKpiBox("CL Ded.", profile.monthlyClDeducted.toString(), Color(0xFFB91C1C), Modifier.weight(1f))
                            }
                        }

                        // Notice if GPS or face enrollment blocks punching
                        if (!profile.isFaceEnrolled) {
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFEE2E2))
                                ) {
                                    Text(
                                        text = "Face photo not enrolled yet. Contact the Executive Officer to enroll your face vector.",
                                        modifier = Modifier.padding(12.dp),
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        } else if (geofenceCheck?.isAllowed == false && geofenceCheck?.blockReason != null) {
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFEE2E2))
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = geofenceCheck?.blockReason ?: "",
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium
                                        )
                                        if (geofenceCheck?.isLocationServiceEnabled == false) {
                                            Spacer(modifier = Modifier.height(6.dp))
                                            OutlinedButton(
                                                onClick = {
                                                    context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                                }
                                            ) {
                                                Text("Turn Location ON")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                EmployeeTab.TODAY -> {
                    val geo = geofenceCheck
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = "Today's Attendance · $todayIst",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        TodayTimeBox("Check-In (IST)", checkInTimeText, Color(0xFF15803D), Modifier.weight(1f))
                                        TodayTimeBox("Check-Out (IST)", checkOutTimeText, Color(0xFFC2410C), Modifier.weight(1f))
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Status: ${todayRecord?.status ?: "Not Checked In Yet"}",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (todayRecord?.checkInLat != null && todayRecord.checkInLng != null) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Check-In GPS: ${String.format("%.6f, %.6f", todayRecord.checkInLat, todayRecord.checkInLng)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                    if (todayRecord?.checkOutLat != null && todayRecord.checkOutLng != null) {
                                        Text(
                                            text = "Check-Out GPS: ${String.format("%.6f, %.6f", todayRecord.checkOutLat, todayRecord.checkOutLng)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                            }
                        }

                        item {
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
                                    Spacer(modifier = Modifier.height(6.dp))
                                    if (geo == null) {
                                        Text("Acquiring high-accuracy GPS & checking anti-spoofing...")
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
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Button(
                                    onClick = { activePunchMode = "CHECK_IN" },
                                    enabled = canPunch,
                                    modifier = Modifier.weight(1f).height(50.dp)
                                ) {
                                    Text("Check-In")
                                }
                                OutlinedButton(
                                    onClick = { activePunchMode = "CHECK_OUT" },
                                    enabled = canPunch,
                                    modifier = Modifier.weight(1f).height(50.dp)
                                ) {
                                    Text("Check-Out")
                                }
                            }
                        }
                    }
                }

                EmployeeTab.MONTHLY -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MiniKpiBox("On-Time", onTimeCount.toString(), Color(0xFF15803D), Modifier.weight(1f))
                                MiniKpiBox("Late", lateCount.toString(), Color(0xFFB45309), Modifier.weight(1f))
                                MiniKpiBox("Early", earlyCount.toString(), Color(0xFF1D4ED8), Modifier.weight(1f))
                                MiniKpiBox("CL Ded.", profile.monthlyClDeducted.toString(), Color(0xFFB91C1C), Modifier.weight(1f))
                            }
                        }

                        item {
                            Button(
                                onClick = { downloadMyMonthlyPdf() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Download Monthly Report PDF ($currentMonthLabel)")
                            }
                        }

                        if (monthlyRecords.isEmpty()) {
                            item {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "No attendance records logged yet.",
                                        modifier = Modifier.padding(16.dp),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        } else {
                            items(monthlyRecords, key = { it.recordId }) { rec ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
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
                                                text = "GPS: In ${String.format("%.6f, %.6f", rec.checkInLat, rec.checkInLng)}" +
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
            onSubmit = { currentPassword, newPassword, onError ->
                scope.launch {
                    val result = repository.changeOwnPassword(
                        uid = profile.uid,
                        currentPassword = currentPassword,
                        newPassword = newPassword
                    )
                    if (result.isSuccess) {
                        mustChangePassword = false
                        showChangePasswordDialog = false
                        statusBanner = "Password updated successfully. Use your new password on your next login."
                    } else {
                        onError(result.exceptionOrNull()?.localizedMessage ?: "Failed to update password.")
                    }
                }
            }
        )
    }
}

@Composable
private fun TodayTimeBox(
    label: String,
    time: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .padding(vertical = 10.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = time,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = accent
        )
    }
}

@Composable
private fun AppMenuTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badgeBg: Color,
    badgeTint: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .height(124.dp)
            .alpha(if (enabled) 1f else 0.58f)
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = badgeTint,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MiniKpiBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = accent
            )
        }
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
