package com.wb.attendance.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
import com.wb.attendance.export.PdfReportExporter
import com.wb.attendance.ui.components.MunicipalityWatermarkBackground
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class EmployeeMonthlySummary(
    val employee: UserProfile,
    val onTimeDays: Int,
    val lateArrivals: Int,
    val earlyDepartures: Int,
    val clDeducted: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthlyTrendReportScreen(
    monthPrefix: String,
    officeSettings: OfficeSettings,
    employees: List<UserProfile>,
    repository: AttendanceRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val dateFormatter = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd") }
    val todayIst = remember { LocalDate.now(WbOfficeTimingEngine.IST_ZONE) }

    var startDateIst by remember(monthPrefix) {
        mutableStateOf(todayIst.withDayOfMonth(1).format(dateFormatter))
    }
    var endDateIst by remember(monthPrefix) {
        mutableStateOf(todayIst.format(dateFormatter))
    }
    var selectedDepartment by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var statusFocus by remember { mutableStateOf("ALL") } // ALL, LATE, CL, EARLY
    var showDateRangeDialog by remember { mutableStateOf(false) }

    var rangeRecords by remember { mutableStateOf<List<AttendanceRecord>>(emptyList()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(startDateIst, endDateIst) {
        try {
            errorText = null
            rangeRecords = repository.getAttendanceByDateRange(startDateIst, endDateIst)
        } catch (e: Exception) {
            errorText = e.localizedMessage
        }
    }

    val departments = remember(employees) {
        listOf("ALL") + employees.mapNotNull { it.department.takeIf(String::isNotBlank) }.distinct().sorted()
    }

    val filteredEmployees = remember(employees, selectedDepartment, searchQuery) {
        employees.filter { emp ->
            val matchesDept = selectedDepartment == "ALL" || emp.department == selectedDepartment
            val matchesQuery = searchQuery.isBlank() ||
                emp.fullName.contains(searchQuery, ignoreCase = true) ||
                emp.employeeCode.contains(searchQuery, ignoreCase = true)
            matchesDept && matchesQuery
        }
    }

    val filteredRecords = remember(rangeRecords, filteredEmployees, statusFocus) {
        val allowedUids = filteredEmployees.map { it.uid }.toSet()
        rangeRecords.filter { rec ->
            if (!allowedUids.contains(rec.uid)) return@filter false
            when (statusFocus) {
                "LATE" -> rec.checkInStatus == WbOfficeTimingEngine.STATUS_LATE
                "CL" -> rec.status == WbOfficeTimingEngine.STATUS_ABSENT_CL_DEDUCTED ||
                    rec.checkInStatus == WbOfficeTimingEngine.STATUS_LATE
                "EARLY" -> rec.earlyDeparture
                else -> true
            }
        }
    }

    val dailyBuckets = remember(filteredRecords) {
        filteredRecords
            .groupBy { it.dateIst }
            .toSortedMap()
            .map { (date, recs) ->
                val lateCount = recs.count { it.checkInStatus == WbOfficeTimingEngine.STATUS_LATE }
                val clEvents = recs.count { it.status == WbOfficeTimingEngine.STATUS_ABSENT_CL_DEDUCTED }
                Triple(date.takeLast(2), lateCount, clEvents)
            }
    }

    val employeeSummaries = remember(filteredEmployees, filteredRecords, statusFocus) {
        val byUid = filteredRecords.groupBy { it.uid }
        filteredEmployees.map { emp ->
            val recs = byUid[emp.uid].orEmpty()
            val onTime = recs.count { it.checkInStatus == WbOfficeTimingEngine.STATUS_ON_TIME }
            val late = recs.count { it.checkInStatus == WbOfficeTimingEngine.STATUS_LATE }
            val early = recs.count { it.earlyDeparture }
            val overrideCl = recs.count { it.status == WbOfficeTimingEngine.STATUS_ABSENT_CL_DEDUCTED }
            val clFromLates = WbOfficeTimingEngine.calculateClDeductions(late)
            EmployeeMonthlySummary(
                employee = emp,
                onTimeDays = onTime,
                lateArrivals = late,
                earlyDepartures = early,
                clDeducted = clFromLates + overrideCl
            )
        }.filter { summary ->
            when (statusFocus) {
                "LATE" -> summary.lateArrivals > 0
                "CL" -> summary.clDeducted > 0
                "EARLY" -> summary.earlyDepartures > 0
                else -> true
            }
        }.sortedByDescending { it.clDeducted * 10 + it.lateArrivals }
    }

    val totalLateArrivals = employeeSummaries.sumOf { it.lateArrivals }
    val totalClDeductions = employeeSummaries.sumOf { it.clDeducted }
    val totalOnTime = employeeSummaries.sumOf { it.onTimeDays }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Trend Report") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showDateRangeDialog = true }) {
                        Icon(Icons.Default.DateRange, contentDescription = "Select Custom Date Range")
                    }
                    IconButton(onClick = {
                        PdfReportExporter.exportOfficialMonthlyPdf(
                            context = context,
                            title = "WB_Official_Attendance_${startDateIst}_to_${endDateIst}",
                            startDateIst = startDateIst,
                            endDateIst = endDateIst,
                            office = officeSettings,
                            summaries = employeeSummaries,
                            records = filteredRecords
                        )
                    }) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = "Export Official PDF")
                    }
                    IconButton(onClick = {
                        CsvExporter.exportAttendanceCsv(
                            context = context,
                            title = "Trend_${startDateIst}_to_${endDateIst}",
                            employees = filteredEmployees,
                            records = filteredRecords
                        )
                    }) {
                        Icon(Icons.Default.Download, contentDescription = "Export Range CSV")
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$startDateIst → $endDateIst",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedButton(onClick = { showDateRangeDialog = true }) {
                        Text("Custom Range")
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = startDateIst == todayIst.withDayOfMonth(1).format(dateFormatter),
                        onClick = {
                            startDateIst = todayIst.withDayOfMonth(1).format(dateFormatter)
                            endDateIst = todayIst.format(dateFormatter)
                        },
                        label = { Text("MTD") }
                    )
                    FilterChip(
                        selected = startDateIst == todayIst.minusDays(6).format(dateFormatter),
                        onClick = {
                            startDateIst = todayIst.minusDays(6).format(dateFormatter)
                            endDateIst = todayIst.format(dateFormatter)
                        },
                        label = { Text("Last 7d") }
                    )
                    FilterChip(
                        selected = startDateIst == todayIst.minusDays(29).format(dateFormatter),
                        onClick = {
                            startDateIst = todayIst.minusDays(29).format(dateFormatter)
                            endDateIst = todayIst.format(dateFormatter)
                        },
                        label = { Text("Last 30d") }
                    )
                    val prevMonthStart = todayIst.minusMonths(1).withDayOfMonth(1)
                    val prevMonthEnd = prevMonthStart.withDayOfMonth(prevMonthStart.lengthOfMonth())
                    FilterChip(
                        selected = startDateIst == prevMonthStart.format(dateFormatter),
                        onClick = {
                            startDateIst = prevMonthStart.format(dateFormatter)
                            endDateIst = prevMonthEnd.format(dateFormatter)
                        },
                        label = { Text("Prev Month") }
                    )
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Filter by officer name or code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("ALL" to "All", "LATE" to "Late Only", "CL" to "CL Deducted", "EARLY" to "Early Dep.").forEach { (key, label) ->
                        FilterChip(
                            selected = statusFocus == key,
                            onClick = { statusFocus = key },
                            label = { Text(label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    departments.forEach { dept ->
                        FilterChip(
                            selected = selectedDepartment == dept,
                            onClick = { selectedDepartment = dept },
                            label = { Text(if (dept == "ALL") "All Depts" else dept) }
                        )
                    }
                }
            }

            if (errorText != null) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(errorText!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrendMetricCard("On-Time Punches", totalOnTime.toString(), Color(0xFF15803D), Modifier.weight(1f))
                    TrendMetricCard("Late Arrivals", totalLateArrivals.toString(), Color(0xFFB45309), Modifier.weight(1f))
                    TrendMetricCard("CL Deducted", totalClDeductions.toString(), Color(0xFFDC2626), Modifier.weight(1f))
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Daily Late Arrivals & CL Deductions",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Amber: Late check-ins (10:16–11:00 AM IST) · Crimson: CL deductions",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        if (dailyBuckets.isEmpty()) {
                            Text("No attendance logs found in selected date range.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            val maxVal = dailyBuckets.maxOf { maxOf(it.second + it.third, 1) }.toFloat()
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp)
                            ) {
                                val slotWidth = size.width / dailyBuckets.size.coerceAtLeast(1)
                                val barWidth = (slotWidth * 0.55f).coerceAtLeast(6f)
                                dailyBuckets.forEachIndexed { index, (_, late, cl) ->
                                    val x = index * slotWidth + (slotWidth - barWidth) / 2f
                                    val lateH = (late / maxVal) * (size.height - 16f)
                                    val clH = (cl / maxVal) * (size.height - 16f)

                                    if (late > 0) {
                                        drawRect(
                                            color = Color(0xFFD97706),
                                            topLeft = Offset(x, size.height - lateH - clH),
                                            size = Size(barWidth, lateH)
                                        )
                                    }
                                    if (cl > 0) {
                                        drawRect(
                                            color = Color(0xFFDC2626),
                                            topLeft = Offset(x, size.height - clH),
                                            size = Size(barWidth, clH)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Staff Late & Casual Leave Ledger",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            items(employeeSummaries, key = { it.employee.uid }) { item ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(item.employee.fullName, fontWeight = FontWeight.Bold)
                                Text(
                                    "${item.employee.employeeCode} · ${item.employee.department}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                text = "${item.clDeducted} CL Deducted",
                                color = if (item.clDeducted > 0) Color(0xFFDC2626) else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Text(
                            text = "On-Time: ${item.onTimeDays} · Late Arrivals: ${item.lateArrivals} · Early Departures: ${item.earlyDepartures}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val progressToNextCl = ((item.lateArrivals % 3) / 3f).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { if (item.lateArrivals > 0 && item.lateArrivals % 3 == 0) 1f else progressToNextCl },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        }
    }

    if (showDateRangeDialog) {
        val pickerState = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showDateRangeDialog = false },
            confirmButton = {
                Button(
                    onClick = {
                        val startMs = pickerState.selectedStartDateMillis
                        val endMs = pickerState.selectedEndDateMillis ?: startMs
                        if (startMs != null && endMs != null) {
                            startDateIst = Instant.ofEpochMilli(startMs)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                                .format(dateFormatter)
                            endDateIst = Instant.ofEpochMilli(endMs)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                                .format(dateFormatter)
                        }
                        showDateRangeDialog = false
                    }
                ) {
                    Text("Apply Range")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDateRangeDialog = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DateRangePicker(state = pickerState, modifier = Modifier.height(420.dp))
        }
    }
}

@Composable
private fun TrendMetricCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = accent)
        }
    }
}
