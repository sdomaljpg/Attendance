package com.wb.attendance.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import com.wb.attendance.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wb.attendance.data.model.AttendanceRecord
import com.wb.attendance.data.model.OfficeSettings
import com.wb.attendance.data.model.UserProfile
import com.wb.attendance.data.repository.AttendanceRepository
import com.wb.attendance.domain.WbOfficeTimingEngine
import com.wb.attendance.export.CsvExporter
import com.wb.attendance.ui.components.MunicipalityWatermarkBackground
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExecutiveDashboardScreen(
    executive: UserProfile,
    repository: AttendanceRepository,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val todayIst = remember {
        LocalDate.now(WbOfficeTimingEngine.IST_ZONE).format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
    }
    val currentMonthIst = remember { todayIst.substring(0, 7) }

    var employees by remember { mutableStateOf<List<UserProfile>>(emptyList()) }
    var todayRecords by remember { mutableStateOf<List<AttendanceRecord>>(emptyList()) }
    var officeSettings by remember { mutableStateOf(OfficeSettings()) }
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }
    var bannerMessage by remember { mutableStateOf<String?>(null) }

    var showRegisterDialog by remember { mutableStateOf(false) }
    var pendingRegistrationDraft by remember { mutableStateOf<EmployeeRegistrationDraft?>(null) }
    var showOfficeDialog by remember { mutableStateOf(false) }
    var showMonthlyReport by remember { mutableStateOf(false) }
    var showAuditLog by remember { mutableStateOf(false) }
    var enrollTargetEmployee by remember { mutableStateOf<UserProfile?>(null) }
    var deleteTargetEmployee by remember { mutableStateOf<UserProfile?>(null) }

    if (showAuditLog) {
        SecurityAuditLogScreen(
            repository = repository,
            onBack = { showAuditLog = false }
        )
        return
    }

    if (showMonthlyReport) {
        MonthlyTrendReportScreen(
            monthPrefix = currentMonthIst,
            officeSettings = officeSettings,
            employees = employees,
            repository = repository,
            onBack = { showMonthlyReport = false }
        )
        return
    }

    LaunchedEffect(Unit) {
        try {
            officeSettings = repository.getOfficeSettings()
        } catch (e: Exception) {
            bannerMessage = e.localizedMessage
        }
    }

    DisposableEffect(todayIst) {
        val empSub = repository.observeAllEmployees(
            onUpdate = { employees = it },
            onError = { bannerMessage = it.localizedMessage }
        )
        val attSub = repository.observeAttendanceByDate(
            dateIst = todayIst,
            onUpdate = { todayRecords = it },
            onError = { bannerMessage = it.localizedMessage }
        )
        onDispose {
            empSub.remove()
            attSub.remove()
        }
    }

    val recordByUid = remember(todayRecords) { todayRecords.associateBy { it.uid } }

    val totalStaff = employees.size
    val onTimeCount = todayRecords.count { it.checkInStatus == WbOfficeTimingEngine.STATUS_ON_TIME }
    val lateCount = todayRecords.count { it.checkInStatus == WbOfficeTimingEngine.STATUS_LATE }
    val earlyCount = todayRecords.count { it.earlyDeparture }
    val absentCount = (totalStaff - onTimeCount - lateCount).coerceAtLeast(0)

    val filteredEmployees = employees.filter { emp ->
        val rec = recordByUid[emp.uid]
        val matchesSearch = searchQuery.isBlank() ||
            emp.fullName.contains(searchQuery, ignoreCase = true) ||
            emp.employeeCode.contains(searchQuery, ignoreCase = true) ||
            emp.department.contains(searchQuery, ignoreCase = true)

        val matchesFilter = when (statusFilter) {
            "ON_TIME" -> rec?.checkInStatus == WbOfficeTimingEngine.STATUS_ON_TIME
            "LATE" -> rec?.checkInStatus == WbOfficeTimingEngine.STATUS_LATE
            "EARLY" -> rec?.earlyDeparture == true
            "ABSENT" -> rec == null || rec.checkInStatus == WbOfficeTimingEngine.STATUS_ABSENT_CUTOFF
            else -> true
        }
        matchesSearch && matchesFilter
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_mal_municipality_logo),
                            contentDescription = "Mal Municipality Crest",
                            modifier = Modifier.size(30.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Executive Officer Console")
                    }
                },
                actions = {
                    IconButton(onClick = { showAuditLog = true }) {
                        Icon(Icons.Default.Security, contentDescription = "Security Audit Log")
                    }
                    IconButton(onClick = { showMonthlyReport = true }) {
                        Icon(Icons.Default.BarChart, contentDescription = "Monthly Trend Report")
                    }
                    IconButton(onClick = { showOfficeDialog = true }) {
                        Icon(Icons.Default.LocationOn, contentDescription = "Office Geofence")
                    }
                    IconButton(onClick = { showRegisterDialog = true }) {
                        Icon(Icons.Default.PersonAdd, contentDescription = "Register Employee")
                    }
                    IconButton(onClick = {
                        CsvExporter.exportAttendanceCsv(
                            context = context,
                            title = "Daily_${todayIst}",
                            employees = employees,
                            records = todayRecords
                        )
                    }) {
                        Icon(Icons.Default.Download, contentDescription = "Export Daily CSV")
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
                Text(
                    text = "Date (IST): $todayIst · Geofence: ${officeSettings.radiusMetres.toInt()}m @ ${officeSettings.latitude}, ${officeSettings.longitude}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryStatCard("Total Staff", totalStaff.toString(), Modifier.weight(1f))
                    SummaryStatCard("On-Time", onTimeCount.toString(), Modifier.weight(1f))
                    SummaryStatCard("Late", lateCount.toString(), Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryStatCard("Absent", absentCount.toString(), Modifier.weight(1f))
                    SummaryStatCard("Early Dep.", earlyCount.toString(), Modifier.weight(1f))
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val monthly = repository.getMonthlyAttendance(currentMonthIst)
                                CsvExporter.exportAttendanceCsv(
                                    context = context,
                                    title = "Monthly_${currentMonthIst}",
                                    employees = employees,
                                    records = monthly
                                )
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Monthly CSV")
                    }
                }
            }

            if (bannerMessage != null) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(bannerMessage!!, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search name, ID, or department") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ALL", "ON_TIME", "LATE", "ABSENT", "EARLY").forEach { key ->
                        OutlinedButton(onClick = { statusFilter = key }) {
                            Text(key)
                        }
                    }
                }
            }

            items(filteredEmployees, key = { it.uid }) { emp ->
                val rec = recordByUid[emp.uid]
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(emp.fullName, fontWeight = FontWeight.Bold)
                                Text(
                                    "${emp.employeeCode} · ${emp.department}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                text = rec?.status ?: "Not Checked In",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                        Text(
                            text = "In: ${WbOfficeTimingEngine.formatTimeIst(rec?.checkInTimestamp)} (${rec?.checkInDistance?.let { String.format("%.1fm", it) } ?: "—"}) · Out: ${WbOfficeTimingEngine.formatTimeIst(rec?.checkOutTimestamp)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        if (rec?.checkInLat != null && rec.checkInLng != null) {
                            Text(
                                text = "GPS Stamp: In ${String.format("%.6f, %.6f", rec.checkInLat, rec.checkInLng)}" +
                                    if (rec.checkOutLat != null && rec.checkOutLng != null) {
                                        " · Out ${String.format("%.6f, %.6f", rec.checkOutLat, rec.checkOutLng)}"
                                    } else {
                                        ""
                                    },
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Text(
                            text = "Bound Phone: ${emp.deviceModel ?: "Unbound"} · Face: ${if (emp.isFaceEnrolled) "Live Photo Enrolled" else "Pending"} · Monthly Late: ${emp.monthlyLateCount} · CL Deducted: ${emp.monthlyClDeducted}",
                            style = MaterialTheme.typography.bodySmall
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { enrollTargetEmployee = emp },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (emp.isFaceEnrolled) "Re-Enroll Face" else "Enroll Face")
                            }
                            Button(
                                onClick = {
                                    scope.launch {
                                        repository.resetBoundDevice(emp)
                                        bannerMessage = "Reset bound device for ${emp.fullName}"
                                    }
                                },
                                enabled = emp.isDeviceBound,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Reset Device")
                            }
                            IconButton(
                                onClick = { deleteTargetEmployee = emp }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete Staff ${emp.fullName}",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }

    if (enrollTargetEmployee != null) {
        val target = enrollTargetEmployee!!
        ModalBottomSheet(onDismissRequest = { enrollTargetEmployee = null }) {
            FaceVerificationSheet(
                title = "Enroll Face: ${target.fullName}",
                enrolledVectorCsv = null,
                enrollmentMode = true,
                onVerified = { _, vectorCsv ->
                    enrollTargetEmployee = null
                    scope.launch {
                        repository.enrollEmployeeFaceVector(target.uid, vectorCsv)
                        bannerMessage = "Facial landmark vector saved for ${target.fullName}"
                    }
                },
                onCancel = { enrollTargetEmployee = null }
            )
        }
    }

    if (showRegisterDialog) {
        RegisterEmployeeDialog(
            onDismiss = { showRegisterDialog = false },
            onNextCaptureLivePhoto = { draft ->
                showRegisterDialog = false
                pendingRegistrationDraft = draft
            }
        )
    }

    if (pendingRegistrationDraft != null) {
        val draft = pendingRegistrationDraft!!
        ModalBottomSheet(onDismissRequest = { pendingRegistrationDraft = null }) {
            FaceVerificationSheet(
                title = "Live Registration Photo: ${draft.fullName}",
                enrolledVectorCsv = null,
                enrollmentMode = true,
                onVerified = { _, vectorCsv ->
                    pendingRegistrationDraft = null
                    scope.launch {
                        try {
                            repository.registerEmployee(
                                fullName = draft.fullName,
                                employeeCode = draft.employeeCode,
                                department = draft.department,
                                designation = draft.designation,
                                email = draft.email,
                                initialPassword = draft.initialPassword,
                                faceVector = vectorCsv,
                                mustChangePassword = draft.mustChangePassword
                            )
                            bannerMessage = "Registered ${draft.fullName} with live photo & default password"
                        } catch (e: Exception) {
                            bannerMessage = "Registration error: ${e.localizedMessage}"
                        }
                    }
                },
                onCancel = { pendingRegistrationDraft = null }
            )
        }
    }

    if (deleteTargetEmployee != null) {
        val target = deleteTargetEmployee!!
        AlertDialog(
            onDismissRequest = { deleteTargetEmployee = null },
            title = { Text("Delete Staff Member?") },
            text = {
                Text(
                    "Remove ${target.fullName} (${target.employeeCode}) from the active staff register? This action is logged in the Security Audit Log."
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        deleteTargetEmployee = null
                        scope.launch {
                            try {
                                repository.deleteEmployee(target)
                                bannerMessage = "Deleted staff member ${target.fullName}"
                            } catch (e: Exception) {
                                bannerMessage = "Delete failed: ${e.localizedMessage}"
                            }
                        }
                    }
                ) {
                    Text("Confirm Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetEmployee = null }) { Text("Cancel") }
            }
        )
    }

    if (showOfficeDialog) {
        OfficeSettingsDialog(
            current = officeSettings,
            onDismiss = { showOfficeDialog = false },
            onSave = { name, lat, lng, radius ->
                scope.launch {
                    try {
                        repository.updateOfficeSettings(executive.uid, name, lat, lng, radius)
                        officeSettings = repository.getOfficeSettings()
                        bannerMessage = "Updated office geofence to ${radius.toInt()}m"
                        showOfficeDialog = false
                    } catch (e: Exception) {
                        bannerMessage = "Failed to save office settings: ${e.localizedMessage}"
                    }
                }
            }
        )
    }
}

@Composable
private fun SummaryStatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
    }
}

private data class EmployeeRegistrationDraft(
    val fullName: String,
    val employeeCode: String,
    val department: String,
    val designation: String,
    val email: String,
    val initialPassword: String,
    val mustChangePassword: Boolean
)

@Composable
private fun RegisterEmployeeDialog(
    onDismiss: () -> Unit,
    onNextCaptureLivePhoto: (EmployeeRegistrationDraft) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var dept by remember { mutableStateOf("") }
    var desig by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("Mal@1234") }
    var requireChange by remember { mutableStateOf(true) }

    val canProceed = name.isNotBlank() && code.isNotBlank() && email.isNotBlank() && password.length >= 6

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Register Employee (Live Photo Required)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Step 1 of 2: Enter official details and a default password (staff can change it on their phone after login).",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full Name") })
                OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Employee Code") })
                OutlinedTextField(value = dept, onValueChange = { dept = it }, label = { Text("Department") })
                OutlinedTextField(value = desig, onValueChange = { desig = it }, label = { Text("Designation") })
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Official Email") })
                OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Default Password (min 6 chars)") })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = requireChange, onCheckedChange = { requireChange = it })
                    Text(
                        text = "Prompt staff to change password on 1st phone login",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canProceed,
                onClick = {
                    onNextCaptureLivePhoto(
                        EmployeeRegistrationDraft(
                            fullName = name.trim(),
                            employeeCode = code.trim().uppercase(),
                            department = dept.trim().ifBlank { "General Administration" },
                            designation = desig.trim().ifBlank { "Assistant" },
                            email = email.trim(),
                            initialPassword = password,
                            mustChangePassword = requireChange
                        )
                    )
                }
            ) {
                Text("Next: Capture Live Photo")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun OfficeSettingsDialog(
    current: OfficeSettings,
    onDismiss: () -> Unit,
    onSave: (String, Double, Double, Double) -> Unit
) {
    var name by remember { mutableStateOf(current.officeName) }
    var lat by remember { mutableStateOf(current.latitude.toString()) }
    var lng by remember { mutableStateOf(current.longitude.toString()) }
    var radius by remember { mutableStateOf(current.radiusMetres.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Office GPS & Geofence") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Office Name") })
                OutlinedTextField(value = lat, onValueChange = { lat = it }, label = { Text("Latitude") })
                OutlinedTextField(value = lng, onValueChange = { lng = it }, label = { Text("Longitude") })
                OutlinedTextField(value = radius, onValueChange = { radius = it }, label = { Text("Geofence Radius (m)") })
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    name,
                    lat.toDoubleOrNull() ?: current.latitude,
                    lng.toDoubleOrNull() ?: current.longitude,
                    radius.toDoubleOrNull() ?: 30.0
                )
            }) {
                Text("Save Office GPS")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
