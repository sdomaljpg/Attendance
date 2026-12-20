package com.wb.attendance.export

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.wb.attendance.data.model.AttendanceRecord
import com.wb.attendance.data.model.OfficeSettings
import com.wb.attendance.data.model.UserProfile
import com.wb.attendance.domain.WbOfficeTimingEngine
import com.wb.attendance.ui.screens.EmployeeMonthlySummary
import java.io.File
import java.io.FileOutputStream
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Generates an official A4 West Bengal Government Attendance & Trend Report PDF
 * using Android's built-in PdfDocument API (zero paid APIs or external dependencies).
 */
object PdfReportExporter {

    private const val PAGE_WIDTH = 595   // A4 width in PostScript points (72 dpi)
    private const val PAGE_HEIGHT = 842  // A4 height in PostScript points
    private const val MARGIN_X = 36f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2)

    fun exportOfficialMonthlyPdf(
        context: Context,
        title: String,
        startDateIst: String,
        endDateIst: String,
        office: OfficeSettings,
        summaries: List<EmployeeMonthlySummary>,
        records: List<AttendanceRecord>
    ) {
        val pdf = PdfDocument()
        val generatedAt = ZonedDateTime.now(WbOfficeTimingEngine.IST_ZONE)
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd hh:mm a 'IST'"))

        val headerBgPaint = Paint().apply { color = Color.rgb(15, 23, 42) }
        val borderPaint = Paint().apply {
            color = Color.rgb(203, 213, 225)
            strokeWidth = 1f
            style = Paint.Style.STROKE
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(226, 232, 240)
            textSize = 9.5f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = 8.5f
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(100, 116, 139)
            textSize = 7.5f
        }

        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = page.canvas

        fun drawHeaderAndMetadata(c: Canvas): Float {
            c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 78f, headerBgPaint)
            c.drawText("GOVERNMENT OF WEST BENGAL", MARGIN_X, 26f, titlePaint)
            c.drawText(
                "OFFICIAL MONTHLY ATTENDANCE & TREND REPORT REGISTER",
                MARGIN_X,
                43f,
                subtitlePaint
            )
            c.drawText(
                "${office.officeName}  |  Range: $startDateIst to $endDateIst  |  Generated: $generatedAt",
                MARGIN_X,
                60f,
                subtitlePaint
            )
            return 98f
        }

        fun drawFooter(c: Canvas, pageNum: Int) {
            c.drawLine(MARGIN_X, PAGE_HEIGHT - 48f, PAGE_WIDTH - MARGIN_X, PAGE_HEIGHT - 48f, borderPaint)
            c.drawText(
                "Certified Official Record  ·  Executive Officer Signature & Seal: ___________________________",
                MARGIN_X,
                PAGE_HEIGHT - 30f,
                mutedPaint
            )
            c.drawText("Page $pageNum", PAGE_WIDTH - MARGIN_X - 32f, PAGE_HEIGHT - 30f, mutedPaint)
        }

        var y = drawHeaderAndMetadata(canvas)

        // Summary KPI Block
        val totalOnTime = summaries.sumOf { it.onTimeDays }
        val totalLate = summaries.sumOf { it.lateArrivals }
        val totalEarly = summaries.sumOf { it.earlyDepartures }
        val totalCl = summaries.sumOf { it.clDeducted }
        val workingDays = records.map { it.dateIst }.distinct().size

        canvas.drawText("1. Executive Summary ($startDateIst to $endDateIst)", MARGIN_X, y, sectionPaint)
        y += 10f
        canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + 36f, borderPaint)
        canvas.drawText(
            "Working Days: $workingDays    |    On-Time Punches: $totalOnTime    |    Late Arrivals: $totalLate    |    Early Departures: $totalEarly    |    Total CL Deducted: $totalCl",
            MARGIN_X + 10f,
            y + 22f,
            boldBodyPaint
        )
        y += 54f

        // Staff Summary Table
        canvas.drawText("2. Officer-Wise Late Arrival & Casual Leave Ledger", MARGIN_X, y, sectionPaint)
        y += 14f

        val cols = floatArrayOf(MARGIN_X, 92f, 196f, 274f, 346f, 396f, 436f, 480f)
        fun drawSummaryHeader(curY: Float): Float {
            canvas.drawText("Code", cols[0], curY, boldBodyPaint)
            canvas.drawText("Officer Name", cols[1], curY, boldBodyPaint)
            canvas.drawText("Mobile No.", cols[2], curY, boldBodyPaint)
            canvas.drawText("Department", cols[3], curY, boldBodyPaint)
            canvas.drawText("On-Time", cols[4], curY, boldBodyPaint)
            canvas.drawText("Late", cols[5], curY, boldBodyPaint)
            canvas.drawText("Early", cols[6], curY, boldBodyPaint)
            canvas.drawText("CL Ded.", cols[7], curY, boldBodyPaint)
            canvas.drawLine(MARGIN_X, curY + 5f, PAGE_WIDTH - MARGIN_X, curY + 5f, borderPaint)
            return curY + 18f
        }

        y = drawSummaryHeader(y)

        for (item in summaries) {
            if (y > PAGE_HEIGHT - 80f) {
                drawFooter(canvas, pageNumber)
                pdf.finishPage(page)
                pageNumber += 1
                page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
                canvas = page.canvas
                y = drawHeaderAndMetadata(canvas)
                y = drawSummaryHeader(y)
            }
            canvas.drawText(item.employee.employeeCode.take(11), cols[0], y, bodyPaint)
            canvas.drawText(item.employee.fullName.take(20), cols[1], y, bodyPaint)
            canvas.drawText(item.employee.mobileNumber.ifBlank { "—" }.take(14), cols[2], y, bodyPaint)
            canvas.drawText(item.employee.department.take(13), cols[3], y, bodyPaint)
            canvas.drawText(item.onTimeDays.toString(), cols[4], y, bodyPaint)
            canvas.drawText(item.lateArrivals.toString(), cols[5], y, bodyPaint)
            canvas.drawText(item.earlyDepartures.toString(), cols[6], y, bodyPaint)
            canvas.drawText("${item.clDeducted} CL", cols[7], y, boldBodyPaint)
            y += 16f
        }

        // Daily Attendance Appendix
        y += 14f
        if (y > PAGE_HEIGHT - 120f) {
            drawFooter(canvas, pageNumber)
            pdf.finishPage(page)
            pageNumber += 1
            page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            canvas = page.canvas
            y = drawHeaderAndMetadata(canvas)
        }

        canvas.drawText("3. Daily Attendance Log Extract (IST Server Timestamps)", MARGIN_X, y, sectionPaint)
        y += 14f

        val logCols = floatArrayOf(MARGIN_X, 102f, 174f, 276f, 336f, 396f, 456f)
        fun drawLogHeader(curY: Float): Float {
            canvas.drawText("Date", logCols[0], curY, boldBodyPaint)
            canvas.drawText("Code", logCols[1], curY, boldBodyPaint)
            canvas.drawText("Officer", logCols[2], curY, boldBodyPaint)
            canvas.drawText("In (IST)", logCols[3], curY, boldBodyPaint)
            canvas.drawText("Out (IST)", logCols[4], curY, boldBodyPaint)
            canvas.drawText("Dist.", logCols[5], curY, boldBodyPaint)
            canvas.drawText("Status", logCols[6], curY, boldBodyPaint)
            canvas.drawLine(MARGIN_X, curY + 5f, PAGE_WIDTH - MARGIN_X, curY + 5f, borderPaint)
            return curY + 17f
        }

        y = drawLogHeader(y)

        records.sortedWith(compareBy({ it.dateIst }, { it.employeeCode })).forEach { rec ->
            if (y > PAGE_HEIGHT - 70f) {
                drawFooter(canvas, pageNumber)
                pdf.finishPage(page)
                pageNumber += 1
                page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
                canvas = page.canvas
                y = drawHeaderAndMetadata(canvas)
                y = drawLogHeader(y)
            }
            canvas.drawText(rec.dateIst, logCols[0], y, bodyPaint)
            canvas.drawText(rec.employeeCode.take(10), logCols[1], y, bodyPaint)
            canvas.drawText(rec.employeeName.take(17), logCols[2], y, bodyPaint)
            canvas.drawText(WbOfficeTimingEngine.formatTimeIst(rec.checkInTimestamp), logCols[3], y, bodyPaint)
            canvas.drawText(WbOfficeTimingEngine.formatTimeIst(rec.checkOutTimestamp), logCols[4], y, bodyPaint)
            canvas.drawText(
                rec.checkInDistance?.let { String.format("%.1fm", it) } ?: "—",
                logCols[5],
                y,
                bodyPaint
            )
            canvas.drawText(rec.status.take(22), logCols[6], y, bodyPaint)
            y += 14f
        }

        drawFooter(canvas, pageNumber)
        pdf.finishPage(page)

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val pdfFile = File(exportDir, "$title.pdf")
        FileOutputStream(pdfFile).use { out ->
            pdf.writeTo(out)
        }
        pdf.close()

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_SUBJECT, "Official WB Govt Attendance Report - $title")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Export Official Attendance PDF"))
    }

    /**
     * Generates a formatted A4 Employee Directory PDF for either ALL active employees
     * or ONLY face-enrolled employees, shared via FileProvider.
     */
    fun exportEmployeeDirectoryPdf(
        context: Context,
        title: String,
        enrolledOnly: Boolean,
        office: OfficeSettings,
        employees: List<UserProfile>
    ) {
        val pdf = PdfDocument()
        val generatedAt = ZonedDateTime.now(WbOfficeTimingEngine.IST_ZONE)
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd hh:mm a 'IST'"))

        val headerBgPaint = Paint().apply { color = Color.rgb(194, 65, 12) } // Mal Municipality saffron
        val borderPaint = Paint().apply {
            color = Color.rgb(253, 186, 116)
            strokeWidth = 1f
            style = Paint.Style.STROKE
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 247, 237)
            textSize = 9.5f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(124, 45, 18)
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(41, 37, 36)
            textSize = 7.2f
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(124, 45, 18)
            textSize = 7.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(120, 113, 108)
            textSize = 7.5f
        }

        val listTitle = if (enrolledOnly) {
            "ENROLLED EMPLOYEES DIRECTORY (FACE REGISTERED)"
        } else {
            "COMPLETE EMPLOYEE DIRECTORY REGISTER"
        }

        val sortedEmployees = employees.sortedWith(compareBy({ it.department }, { it.employeeCode }))

        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = page.canvas

        fun drawHeader(c: Canvas): Float {
            c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 78f, headerBgPaint)
            c.drawText("MAL MUNICIPALITY · STAFF ATTENDANCE", MARGIN_X, 26f, titlePaint)
            c.drawText(listTitle, MARGIN_X, 43f, subtitlePaint)
            c.drawText(
                "${office.officeName}  |  Total: ${sortedEmployees.size}  |  Generated: $generatedAt",
                MARGIN_X,
                60f,
                subtitlePaint
            )
            return 98f
        }

        fun drawFooter(c: Canvas, pageNum: Int) {
            c.drawLine(MARGIN_X, PAGE_HEIGHT - 48f, PAGE_WIDTH - MARGIN_X, PAGE_HEIGHT - 48f, borderPaint)
            c.drawText(
                "Certified Official Register  ·  Executive Officer Signature & Seal: ___________________________",
                MARGIN_X,
                PAGE_HEIGHT - 30f,
                mutedPaint
            )
            c.drawText("Page $pageNum", PAGE_WIDTH - MARGIN_X - 32f, PAGE_HEIGHT - 30f, mutedPaint)
        }

        val cols = floatArrayOf(MARGIN_X, 58f, 114f, 208f, 280f, 358f, 456f, 500f)
        fun drawTableHeader(c: Canvas, curY: Float): Float {
            c.drawText("Sl.", cols[0], curY, boldBodyPaint)
            c.drawText("Code", cols[1], curY, boldBodyPaint)
            c.drawText("Employee Name", cols[2], curY, boldBodyPaint)
            c.drawText("Mobile No.", cols[3], curY, boldBodyPaint)
            c.drawText("Department", cols[4], curY, boldBodyPaint)
            c.drawText("Official Email", cols[5], curY, boldBodyPaint)
            c.drawText("Face", cols[6], curY, boldBodyPaint)
            c.drawText("Device", cols[7], curY, boldBodyPaint)
            c.drawLine(MARGIN_X, curY + 5f, PAGE_WIDTH - MARGIN_X, curY + 5f, borderPaint)
            return curY + 18f
        }

        var y = drawHeader(canvas)
        val enrolledCount = sortedEmployees.count { it.isFaceEnrolled }
        val boundCount = sortedEmployees.count { it.isDeviceBound }

        canvas.drawText(
            if (enrolledOnly) "Enrolled Staff Summary" else "Employee Directory Summary",
            MARGIN_X,
            y,
            sectionPaint
        )
        y += 10f
        canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + 32f, borderPaint)
        canvas.drawText(
            "Total Listed: ${sortedEmployees.size}    |    Face Enrolled: $enrolledCount    |    Phone Bound: $boundCount",
            MARGIN_X + 10f,
            y + 20f,
            boldBodyPaint
        )
        y += 48f

        y = drawTableHeader(canvas, y)

        if (sortedEmployees.isEmpty()) {
            canvas.drawText(
                "No employees match this directory filter.",
                MARGIN_X,
                y,
                mutedPaint
            )
        } else {
            sortedEmployees.forEachIndexed { idx, emp ->
                if (y > PAGE_HEIGHT - 74f) {
                    drawFooter(canvas, pageNumber)
                    pdf.finishPage(page)
                    pageNumber += 1
                    page = pdf.startPage(
                        PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                    )
                    canvas = page.canvas
                    y = drawHeader(canvas)
                    y = drawTableHeader(canvas, y)
                }
                canvas.drawText((idx + 1).toString(), cols[0], y, bodyPaint)
                canvas.drawText(emp.employeeCode.take(10), cols[1], y, bodyPaint)
                canvas.drawText(emp.fullName.take(18), cols[2], y, bodyPaint)
                canvas.drawText(emp.mobileNumber.ifBlank { "—" }.take(14), cols[3], y, bodyPaint)
                canvas.drawText(emp.department.take(14), cols[4], y, bodyPaint)
                canvas.drawText(emp.email.take(20), cols[5], y, bodyPaint)
                canvas.drawText(if (emp.isFaceEnrolled) "Enrolled" else "Pending", cols[6], y, bodyPaint)
                canvas.drawText((emp.deviceModel ?: "Unbound").take(13), cols[7], y, bodyPaint)
                y += 16f
            }
        }

        drawFooter(canvas, pageNumber)
        pdf.finishPage(page)

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val pdfFile = File(exportDir, "$title.pdf")
        FileOutputStream(pdfFile).use { out ->
            pdf.writeTo(out)
        }
        pdf.close()

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_SUBJECT, "Mal Municipality Employee List - $title")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Download / Share Employee List PDF"))
    }

    /**
     * Generates a personal A4 Monthly Attendance Report PDF for a single signed-in employee,
     * displaying their Check-In / Check-Out times (IST), distances, late/CL summary, and statuses.
     */
    fun exportEmployeePersonalMonthlyPdf(
        context: Context,
        title: String,
        monthLabel: String,
        office: OfficeSettings,
        employee: UserProfile,
        records: List<AttendanceRecord>,
        reportHeading: String = "PERSONAL MONTHLY ATTENDANCE REPORT",
        footerLabel: String = "Employee Self-Service Attendance Copy  ·  Mal Municipality, Mal, Jalpaiguri"
    ) {
        val pdf = PdfDocument()
        val generatedAt = ZonedDateTime.now(WbOfficeTimingEngine.IST_ZONE)
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd hh:mm a 'IST'"))

        val headerBgPaint = Paint().apply { color = Color.rgb(194, 65, 12) } // Mal Municipality saffron
        val boxBgPaint = Paint().apply { color = Color.rgb(255, 247, 237) }
        val borderPaint = Paint().apply {
            color = Color.rgb(253, 186, 116)
            strokeWidth = 1f
            style = Paint.Style.STROKE
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 247, 237)
            textSize = 9.5f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(124, 45, 18)
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(41, 37, 36)
            textSize = 8.5f
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(124, 45, 18)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(120, 113, 108)
            textSize = 7.5f
        }

        val sorted = records.sortedByDescending { it.dateIst }
        val onTimeCount = sorted.count { it.checkInStatus == WbOfficeTimingEngine.STATUS_ON_TIME }
        val lateCount = sorted.count { it.checkInStatus == WbOfficeTimingEngine.STATUS_LATE }
        val earlyCount = sorted.count { it.earlyDeparture }

        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = page.canvas

        fun drawHeader(c: Canvas): Float {
            c.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 78f, headerBgPaint)
            c.drawText("MAL MUNICIPALITY · STAFF ATTENDANCE", MARGIN_X, 26f, titlePaint)
            c.drawText("$reportHeading ($monthLabel)", MARGIN_X, 43f, subtitlePaint)
            c.drawText("${office.officeName}  |  Generated: $generatedAt", MARGIN_X, 60f, subtitlePaint)
            return 98f
        }

        fun drawFooter(c: Canvas, pageNum: Int) {
            c.drawLine(MARGIN_X, PAGE_HEIGHT - 48f, PAGE_WIDTH - MARGIN_X, PAGE_HEIGHT - 48f, borderPaint)
            c.drawText(
                footerLabel,
                MARGIN_X,
                PAGE_HEIGHT - 30f,
                mutedPaint
            )
            c.drawText("Page $pageNum", PAGE_WIDTH - MARGIN_X - 32f, PAGE_HEIGHT - 30f, mutedPaint)
        }

        var y = drawHeader(canvas)

        // Employee Info Box
        canvas.drawText("Employee Details", MARGIN_X, y, sectionPaint)
        y += 8f
        canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + 62f, boxBgPaint)
        canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + 62f, borderPaint)
        canvas.drawText(
            "Name: ${employee.fullName}    |    Code: ${employee.employeeCode}    |    Mobile: ${employee.mobileNumber.ifBlank { "—" }}",
            MARGIN_X + 10f,
            y + 18f,
            boldBodyPaint
        )
        canvas.drawText(
            "Dept: ${employee.department}    |    Designation: ${employee.designation}",
            MARGIN_X + 10f,
            y + 34f,
            bodyPaint
        )
        canvas.drawText(
            "Email: ${employee.email}    |    Bound Phone: ${employee.deviceModel ?: "Pending"}",
            MARGIN_X + 10f,
            y + 50f,
            bodyPaint
        )
        y += 80f

        // Monthly Summary KPI Box
        canvas.drawText("Monthly Summary", MARGIN_X, y, sectionPaint)
        y += 8f
        canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + 32f, borderPaint)
        canvas.drawText(
            "Days Logged: ${sorted.size}    |    On-Time: $onTimeCount    |    Late: $lateCount    |    Early Dep.: $earlyCount    |    CL Deducted: ${employee.monthlyClDeducted}",
            MARGIN_X + 10f,
            y + 20f,
            boldBodyPaint
        )
        y += 50f

        canvas.drawText("Daily Check-In / Check-Out Log (IST)", MARGIN_X, y, sectionPaint)
        y += 14f

        val cols = floatArrayOf(MARGIN_X, 118f, 200f, 282f, 342f, 404f)
        fun drawTableHeader(c: Canvas, curY: Float): Float {
            c.drawText("Date (IST)", cols[0], curY, boldBodyPaint)
            c.drawText("Check-In", cols[1], curY, boldBodyPaint)
            c.drawText("Check-Out", cols[2], curY, boldBodyPaint)
            c.drawText("Distance", cols[3], curY, boldBodyPaint)
            c.drawText("Early?", cols[4], curY, boldBodyPaint)
            c.drawText("Status", cols[5], curY, boldBodyPaint)
            c.drawLine(MARGIN_X, curY + 5f, PAGE_WIDTH - MARGIN_X, curY + 5f, borderPaint)
            return curY + 18f
        }

        y = drawTableHeader(canvas, y)

        if (sorted.isEmpty()) {
            canvas.drawText("No attendance records found for this period.", MARGIN_X, y, mutedPaint)
        } else {
            for (rec in sorted) {
                if (y > PAGE_HEIGHT - 74f) {
                    drawFooter(canvas, pageNumber)
                    pdf.finishPage(page)
                    pageNumber += 1
                    page = pdf.startPage(
                        PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                    )
                    canvas = page.canvas
                    y = drawHeader(canvas)
                    y = drawTableHeader(canvas, y)
                }
                canvas.drawText(rec.dateIst, cols[0], y, bodyPaint)
                canvas.drawText(WbOfficeTimingEngine.formatTimeIst(rec.checkInTimestamp), cols[1], y, bodyPaint)
                canvas.drawText(WbOfficeTimingEngine.formatTimeIst(rec.checkOutTimestamp), cols[2], y, bodyPaint)
                canvas.drawText(
                    rec.checkInDistance?.let { String.format("%.1fm", it) } ?: "—",
                    cols[3],
                    y,
                    bodyPaint
                )
                canvas.drawText(if (rec.earlyDeparture) "Yes" else "No", cols[4], y, bodyPaint)
                canvas.drawText(rec.status.take(24), cols[5], y, bodyPaint)
                y += 16f
            }
        }

        drawFooter(canvas, pageNumber)
        pdf.finishPage(page)

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val pdfFile = File(exportDir, "$title.pdf")
        FileOutputStream(pdfFile).use { out ->
            pdf.writeTo(out)
        }
        pdf.close()

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_SUBJECT, "Monthly Attendance Report - ${employee.fullName} ($monthLabel)")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Download / Share My Monthly Report PDF"))
    }
}
