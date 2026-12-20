package com.wb.attendance.export

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.wb.attendance.data.model.AttendanceRecord
import com.wb.attendance.data.model.UserProfile
import com.wb.attendance.domain.WbOfficeTimingEngine
import java.io.File

object CsvExporter {

    fun exportAttendanceCsv(
        context: Context,
        title: String,
        employees: List<UserProfile>,
        records: List<AttendanceRecord>
    ) {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, "$title.csv")

        val employeeMap = employees.associateBy { it.uid }
        val sb = StringBuilder()
        sb.appendLine(
            "Date (IST),Employee Code,Employee Name,Department,Mobile No.,Check-In Time (IST),Check-Out Time (IST),Check-In Distance (m),Check-In Lat/Lng,Check-Out Distance (m),Check-Out Lat/Lng,Status,Early Departure,Bound Phone Model,Monthly Late Count,Monthly CL Deducted"
        )

        if (records.isNotEmpty()) {
            records.sortedWith(compareBy({ it.dateIst }, { it.employeeCode })).forEach { rec ->
                val emp = employeeMap[rec.uid]
                val checkInCoords = if (rec.checkInLat != null && rec.checkInLng != null) {
                    String.format("%.6f, %.6f", rec.checkInLat, rec.checkInLng)
                } else {
                    "—"
                }
                val checkOutCoords = if (rec.checkOutLat != null && rec.checkOutLng != null) {
                    String.format("%.6f, %.6f", rec.checkOutLat, rec.checkOutLng)
                } else {
                    "—"
                }
                sb.appendLine(
                    listOf(
                        rec.dateIst,
                        escapeCsv(rec.employeeCode),
                        escapeCsv(rec.employeeName),
                        escapeCsv(emp?.department ?: ""),
                        escapeCsv(emp?.mobileNumber?.ifBlank { "—" } ?: "—"),
                        escapeCsv(WbOfficeTimingEngine.formatTimeIst(rec.checkInTimestamp)),
                        escapeCsv(WbOfficeTimingEngine.formatTimeIst(rec.checkOutTimestamp)),
                        rec.checkInDistance?.let { String.format("%.1f", it) } ?: "—",
                        escapeCsv(checkInCoords),
                        rec.checkOutDistance?.let { String.format("%.1f", it) } ?: "—",
                        escapeCsv(checkOutCoords),
                        escapeCsv(rec.status),
                        rec.earlyDeparture.toString(),
                        escapeCsv(rec.deviceModel),
                        (emp?.monthlyLateCount ?: 0).toString(),
                        (emp?.monthlyClDeducted ?: 0).toString()
                    ).joinToString(",")
                )
            }
        }

        file.writeText(sb.toString(), Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_SUBJECT, "WB Govt Attendance Register - $title")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Export Attendance Register CSV"))
    }

    private fun escapeCsv(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
