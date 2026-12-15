package com.wb.attendance.domain

import com.google.firebase.Timestamp
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * West Bengal Government Office Timing Rules evaluated exclusively against
 * Firestore server timestamps converted to Asia/Kolkata (IST).
 *
 * Rules:
 * - Check-In <= 10:15 AM IST -> "Present (On-Time)"
 * - Check-In 10:16 AM - 11:00 AM IST -> "Late" (Every 3 Late marks -> 1 CL Deducted)
 * - Check-In > 11:00 AM IST -> Blocked punch, marked "Absent (Past 11:00 AM Cutoff)"
 * - Check-Out < 5:15 PM IST -> "Early Departure" (or "Absent - 1 CL Deducted" if Check-In was "Late")
 * - Check-Out >= 5:15 PM IST -> "Full Day Completed"
 */
object WbOfficeTimingEngine {

    val IST_ZONE: ZoneId = ZoneId.of("Asia/Kolkata")
    private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val MONTH_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM")
    private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("hh:mm a")

    const val ON_TIME_CUTOFF_MINUTES = 10 * 60 + 15 // 10:15 AM
    const val LATE_CUTOFF_MINUTES = 11 * 60          // 11:00 AM
    const val CHECKOUT_CUTOFF_MINUTES = 17 * 60 + 15 // 05:15 PM

    const val STATUS_ON_TIME = "Present (On-Time)"
    const val STATUS_LATE = "Late"
    const val STATUS_ABSENT_CUTOFF = "Absent (Past 11:00 AM Cutoff)"
    const val STATUS_EARLY_DEPARTURE = "Early Departure"
    const val STATUS_ABSENT_CL_DEDUCTED = "Absent - 1 CL Deducted"
    const val STATUS_FULL_DAY = "Full Day Completed"

    fun toIst(timestamp: Timestamp): ZonedDateTime =
        Instant.ofEpochSecond(timestamp.seconds, timestamp.nanoseconds.toLong()).atZone(IST_ZONE)

    fun dateKeyIst(timestamp: Timestamp): String = toIst(timestamp).format(DATE_FORMATTER)

    fun monthKeyIst(timestamp: Timestamp): String = toIst(timestamp).format(MONTH_FORMATTER)

    fun formatTimeIst(timestamp: Timestamp?): String =
        if (timestamp == null) "—" else toIst(timestamp).format(TIME_FORMATTER)

    fun minutesOfDayIst(timestamp: Timestamp): Int {
        val zdt = toIst(timestamp)
        return zdt.hour * 60 + zdt.minute
    }

    data class CheckInEvaluation(
        val status: String,
        val isPunchAllowed: Boolean,
        val incrementsMonthlyLate: Boolean
    )

    fun evaluateCheckIn(serverTimestamp: Timestamp): CheckInEvaluation {
        val mins = minutesOfDayIst(serverTimestamp)
        return when {
            mins <= ON_TIME_CUTOFF_MINUTES -> CheckInEvaluation(
                status = STATUS_ON_TIME,
                isPunchAllowed = true,
                incrementsMonthlyLate = false
            )
            mins <= LATE_CUTOFF_MINUTES -> CheckInEvaluation(
                status = STATUS_LATE,
                isPunchAllowed = true,
                incrementsMonthlyLate = true
            )
            else -> CheckInEvaluation(
                status = STATUS_ABSENT_CUTOFF,
                isPunchAllowed = false,
                incrementsMonthlyLate = false
            )
        }
    }

    fun evaluateCheckOut(serverTimestamp: Timestamp, checkInStatus: String): String {
        val mins = minutesOfDayIst(serverTimestamp)
        return if (mins < CHECKOUT_CUTOFF_MINUTES) {
            if (checkInStatus == STATUS_LATE) {
                STATUS_ABSENT_CL_DEDUCTED
            } else {
                STATUS_EARLY_DEPARTURE
            }
        } else {
            STATUS_FULL_DAY
        }
    }

    fun calculateClDeductions(monthlyLateCount: Int): Int = monthlyLateCount / 3
}
