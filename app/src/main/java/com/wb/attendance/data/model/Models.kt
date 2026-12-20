package com.wb.attendance.data.model

import com.google.firebase.Timestamp

enum class UserRole(val value: String) {
    EMPLOYEE("employee"),
    EXECUTIVE_OFFICER("executive_officer");

    companion object {
        fun fromString(raw: String?): UserRole =
            if (raw == EXECUTIVE_OFFICER.value) EXECUTIVE_OFFICER else EMPLOYEE
    }
}

data class UserProfile(
    val uid: String = "",
    val email: String = "",
    val fullName: String = "",
    val employeeCode: String = "",
    val department: String = "",
    val designation: String = "",
    val mobileNumber: String = "",
    val role: String = UserRole.EMPLOYEE.value,
    val boundDeviceId: String? = null,
    val deviceModel: String? = null,
    val faceVector: String? = null,
    val monthlyLateCount: Int = 0,
    val monthlyClDeducted: Int = 0,
    val mustChangePassword: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val userRole: UserRole get() = UserRole.fromString(role)
    val isFaceEnrolled: Boolean get() = !faceVector.isNullOrBlank()
    val isDeviceBound: Boolean get() = !boundDeviceId.isNullOrBlank()
}

data class OfficeSettings(
    val officeName: String = "Office of the Mal Municipality, Mal, Jalpaiguri",
    val latitude: Double = 26.8726103,
    val longitude: Double = 88.7481656,
    val radiusMetres: Double = 30.0,
    val updatedBy: String = "",
    val updatedAt: Timestamp? = null
)

data class AttendanceRecord(
    val recordId: String = "",
    val uid: String = "",
    val employeeName: String = "",
    val employeeCode: String = "",
    val dateIst: String = "",
    val deviceId: String = "",
    val deviceModel: String = "",
    val checkInTimestamp: Timestamp? = null,
    val checkInDistance: Double? = null,
    val checkInLat: Double? = null,
    val checkInLng: Double? = null,
    val checkInAccuracyMetres: Float? = null,
    val checkInStatus: String = "",
    val checkOutTimestamp: Timestamp? = null,
    val checkOutDistance: Double? = null,
    val checkOutLat: Double? = null,
    val checkOutLng: Double? = null,
    val status: String = "",
    val earlyDeparture: Boolean = false,
    val faceMatchScore: Double = 0.0
)

data class GeofenceCheckResult(
    val isAllowed: Boolean,
    val distanceMetres: Double,
    val latitude: Double,
    val longitude: Double,
    val accuracyMetres: Float,
    val isMockProvider: Boolean,
    val isAutoTimeEnabled: Boolean,
    val isLocationServiceEnabled: Boolean = true,
    val blockReason: String? = null
)

enum class LivenessStep {
    CENTER_FACE,
    BLINK_EYES,
    TURN_HEAD,
    VERIFIED
}

data class LivenessFeedback(
    val step: LivenessStep,
    val message: String,
    val matchScore: Double? = null,
    val extractedVector: String? = null,
    val isMatched: Boolean = false,
    val faceDetected: Boolean = false,
    val leftEyeOpenProb: Float? = null,
    val rightEyeOpenProb: Float? = null,
    val blinkDetected: Boolean = false,
    val canManualCapture: Boolean = false
)

enum class SecurityEventType(val label: String) {
    DEVICE_RESET("Bound Device Reset"),
    STAFF_DELETED("Staff Member Deleted"),
    EMPLOYEE_SELF_REGISTERED("Employee Self-Registered"),
    EXECUTIVE_OFFICER_CREATED("Executive Officer Created"),
    EXECUTIVE_OFFICER_REVOKED("Executive Officer Revoked"),
    APK_RELEASE_PUBLISHED("Mobile App APK Published"),
    UNAUTHORIZED_DEVICE("Unauthorized Device"),
    MOCK_GPS_BLOCK("Mock GPS Blocked"),
    AUTO_TIME_DISABLED("Auto Time Disabled"),
    GEOFENCE_BREACH("Geofence Breach"),
    FACE_VERIFICATION_FAILED("Face Verification Failure"),
    OFFICE_GEOFENCE_UPDATED("Office Geofence Updated")
}

enum class SecuritySeverity {
    CRITICAL,
    WARNING,
    ADMIN
}

data class SecurityAuditLog(
    val logId: String = "",
    val eventType: String = SecurityEventType.MOCK_GPS_BLOCK.name,
    val severity: String = SecuritySeverity.WARNING.name,
    val actorUid: String = "",
    val targetUid: String = "",
    val targetName: String = "",
    val employeeCode: String = "",
    val deviceId: String = "",
    val deviceModel: String = "",
    val details: String = "",
    val timestamp: Timestamp? = null
)
