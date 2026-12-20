package com.wb.attendance.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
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
import com.wb.attendance.R
import com.wb.attendance.data.model.AttendanceRecord
import com.wb.attendance.data.model.OfficeSettings
import com.wb.attendance.data.model.UserProfile
import com.wb.attendance.data.repository.AttendanceRepository
import com.wb.attendance.domain.WbOfficeTimingEngine
import com.wb.attendance.export.CsvExporter
import com.wb.attendance.export.PdfReportExporter
import com.wb.attendance.ui.components.MunicipalityWatermarkBackground
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private enum class ExecutiveTab {
    HOME,
    MONITOR,
    EMPLOYEES,
    TRENDS,
    AUDIT
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExecutiveDashboardScreen(
    executive: UserProfile,
    repository: AttendanceRepository,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val todayIst = remember {
        LocalDate.now(WbOfficeTimingEngine.IST_ZONE).format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
    }
    val currentMonthIst = remember { todayIst.substring(0, 7) }
    val currentMonthLabel = remember {
        LocalDate.now(WbOfficeTimingEngine.IST_ZONE).format(DateTimeFormatter.ofPattern("MMM yyyy"))
    }

    var activeTab by remember { mutableStateOf(ExecutiveTab.HOME) }
    var employees by remember { mutableStateOf<List<UserProfile>>(emptyList()) }
    var todayRecords by remember { mutableStateOf<List<AttendanceRecord>>(emptyList()) }
    var officeSettings by remember { mutableStateOf(OfficeSettings()) }
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }
    var directoryFilter by remember { mutableStateOf("ALL") } // "ALL" or "ENROLLED"
    var directorySearch by remember { mutableStateOf("") }
    var bannerMessage by remember { mutableStateOf<String?>(null) }

    var showRegisterDialog by remember { mutableStateOf(false) }
    var pendingRegistrationDraft by remember { mutableStateOf<EmployeeRegistrationDraft?>(null) }
    var showOfficeDialog by remember { mutableStateOf(false) }
    var enrollTargetEmployee by remember { mutableStateOf<UserProfile?>(null) }
    var deleteTargetEmployee by remember { mutableStateOf<UserProfile?>(null) }
    var detailTargetEmployee by remember { mutableStateOf<UserProfile?>(null) }
    var detailRecords by remember { mutableStateOf<List<AttendanceRecord>>(emptyList()) }
    var isLoadingDetail by remember { mutableStateOf(false) }
    var isAppLocked by remember { mutableStateOf(true) }

    val isPrimaryAdmin = remember(executive.email) {
        executive.email.equals("sdomaljpg@gmail.com", ignoreCase = true)
    }
    val canEditApp = isPrimaryAdmin || !isAppLocked

    LaunchedEffect(Unit) {
        try {
            officeSettings = repository.getOfficeSettings()
            isAppLocked = repository.isAppLocked()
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

    fun closeDrawerAndRun(action: () -> Unit) {
        scope.launch {
            drawerState.close()
            action()
        }
    }

    fun openStaffDetails(emp: UserProfile) {
        detailTargetEmployee = emp
        detailRecords = emptyList()
        isLoadingDetail = true
        scope.launch {
            try {
                detailRecords = repository.getEmployeeAttendanceHistory(emp.uid)
            } catch (e: Exception) {
                bannerMessage = "Unable to load history for ${emp.fullName}: ${e.localizedMessage}"
            } finally {
                isLoadingDetail = false
            }
        }
    }

    fun downloadLatestApk() {
        scope.launch {
            bannerMessage = "Checking for the latest app update..."
            val latest = repository.getLatestAppReleaseUrl()
            if (latest != null) {
                bannerMessage = "Opening latest app APK (v${latest.first})..."
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(latest.second)))
            } else {
                bannerMessage = "No APK update is published yet. Upload one from the desktop console."
            }
        }
    }

    val recordByUid = remember(todayRecords) { todayRecords.associateBy { it.uid } }

    val totalStaff = employees.size
    val enrolledStaff = remember(employees) { employees.filter { it.isFaceEnrolled } }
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

    val directoryBaseList = if (directoryFilter == "ENROLLED") enrolledStaff else employees
    val directoryEmployees = directoryBaseList.filter { emp ->
        directorySearch.isBlank() ||
            emp.fullName.contains(directorySearch, ignoreCase = true) ||
            emp.employeeCode.contains(directorySearch, ignoreCase = true) ||
            emp.department.contains(directorySearch, ignoreCase = true) ||
            emp.email.contains(directorySearch, ignoreCase = true) ||
            emp.mobileNumber.contains(directorySearch, ignoreCase = true)
    }

    // Full-screen sub-screens navigated via menu bar or bottom navigation bar
    if (activeTab == ExecutiveTab.AUDIT) {
        SecurityAuditLogScreen(
            repository = repository,
            onBack = { activeTab = ExecutiveTab.HOME }
        )
        return
    }

    if (activeTab == ExecutiveTab.TRENDS) {
        MonthlyTrendReportScreen(
            monthPrefix = currentMonthIst,
            officeSettings = officeSettings,
            employees = employees,
            repository = repository,
            onBack = { activeTab = ExecutiveTab.HOME }
        )
        return
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp)
                ) {
                    // Drawer Header with Mal Municipality Crest & Executive Officer Profile
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_mal_municipality_logo),
                            contentDescription = "Mal Municipality Crest",
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = executive.fullName.ifBlank { "Executive Officer" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = executive.designation.ifBlank { "Executive Officer" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = executive.email,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.Home, contentDescription = null) },
                        label = { Text("Home Grid") },
                        selected = activeTab == ExecutiveTab.HOME,
                        onClick = { closeDrawerAndRun { activeTab = ExecutiveTab.HOME } },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.Dashboard, contentDescription = null) },
                        label = { Text("Executive Monitor") },
                        selected = activeTab == ExecutiveTab.MONITOR,
                        onClick = { closeDrawerAndRun { activeTab = ExecutiveTab.MONITOR } },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.Groups, contentDescription = null) },
                        label = { Text("Employee List & PDF (${employees.size})") },
                        selected = activeTab == ExecutiveTab.EMPLOYEES,
                        onClick = { closeDrawerAndRun { activeTab = ExecutiveTab.EMPLOYEES } },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.BarChart, contentDescription = null) },
                        label = { Text("Monthly Trend Report") },
                        selected = false,
                        onClick = { closeDrawerAndRun { activeTab = ExecutiveTab.TRENDS } },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.Security, contentDescription = null) },
                        label = { Text("Security Audit Log") },
                        selected = false,
                        onClick = { closeDrawerAndRun { activeTab = ExecutiveTab.AUDIT } },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    Text(
                        text = "Administration",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.PersonAdd, contentDescription = null) },
                        label = { Text(if (canEditApp) "Register New Employee" else "Register Employee (Locked)") },
                        selected = false,
                        onClick = {
                            closeDrawerAndRun {
                                if (canEditApp) {
                                    showRegisterDialog = true
                                } else {
                                    bannerMessage = "App edits are locked by the Administrator (sdomaljpg@gmail.com)."
                                }
                            }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.LocationOn, contentDescription = null) },
                        label = { Text(if (canEditApp) "Office GPS & Geofence" else "Office GPS (Locked)") },
                        selected = false,
                        onClick = {
                            closeDrawerAndRun {
                                if (canEditApp) {
                                    showOfficeDialog = true
                                } else {
                                    bannerMessage = "App edits are locked by the Administrator (sdomaljpg@gmail.com)."
                                }
                            }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    Text(
                        text = "Downloads & Reports",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.PictureAsPdf, contentDescription = null) },
                        label = { Text("All Employees PDF (${employees.size})") },
                        selected = false,
                        onClick = {
                            closeDrawerAndRun {
                                PdfReportExporter.exportEmployeeDirectoryPdf(
                                    context = context,
                                    title = "Mal_Municipality_All_Employees_$todayIst",
                                    enrolledOnly = false,
                                    office = officeSettings,
                                    employees = employees
                                )
                            }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.PictureAsPdf, contentDescription = null) },
                        label = { Text("Enrolled Employees PDF (${enrolledStaff.size})") },
                        selected = false,
                        onClick = {
                            closeDrawerAndRun {
                                PdfReportExporter.exportEmployeeDirectoryPdf(
                                    context = context,
                                    title = "Mal_Municipality_Enrolled_Employees_$todayIst",
                                    enrolledOnly = true,
                                    office = officeSettings,
                                    employees = enrolledStaff
                                )
                            }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.Download, contentDescription = null) },
                        label = { Text("Export Daily CSV") },
                        selected = false,
                        onClick = {
                            closeDrawerAndRun {
                                CsvExporter.exportAttendanceCsv(
                                    context = context,
                                    title = "Daily_$todayIst",
                                    employees = employees,
                                    records = todayRecords
                                )
                            }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.Download, contentDescription = null) },
                        label = { Text("Export Monthly CSV") },
                        selected = false,
                        onClick = {
                            closeDrawerAndRun {
                                scope.launch {
                                    val monthly = repository.getMonthlyAttendance(currentMonthIst)
                                    CsvExporter.exportAttendanceCsv(
                                        context = context,
                                        title = "Monthly_$currentMonthIst",
                                        employees = employees,
                                        records = monthly
                                    )
                                }
                            }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    NavigationDrawerItem(
                        icon = { Icon(Icons.Default.Download, contentDescription = null) },
                        label = { Text("Download Latest App (.apk)") },
                        selected = false,
                        onClick = { closeDrawerAndRun { downloadLatestApk() } },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    NavigationDrawerItem(
                        icon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null) },
                        label = { Text("Sign Out") },
                        selected = false,
                        onClick = {
                            closeDrawerAndRun {
                                repository.signOut()
                                onSignedOut()
                            }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Open Menu")
                        }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_mal_municipality_logo),
                                contentDescription = "Mal Municipality Crest",
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when (activeTab) {
                                    ExecutiveTab.HOME -> "Executive Home"
                                    ExecutiveTab.MONITOR -> "Executive Monitor"
                                    ExecutiveTab.EMPLOYEES -> "Employee Directory"
                                    else -> "Executive Console"
                                },
                                maxLines = 1
                            )
                        }
                    },
                    actions = {
                        if (canEditApp) {
                            IconButton(onClick = { showRegisterDialog = true }) {
                                Icon(Icons.Default.PersonAdd, contentDescription = "Register Employee")
                            }
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                    NavigationBarItem(
                        selected = activeTab == ExecutiveTab.HOME,
                        onClick = { activeTab = ExecutiveTab.HOME },
                        icon = { Icon(Icons.Default.Home, contentDescription = null) },
                        label = { Text("Home") }
                    )
                    NavigationBarItem(
                        selected = activeTab == ExecutiveTab.MONITOR,
                        onClick = { activeTab = ExecutiveTab.MONITOR },
                        icon = { Icon(Icons.Default.Dashboard, contentDescription = null) },
                        label = { Text("Monitor") }
                    )
                    NavigationBarItem(
                        selected = activeTab == ExecutiveTab.EMPLOYEES,
                        onClick = { activeTab = ExecutiveTab.EMPLOYEES },
                        icon = { Icon(Icons.Default.Groups, contentDescription = null) },
                        label = { Text("Staff") }
                    )
                    NavigationBarItem(
                        selected = activeTab == ExecutiveTab.TRENDS,
                        onClick = { activeTab = ExecutiveTab.TRENDS },
                        icon = { Icon(Icons.Default.BarChart, contentDescription = null) },
                        label = { Text("Trends") }
                    )
                    NavigationBarItem(
                        selected = activeTab == ExecutiveTab.AUDIT,
                        onClick = { activeTab = ExecutiveTab.AUDIT },
                        icon = { Icon(Icons.Default.Security, contentDescription = null) },
                        label = { Text("Audit") }
                    )
                }
            }
        ) { padding ->
            MunicipalityWatermarkBackground(modifier = Modifier.padding(padding)) {
                if (activeTab == ExecutiveTab.HOME) {
                    // Phone App-Style 2-column Grid View matching Employee homepage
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
                                        text = executive.fullName.ifBlank { "Executive Officer" },
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "${executive.designation.ifBlank { "Executive Officer" }} · Mal Municipality",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Date (IST): $todayIst · Geofence: ${officeSettings.radiusMetres.toInt()}m",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ExecMiniKpiBox("Total", totalStaff.toString(), Color(0xFF7C2D12), Modifier.weight(1f))
                                ExecMiniKpiBox("On-Time", onTimeCount.toString(), Color(0xFF15803D), Modifier.weight(1f))
                                ExecMiniKpiBox("Late", lateCount.toString(), Color(0xFFB45309), Modifier.weight(1f))
                                ExecMiniKpiBox("Absent", absentCount.toString(), Color(0xFFB91C1C), Modifier.weight(1f))
                            }
                        }

                        if (!canEditApp) {
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7))
                                ) {
                                    Text(
                                        text = "App edits are locked by the Administrator (sdomaljpg@gmail.com). Monitoring, staff details, PDFs, and APK download remain active.",
                                        modifier = Modifier.padding(12.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF78350F)
                                    )
                                }
                            }
                        }

                        if (bannerMessage != null) {
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEDD5))
                                ) {
                                    Text(
                                        text = bannerMessage!!,
                                        modifier = Modifier.padding(12.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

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
                                ExecMenuTile(
                                    title = "Staff Monitor",
                                    subtitle = "Live check-ins & GPS",
                                    icon = Icons.Default.Dashboard,
                                    badgeBg = Color(0xFFFFEDD5),
                                    badgeTint = Color(0xFFC2410C),
                                    onClick = { activeTab = ExecutiveTab.MONITOR },
                                    modifier = Modifier.weight(1f)
                                )
                                ExecMenuTile(
                                    title = "Employee List",
                                    subtitle = "${employees.size} staff · Single PDF",
                                    icon = Icons.Default.Groups,
                                    badgeBg = Color(0xFFDBEAFE),
                                    badgeTint = Color(0xFF1D4ED8),
                                    onClick = { activeTab = ExecutiveTab.EMPLOYEES },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ExecMenuTile(
                                    title = "Monthly Report",
                                    subtitle = "Trends & CL ledger",
                                    icon = Icons.Default.BarChart,
                                    badgeBg = Color(0xFFFEF3C7),
                                    badgeTint = Color(0xFFB45309),
                                    onClick = { activeTab = ExecutiveTab.TRENDS },
                                    modifier = Modifier.weight(1f)
                                )
                                ExecMenuTile(
                                    title = "Register Staff",
                                    subtitle = if (canEditApp) "Add employee & photo" else "Locked by Admin",
                                    icon = Icons.Default.PersonAdd,
                                    badgeBg = if (canEditApp) Color(0xFFDCFCE7) else Color(0xFFE5E7EB),
                                    badgeTint = if (canEditApp) Color(0xFF15803D) else Color(0xFF6B7280),
                                    onClick = {
                                        if (canEditApp) {
                                            showRegisterDialog = true
                                        } else {
                                            bannerMessage = "App edits are locked by the Administrator (sdomaljpg@gmail.com)."
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ExecMenuTile(
                                    title = "All Staff PDF",
                                    subtitle = "Directory register",
                                    icon = Icons.Default.PictureAsPdf,
                                    badgeBg = Color(0xFFFEE2E2),
                                    badgeTint = Color(0xFFB91C1C),
                                    onClick = {
                                        PdfReportExporter.exportEmployeeDirectoryPdf(
                                            context = context,
                                            title = "Mal_Municipality_All_Employees_$todayIst",
                                            enrolledOnly = false,
                                            office = officeSettings,
                                            employees = employees
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                ExecMenuTile(
                                    title = "Download APK",
                                    subtitle = "Latest app update",
                                    icon = Icons.Default.Download,
                                    badgeBg = Color(0xFFDCFCE7),
                                    badgeTint = Color(0xFF166534),
                                    onClick = { downloadLatestApk() },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                ExecMenuTile(
                                    title = "Security Audit",
                                    subtitle = "Alerts & logs",
                                    icon = Icons.Default.Security,
                                    badgeBg = Color(0xFFE0E7FF),
                                    badgeTint = Color(0xFF4338CA),
                                    onClick = { activeTab = ExecutiveTab.AUDIT },
                                    modifier = Modifier.weight(1f)
                                )
                                ExecMenuTile(
                                    title = "Office GPS",
                                    subtitle = if (canEditApp) "${officeSettings.radiusMetres.toInt()}m geofence" else "Locked by Admin",
                                    icon = Icons.Default.LocationOn,
                                    badgeBg = if (canEditApp) Color(0xFFF3E8FF) else Color(0xFFE5E7EB),
                                    badgeTint = if (canEditApp) Color(0xFF7E22CE) else Color(0xFF6B7280),
                                    onClick = {
                                        if (canEditApp) {
                                            showOfficeDialog = true
                                        } else {
                                            bannerMessage = "App edits are locked by the Administrator (sdomaljpg@gmail.com)."
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                } else if (activeTab == ExecutiveTab.EMPLOYEES) {
                    // Dedicated Employee Directory & PDF Download Tab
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
                                SummaryStatCard("All Staff", employees.size.toString(), Modifier.weight(1f))
                                SummaryStatCard("Enrolled", enrolledStaff.size.toString(), Modifier.weight(1f))
                                SummaryStatCard(
                                    "Pending",
                                    (employees.size - enrolledStaff.size).coerceAtLeast(0).toString(),
                                    Modifier.weight(1f)
                                )
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = directoryFilter == "ALL",
                                    onClick = { directoryFilter = "ALL" },
                                    label = { Text("All Employees (${employees.size})") },
                                    modifier = Modifier.weight(1f)
                                )
                                FilterChip(
                                    selected = directoryFilter == "ENROLLED",
                                    onClick = { directoryFilter = "ENROLLED" },
                                    label = { Text("Enrolled Only (${enrolledStaff.size})") },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        item {
                            Button(
                                onClick = {
                                    val enrolledOnly = directoryFilter == "ENROLLED"
                                    PdfReportExporter.exportEmployeeDirectoryPdf(
                                        context = context,
                                        title = if (enrolledOnly) {
                                            "Mal_Municipality_Enrolled_Employees_$todayIst"
                                        } else {
                                            "Mal_Municipality_All_Employees_$todayIst"
                                        },
                                        enrolledOnly = enrolledOnly,
                                        office = officeSettings,
                                        employees = directoryBaseList
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (directoryFilter == "ENROLLED") {
                                        "Download Enrolled Employees PDF"
                                    } else {
                                        "Download All Employees PDF"
                                    }
                                )
                            }
                        }

                        item {
                            OutlinedTextField(
                                value = directorySearch,
                                onValueChange = { directorySearch = it },
                                label = { Text("Search name, code, department, or email") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (bannerMessage != null) {
                            item {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Text(bannerMessage!!, modifier = Modifier.padding(12.dp))
                                }
                            }
                        }

                        items(directoryEmployees, key = { it.uid }) { emp ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(emp.fullName, fontWeight = FontWeight.Bold)
                                            Text(
                                                "${emp.employeeCode} · ${emp.designation} · ${emp.department}",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                            Text(
                                                emp.email,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        }
                                        Text(
                                            text = if (emp.isFaceEnrolled) "Enrolled" else "Pending",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (emp.isFaceEnrolled) {
                                                androidx.compose.ui.graphics.Color(0xFF15803D)
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            }
                                        )
                                    }
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                    Text(
                                        text = "Mob: ${emp.mobileNumber.ifBlank { "—" }} · Phone: ${emp.deviceModel ?: "Unbound"} · Late: ${emp.monthlyLateCount} · CL Ded.: ${emp.monthlyClDeducted}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Button(
                                        onClick = { openStaffDetails(emp) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("View Arrival / Exit & PDF")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Executive Monitor Tab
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SummaryStatCard("Total Staff", totalStaff.toString(), Modifier.weight(1f))
                                SummaryStatCard("On-Time", onTimeCount.toString(), Modifier.weight(1f))
                                SummaryStatCard("Late", lateCount.toString(), Modifier.weight(1f))
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SummaryStatCard("Absent", absentCount.toString(), Modifier.weight(1f))
                                SummaryStatCard("Early Dep.", earlyCount.toString(), Modifier.weight(1f))
                                OutlinedButton(
                                    onClick = { activeTab = ExecutiveTab.EMPLOYEES },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("PDF Lists")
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
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(listOf("ALL", "ON_TIME", "LATE", "ABSENT", "EARLY")) { key ->
                                    FilterChip(
                                        selected = statusFilter == key,
                                        onClick = { statusFilter = key },
                                        label = { Text(key.replace('_', ' ')) }
                                    )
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
                                        text = "Mob: ${emp.mobileNumber.ifBlank { "—" }} · Bound Phone: ${emp.deviceModel ?: "Unbound"} · Face: ${if (emp.isFaceEnrolled) "Live Photo Enrolled" else "Pending"} · Late: ${emp.monthlyLateCount} · CL: ${emp.monthlyClDeducted}",
                                        style = MaterialTheme.typography.bodySmall
                                    )

                                    Spacer(modifier = Modifier.height(10.dp))

                                    OutlinedButton(
                                        onClick = { openStaffDetails(emp) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("View Arrival / Exit & Download PDF")
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { enrollTargetEmployee = emp },
                                            enabled = canEditApp,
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
                                            enabled = canEditApp && emp.isDeviceBound,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Reset Device")
                                        }
                                        if (canEditApp) {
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
            }
        }
    }

    if (enrollTargetEmployee != null) {
        val target = enrollTargetEmployee!!
        val faceSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { enrollTargetEmployee = null },
            sheetState = faceSheetState
        ) {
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
        val faceSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { pendingRegistrationDraft = null },
            sheetState = faceSheetState
        ) {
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
                                mustChangePassword = draft.mustChangePassword,
                                mobileNumber = draft.mobileNumber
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

    if (detailTargetEmployee != null) {
        val target = detailTargetEmployee!!
        StaffAttendanceDetailDialog(
            employee = target,
            records = detailRecords,
            isLoading = isLoadingDetail,
            onDismiss = { detailTargetEmployee = null },
            onDownloadPdf = {
                val safeCode = target.employeeCode.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "EMP" }
                PdfReportExporter.exportEmployeePersonalMonthlyPdf(
                    context = context,
                    title = "Staff_Attendance_${safeCode}_$todayIst",
                    monthLabel = currentMonthLabel,
                    office = officeSettings,
                    employee = target,
                    records = detailRecords,
                    reportHeading = "INDIVIDUAL STAFF ARRIVAL & EXIT REPORT",
                    footerLabel = "Certified Executive Officer Copy  ·  Mal Municipality, Mal, Jalpaiguri"
                )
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
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ExecMenuTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    badgeBg: Color,
    badgeTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .height(122.dp)
            .clickable(onClick = onClick),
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
private fun ExecMiniKpiBox(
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
                .padding(vertical = 10.dp, horizontal = 6.dp),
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
private fun StaffAttendanceDetailDialog(
    employee: UserProfile,
    records: List<AttendanceRecord>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onDownloadPdf: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(employee.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "${employee.employeeCode} · ${employee.department}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Mobile: ${employee.mobileNumber.ifBlank { "—" }} · Email: ${employee.email}\nBound Phone: ${employee.deviceModel ?: "Unbound"}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )
                HorizontalDivider()
                if (isLoading) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Loading arrival & exit records...", style = MaterialTheme.typography.bodySmall)
                    }
                } else if (records.isEmpty()) {
                    Text(
                        text = "No arrival/exit punches recorded yet for this employee.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    records.take(31).forEach { rec ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(rec.dateIst, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                                    Text(rec.status, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                }
                                Text(
                                    text = "Arrival: ${WbOfficeTimingEngine.formatTimeIst(rec.checkInTimestamp)} · Exit: ${WbOfficeTimingEngine.formatTimeIst(rec.checkOutTimestamp)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(
                                    text = "Distance: ${rec.checkInDistance?.let { String.format("%.1fm", it) } ?: "—"}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDownloadPdf, enabled = !isLoading) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Download PDF")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

private data class EmployeeRegistrationDraft(
    val fullName: String,
    val employeeCode: String,
    val department: String,
    val designation: String,
    val mobileNumber: String,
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
    var mobile by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("Mal@1234") }
    var showPassword by remember { mutableStateOf(false) }
    var requireChange by remember { mutableStateOf(true) }

    val canProceed = name.isNotBlank() && code.isNotBlank() && email.isNotBlank() && password.length >= 6

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Register Employee (Live Photo Required)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Step 1 of 2: Enter official details and a default password (staff can change it on their phone after login).",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full Name") }, singleLine = true)
                OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Employee Code") }, singleLine = true)
                OutlinedTextField(value = dept, onValueChange = { dept = it }, label = { Text("Department") }, singleLine = true)
                OutlinedTextField(value = desig, onValueChange = { desig = it }, label = { Text("Designation") }, singleLine = true)
                OutlinedTextField(
                    value = mobile,
                    onValueChange = { mobile = it.filter { ch -> ch.isDigit() || ch == '+' || ch == '-' || ch == ' ' }.take(20) },
                    label = { Text("Mobile No. (10-digit)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Official Email") }, singleLine = true)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Default Password (min 6 chars)") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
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
                            mobileNumber = mobile.trim(),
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
