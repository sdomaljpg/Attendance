package com.wb.attendance.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wb.attendance.data.model.SecurityAuditLog
import com.wb.attendance.data.model.SecurityEventType
import com.wb.attendance.data.model.SecuritySeverity
import com.wb.attendance.data.repository.AttendanceRepository
import com.wb.attendance.domain.WbOfficeTimingEngine
import com.wb.attendance.ui.components.MunicipalityWatermarkBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityAuditLogScreen(
    repository: AttendanceRepository,
    onBack: () -> Unit
) {
    var logs by remember { mutableStateOf<List<SecurityAuditLog>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("ALL") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val sub = repository.observeSecurityAuditLogs(
            onUpdate = { logs = it },
            onError = { errorMessage = it.localizedMessage }
        )
        onDispose { sub.remove() }
    }

    val filteredLogs = remember(logs, searchQuery, selectedType) {
        logs.filter { log ->
            val matchesType = selectedType == "ALL" || log.eventType == selectedType
            val matchesSearch = searchQuery.isBlank() ||
                log.targetName.contains(searchQuery, ignoreCase = true) ||
                log.employeeCode.contains(searchQuery, ignoreCase = true) ||
                log.details.contains(searchQuery, ignoreCase = true) ||
                log.deviceModel.contains(searchQuery, ignoreCase = true)
            matchesType && matchesSearch
        }
    }

    val deviceResets = logs.count { it.eventType == SecurityEventType.DEVICE_RESET.name }
    val mockGpsBlocks = logs.count { it.eventType == SecurityEventType.MOCK_GPS_BLOCK.name }
    val faceFailures = logs.count { it.eventType == SecurityEventType.FACE_VERIFICATION_FAILED.name }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Security Audit Log") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AuditStatCard("Device Resets", deviceResets.toString(), Modifier.weight(1f))
                    AuditStatCard("Mock GPS", mockGpsBlocks.toString(), Modifier.weight(1f))
                    AuditStatCard("Face Fails", faceFailures.toString(), Modifier.weight(1f))
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search officer, phone, or event details") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedType == "ALL",
                            onClick = { selectedType = "ALL" },
                            label = { Text("All Events") }
                        )
                    }
                    items(SecurityEventType.entries) { eventType ->
                        FilterChip(
                            selected = selectedType == eventType.name,
                            onClick = { selectedType = eventType.name },
                            label = { Text(eventType.label) }
                        )
                    }
                }
            }

            if (errorMessage != null) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(errorMessage!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            items(filteredLogs, key = { it.logId.ifBlank { it.details + it.timestamp } }) { log ->
                val bgColor = when (log.severity) {
                    SecuritySeverity.CRITICAL.name -> Color(0xFFFEF2F2)
                    SecuritySeverity.WARNING.name -> Color(0xFFFFFBEB)
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
                val labelColor = when (log.severity) {
                    SecuritySeverity.CRITICAL.name -> Color(0xFFB91C1C)
                    SecuritySeverity.WARNING.name -> Color(0xFFB45309)
                    else -> MaterialTheme.colorScheme.primary
                }
                val eventLabel = SecurityEventType.entries
                    .firstOrNull { it.name == log.eventType }?.label ?: log.eventType

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = bgColor)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(eventLabel, fontWeight = FontWeight.Bold, color = labelColor)
                            Text(
                                text = log.timestamp?.let {
                                    "${WbOfficeTimingEngine.dateKeyIst(it)} ${WbOfficeTimingEngine.formatTimeIst(it)}"
                                } ?: "Pending",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${log.targetName} (${log.employeeCode.ifBlank { "Officer" }}) · ${log.deviceModel}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                        Text(log.details, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun AuditStatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
    }
}
