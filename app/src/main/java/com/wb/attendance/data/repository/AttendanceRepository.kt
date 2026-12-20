package com.wb.attendance.data.repository

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.wb.attendance.data.model.AttendanceRecord
import com.wb.attendance.data.model.GeofenceCheckResult
import com.wb.attendance.data.model.OfficeSettings
import com.wb.attendance.data.model.SecurityAuditLog
import com.wb.attendance.data.model.SecurityEventType
import com.wb.attendance.data.model.SecuritySeverity
import com.wb.attendance.data.model.UserProfile
import com.wb.attendance.data.model.UserRole
import com.wb.attendance.domain.WbOfficeTimingEngine
import com.wb.attendance.security.DeviceBindingManager
import kotlinx.coroutines.tasks.await
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

sealed class LoginOutcome {
    data class Success(val profile: UserProfile) : LoginOutcome()
    data class DeviceLockedOut(val message: String) : LoginOutcome()
    data class Error(val message: String) : LoginOutcome()
}

class AttendanceRepository(
    private val context: Context,
    private val auth: FirebaseAuth,
    private val db: FirebaseFirestore,
    private val deviceBindingManager: DeviceBindingManager
) {
    /**
     * Authenticates with Email/Password and enforces strict Device Binding on Employee accounts.
     * Matches firestore.rules: employee update allows ONLY ['boundDeviceId', 'deviceModel'] when null.
     */
    suspend fun loginAndVerifyDevice(email: String, password: String): LoginOutcome {
        return try {
            val authResult = auth.signInWithEmailAndPassword(email.trim(), password).await()
            val uid = authResult.user?.uid
                ?: return LoginOutcome.Error("Authentication succeeded without a valid user UID.")

            val userRef = db.collection("users").document(uid)
            val snap = userRef.get(Source.SERVER).await()
            if (!snap.exists()) {
                auth.signOut()
                return LoginOutcome.Error("User profile missing in Firestore. Contact Executive Officer.")
            }

            val profile = snap.toObject(UserProfile::class.java)
                ?: return LoginOutcome.Error("Invalid user profile structure.")

            if (profile.userRole == UserRole.EMPLOYEE) {
                val currentDeviceId = deviceBindingManager.getDeviceFingerprint()
                val currentModel = deviceBindingManager.getDeviceModel()

                if (profile.boundDeviceId.isNullOrBlank()) {
                    // First login ever (or after EO Reset Bound Device): lock account to this phone
                    userRef.update(
                        mapOf(
                            "boundDeviceId" to currentDeviceId,
                            "deviceModel" to currentModel
                        )
                    ).await()
                    val updated = userRef.get(Source.SERVER).await().toObject(UserProfile::class.java) ?: profile
                    return LoginOutcome.Success(updated)
                }

                if (!deviceBindingManager.verifyBoundDevice(profile.boundDeviceId)) {
                    logSecurityEvent(
                        eventType = SecurityEventType.UNAUTHORIZED_DEVICE,
                        severity = SecuritySeverity.CRITICAL,
                        targetProfile = profile,
                        details = "Blocked login from unbound phone $currentModel (device ${currentDeviceId.take(10)}...)"
                    )
                    auth.signOut()
                    return LoginOutcome.DeviceLockedOut(DeviceBindingManager.UNAUTHORIZED_DEVICE_MESSAGE)
                }
            }

            LoginOutcome.Success(profile)
        } catch (e: Exception) {
            LoginOutcome.Error(e.localizedMessage ?: "Login failed")
        }
    }

    fun signOut() {
        auth.signOut()
    }

    suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
        return try {
            auth.sendPasswordResetEmail(email.trim()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Allows a signed-in employee to replace their registration default password
     * from their own phone and clears mustChangePassword in Firestore.
     */
    suspend fun changeEmployeePassword(currentPassword: String, newPassword: String): Result<Unit> {
        return try {
            val user = auth.currentUser
                ?: return Result.failure(IllegalStateException("No signed-in user session."))
            val email = user.email
                ?: return Result.failure(IllegalStateException("Account email unavailable."))

            val credential = EmailAuthProvider.getCredential(email, currentPassword)
            user.reauthenticate(credential).await()
            user.updatePassword(newPassword).await()

            try {
                db.collection("users").document(user.uid).update(
                    mapOf(
                        "mustChangePassword" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (_: Exception) {
                // Auth password updated even if Firestore flag update failed
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Alias matching EmployeeDashboardScreen call site; re-authenticates and calls
     * Firebase Auth currentUser?.updatePassword(newPassword).
     */
    suspend fun changeOwnPassword(
        uid: String,
        currentPassword: String,
        newPassword: String
    ): Result<Unit> {
        val currentUser = auth.currentUser
            ?: return Result.failure(IllegalStateException("No signed-in user session."))
        if (currentUser.uid != uid) {
            return Result.failure(IllegalStateException("Session user mismatch. Please sign in again."))
        }
        return changeEmployeePassword(currentPassword = currentPassword, newPassword = newPassword)
    }

    /**
     * Re-verifies device binding before every Check-In / Check-Out attempt.
     */
    suspend fun assertBoundDeviceForAction(uid: String): UserProfile {
        val snap = db.collection("users").document(uid).get(Source.SERVER).await()
        val profile = snap.toObject(UserProfile::class.java)
            ?: throw IllegalStateException("User profile not found.")
        if (profile.userRole == UserRole.EMPLOYEE && !deviceBindingManager.verifyBoundDevice(profile.boundDeviceId)) {
            logSecurityEvent(
                eventType = SecurityEventType.UNAUTHORIZED_DEVICE,
                severity = SecuritySeverity.CRITICAL,
                targetProfile = profile,
                details = "Blocked attendance punch from mismatched phone ${deviceBindingManager.getDeviceModel()}"
            )
            auth.signOut()
            throw SecurityException(DeviceBindingManager.UNAUTHORIZED_DEVICE_MESSAGE)
        }
        return profile
    }

    suspend fun getOfficeSettings(): OfficeSettings {
        val snap = db.collection("settings").document("office").get(Source.SERVER).await()
        return snap.toObject(OfficeSettings::class.java) ?: OfficeSettings()
    }

    suspend fun updateOfficeSettings(
        executiveUid: String,
        officeName: String,
        latitude: Double,
        longitude: Double,
        radiusMetres: Double
    ) {
        db.collection("settings").document("office").set(
            mapOf(
                "officeName" to officeName.trim(),
                "latitude" to latitude,
                "longitude" to longitude,
                "radiusMetres" to radiusMetres,
                "updatedBy" to executiveUid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        logSecurityEvent(
            eventType = SecurityEventType.OFFICE_GEOFENCE_UPDATED,
            severity = SecuritySeverity.ADMIN,
            targetProfile = null,
            details = "Updated $officeName geofence to ${radiusMetres.toInt()}m @ $latitude, $longitude"
        )
    }

    /**
     * Registers a new employee using a secondary FirebaseApp so the Executive Officer stays signed in.
     */
    suspend fun registerEmployee(
        fullName: String,
        employeeCode: String,
        department: String,
        designation: String,
        email: String,
        initialPassword: String,
        faceVector: String,
        mustChangePassword: Boolean = true,
        role: UserRole = UserRole.EMPLOYEE,
        mobileNumber: String = ""
    ): String {
        val primaryApp = FirebaseApp.getInstance()
        val secondaryName = "EmployeeRegistrationApp"
        val secondaryApp = FirebaseApp.getApps(context).firstOrNull { it.name == secondaryName }
            ?: FirebaseApp.initializeApp(context, primaryApp.options, secondaryName)

        val secondaryAuth = FirebaseAuth.getInstance(secondaryApp)
        val created = secondaryAuth.createUserWithEmailAndPassword(email.trim(), initialPassword).await()
        val newUid = created.user?.uid ?: throw IllegalStateException("Failed to create employee UID")
        secondaryAuth.signOut()

        val profileMap = hashMapOf<String, Any?>(
            "uid" to newUid,
            "email" to email.trim(),
            "fullName" to fullName.trim(),
            "employeeCode" to employeeCode.trim(),
            "department" to department.trim(),
            "designation" to designation.trim(),
            "mobileNumber" to mobileNumber.trim().take(20),
            "role" to role.value,
            "boundDeviceId" to null,
            "deviceModel" to null,
            "faceVector" to faceVector.ifBlank { null },
            "monthlyLateCount" to 0,
            "monthlyClDeducted" to 0,
            "mustChangePassword" to mustChangePassword,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("users").document(newUid).set(profileMap).await()
        return newUid
    }

    /**
     * Allows an employee to self-register directly from the Android login screen.
     * Creates their Firebase Auth account, writes /users/{uid} with role='employee',
     * binds their current phone immediately, and logs an audit event.
     */
    suspend fun selfRegisterEmployee(
        fullName: String,
        employeeCode: String,
        department: String,
        designation: String,
        email: String,
        password: String,
        faceVector: String,
        mobileNumber: String = ""
    ): Result<UserProfile> {
        return try {
            val cleanEmail = email.trim()
            val cleanMobile = mobileNumber.trim().take(20)
            val created = auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val newUid = created.user?.uid
                ?: return Result.failure(IllegalStateException("Failed to create employee account."))

            val currentDeviceId = deviceBindingManager.getDeviceFingerprint()
            val currentModel = deviceBindingManager.getDeviceModel()
            val enrolledAtIst = ZonedDateTime.now(WbOfficeTimingEngine.IST_ZONE)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'IST'"))

            val profileMap = hashMapOf<String, Any?>(
                "uid" to newUid,
                "email" to cleanEmail,
                "fullName" to fullName.trim(),
                "employeeCode" to employeeCode.trim().uppercase(),
                "department" to department.trim().ifBlank { "General Administration" },
                "designation" to designation.trim().ifBlank { "Assistant" },
                "mobileNumber" to cleanMobile,
                "role" to UserRole.EMPLOYEE.value,
                "boundDeviceId" to currentDeviceId,
                "deviceModel" to currentModel,
                "faceVector" to faceVector.ifBlank { null },
                "faceEnrolledAtIst" to if (faceVector.isNotBlank()) enrolledAtIst else null,
                "monthlyLateCount" to 0,
                "monthlyClDeducted" to 0,
                "mustChangePassword" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            try {
                db.collection("users").document(newUid).set(profileMap).await()
            } catch (writeErr: Exception) {
                try {
                    created.user?.delete()?.await()
                } catch (_: Exception) {
                    auth.signOut()
                }
                return Result.failure(writeErr)
            }

            val savedProfile = UserProfile(
                uid = newUid,
                email = cleanEmail,
                fullName = fullName.trim(),
                employeeCode = employeeCode.trim().uppercase(),
                department = department.trim().ifBlank { "General Administration" },
                designation = designation.trim().ifBlank { "Assistant" },
                mobileNumber = cleanMobile,
                role = UserRole.EMPLOYEE.value,
                boundDeviceId = currentDeviceId,
                deviceModel = currentModel,
                faceVector = faceVector.ifBlank { null },
                monthlyLateCount = 0,
                monthlyClDeducted = 0,
                mustChangePassword = false
            )

            logSecurityEvent(
                eventType = SecurityEventType.EMPLOYEE_SELF_REGISTERED,
                severity = SecuritySeverity.ADMIN,
                targetProfile = savedProfile,
                details = "Employee self-registered on $currentModel with live face enrollment."
            )

            Result.success(savedProfile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun enrollEmployeeFaceVector(uid: String, vectorCsv: String) {
        db.collection("users").document(uid).update(
            mapOf(
                "faceVector" to vectorCsv,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun resetBoundDevice(targetEmployee: UserProfile) {
        db.collection("users").document(targetEmployee.uid).update(
            mapOf(
                "boundDeviceId" to null,
                "deviceModel" to null,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        logSecurityEvent(
            eventType = SecurityEventType.DEVICE_RESET,
            severity = SecuritySeverity.ADMIN,
            targetProfile = targetEmployee,
            details = "Executive Officer cleared bound device (${targetEmployee.deviceModel ?: "Unknown"})"
        )
    }

    suspend fun deleteEmployee(targetEmployee: UserProfile) {
        db.collection("users").document(targetEmployee.uid).delete().await()
        logSecurityEvent(
            eventType = SecurityEventType.STAFF_DELETED,
            severity = SecuritySeverity.ADMIN,
            targetProfile = targetEmployee,
            details = "Executive Officer deleted staff profile ${targetEmployee.fullName} (${targetEmployee.employeeCode})"
        )
    }

    suspend fun logSecurityEvent(
        eventType: SecurityEventType,
        severity: SecuritySeverity,
        targetProfile: UserProfile?,
        details: String
    ) {
        val actorUid = auth.currentUser?.uid ?: return
        val docRef = db.collection("audit_logs").document()
        try {
            docRef.set(
                mapOf(
                    "logId" to docRef.id,
                    "eventType" to eventType.name,
                    "severity" to severity.name,
                    "actorUid" to actorUid,
                    "targetUid" to (targetProfile?.uid ?: actorUid),
                    "targetName" to (targetProfile?.fullName ?: "System"),
                    "employeeCode" to (targetProfile?.employeeCode ?: ""),
                    "deviceId" to deviceBindingManager.getDeviceFingerprint(),
                    "deviceModel" to deviceBindingManager.getDeviceModel(),
                    "details" to details.take(500),
                    "timestamp" to FieldValue.serverTimestamp()
                )
            ).await()
        } catch (_: Exception) {
            // Non-blocking best-effort audit write
        }
    }

    fun observeSecurityAuditLogs(
        onUpdate: (List<SecurityAuditLog>) -> Unit,
        onError: (Throwable) -> Unit
    ): ListenerRegistration {
        return db.collection("audit_logs")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    onError(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toObject(SecurityAuditLog::class.java) }.orEmpty()
                onUpdate(list)
            }
    }

    /**
     * Submits Check-In using FieldValue.serverTimestamp() and re-reads from server
     * to evaluate West Bengal Govt IST timing against the authoritative server timestamp.
     */
    suspend fun submitCheckIn(
        uid: String,
        geofence: GeofenceCheckResult,
        faceMatchScore: Double
    ): String {
        if (!geofence.isLocationServiceEnabled || (geofence.latitude == 0.0 && geofence.longitude == 0.0)) {
            throw IllegalStateException("Device Location must be turned ON with valid Lat/Long coordinates.")
        }
        val profile = assertBoundDeviceForAction(uid)
        val nowIst = ZonedDateTime.now(WbOfficeTimingEngine.IST_ZONE)
        val dateIst = nowIst.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
        val recordId = "${dateIst}_${uid}"

        val nowMins = nowIst.hour * 60 + nowIst.minute
        if (nowMins > WbOfficeTimingEngine.LATE_CUTOFF_MINUTES) {
            throw IllegalStateException(WbOfficeTimingEngine.STATUS_ABSENT_CUTOFF)
        }

        val provisionalEval = WbOfficeTimingEngine.evaluateCheckIn(Timestamp.now())
        val recordRef = db.collection("attendance").document(recordId)
        val existing = recordRef.get(Source.SERVER).await()
        if (existing.exists()) {
            throw IllegalStateException("Today's attendance record ($dateIst) is already submitted.")
        }

        val payload = hashMapOf<String, Any?>(
            "recordId" to recordId,
            "uid" to uid,
            "employeeName" to profile.fullName,
            "employeeCode" to profile.employeeCode,
            "dateIst" to dateIst,
            "deviceId" to deviceBindingManager.getDeviceFingerprint(),
            "deviceModel" to deviceBindingManager.getDeviceModel(),
            "checkInTimestamp" to FieldValue.serverTimestamp(),
            "checkInDistance" to geofence.distanceMetres,
            "checkInLat" to geofence.latitude,
            "checkInLng" to geofence.longitude,
            "checkInAccuracyMetres" to geofence.accuracyMetres,
            "checkInStatus" to provisionalEval.status,
            "checkOutTimestamp" to null,
            "checkOutDistance" to null,
            "checkOutLat" to null,
            "checkOutLng" to null,
            "status" to provisionalEval.status,
            "earlyDeparture" to false,
            "faceMatchScore" to faceMatchScore
        )

        recordRef.set(payload).await()

        // Read back authoritative server timestamp to return exact IST classification
        val serverSnap = recordRef.get(Source.SERVER).await()
        val serverTs = serverSnap.getTimestamp("checkInTimestamp")
        return if (serverTs != null) {
            WbOfficeTimingEngine.evaluateCheckIn(serverTs).status
        } else {
            provisionalEval.status
        }
    }

    /**
     * Submits Check-Out updating ONLY the 7 fields permitted by firestore.rules:
     * ['checkOutTimestamp', 'checkOutDistance', 'checkOutLat', 'checkOutLng', 'status', 'earlyDeparture', 'deviceId']
     */
    suspend fun submitCheckOut(
        uid: String,
        geofence: GeofenceCheckResult
    ): String {
        if (!geofence.isLocationServiceEnabled || (geofence.latitude == 0.0 && geofence.longitude == 0.0)) {
            throw IllegalStateException("Device Location must be turned ON with valid Lat/Long coordinates.")
        }
        assertBoundDeviceForAction(uid)
        val nowIst = ZonedDateTime.now(WbOfficeTimingEngine.IST_ZONE)
        val dateIst = nowIst.format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
        val recordId = "${dateIst}_${uid}"

        val recordRef = db.collection("attendance").document(recordId)
        val snap = recordRef.get(Source.SERVER).await()
        if (!snap.exists()) {
            throw IllegalStateException("No Check-In record found for today ($dateIst).")
        }
        val record = snap.toObject(AttendanceRecord::class.java)
            ?: throw IllegalStateException("Invalid attendance record.")
        val checkInTs = record.checkInTimestamp
            ?: throw IllegalStateException("Cannot Check-Out without a valid Check-In timestamp.")
        if (record.checkOutTimestamp != null) {
            throw IllegalStateException("Check-Out has already been recorded for today.")
        }

        val serverCheckInStatus = WbOfficeTimingEngine.evaluateCheckIn(checkInTs).status
        val nowMins = nowIst.hour * 60 + nowIst.minute
        val isEarly = nowMins < WbOfficeTimingEngine.CHECKOUT_CUTOFF_MINUTES
        val finalStatus = WbOfficeTimingEngine.evaluateCheckOut(Timestamp.now(), serverCheckInStatus)

        recordRef.update(
            mapOf(
                "checkOutTimestamp" to FieldValue.serverTimestamp(),
                "checkOutDistance" to geofence.distanceMetres,
                "checkOutLat" to geofence.latitude,
                "checkOutLng" to geofence.longitude,
                "status" to finalStatus,
                "earlyDeparture" to isEarly,
                "deviceId" to deviceBindingManager.getDeviceFingerprint()
            )
        ).await()

        val serverSnap = recordRef.get(Source.SERVER).await()
        val outTs = serverSnap.getTimestamp("checkOutTimestamp")
        return if (outTs != null) {
            WbOfficeTimingEngine.evaluateCheckOut(outTs, serverCheckInStatus)
        } else {
            finalStatus
        }
    }

    fun observeEmployeeMonthlyAttendance(
        uid: String,
        onUpdate: (List<AttendanceRecord>) -> Unit,
        onError: (Throwable) -> Unit
    ): ListenerRegistration {
        return db.collection("attendance")
            .whereEqualTo("uid", uid)
            .orderBy("dateIst", Query.Direction.DESCENDING)
            .limit(31)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    onError(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toObject(AttendanceRecord::class.java) }.orEmpty()
                onUpdate(list)
            }
    }

    fun observeAllEmployees(
        onUpdate: (List<UserProfile>) -> Unit,
        onError: (Throwable) -> Unit
    ): ListenerRegistration {
        return db.collection("users")
            .whereEqualTo("role", UserRole.EMPLOYEE.value)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    onError(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toObject(UserProfile::class.java) }.orEmpty()
                onUpdate(list.sortedBy { it.employeeCode })
            }
    }

    fun observeAttendanceByDate(
        dateIst: String,
        onUpdate: (List<AttendanceRecord>) -> Unit,
        onError: (Throwable) -> Unit
    ): ListenerRegistration {
        return db.collection("attendance")
            .whereEqualTo("dateIst", dateIst)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    onError(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toObject(AttendanceRecord::class.java) }.orEmpty()
                onUpdate(list)
            }
    }

    suspend fun getMonthlyAttendance(monthPrefix: String): List<AttendanceRecord> {
        return getAttendanceByDateRange("$monthPrefix-01", "$monthPrefix-31")
    }

    suspend fun getAttendanceByDateRange(
        startDateIst: String,
        endDateIst: String
    ): List<AttendanceRecord> {
        val snap = db.collection("attendance")
            .whereGreaterThanOrEqualTo("dateIst", startDateIst)
            .whereLessThanOrEqualTo("dateIst", endDateIst)
            .get(Source.SERVER)
            .await()
        return snap.documents.mapNotNull { it.toObject(AttendanceRecord::class.java) }
    }

    /**
     * Fetches up to 90 recent attendance records for a single employee.
     * Sorts client-side by dateIst descending to avoid requiring a composite index.
     */
    suspend fun getEmployeeAttendanceHistory(uid: String): List<AttendanceRecord> {
        val snap = db.collection("attendance")
            .whereEqualTo("uid", uid)
            .limit(90)
            .get(Source.SERVER)
            .await()
        return snap.documents
            .mapNotNull { it.toObject(AttendanceRecord::class.java) }
            .sortedByDescending { it.dateIst }
    }

    /**
     * Fetches the latest published Android APK release metadata from app_releases.
     * Returns (versionName, downloadUrl) if available, or null if none published.
     */
    suspend fun getLatestAppReleaseUrl(): Pair<String, String>? {
        return try {
            val snap = db.collection("app_releases")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(1)
                .get(Source.SERVER)
                .await()
            val doc = snap.documents.firstOrNull() ?: return null
            val version = doc.getString("versionName")?.ifBlank { "latest" } ?: "latest"
            val url = doc.getString("downloadUrl")?.trim().orEmpty()
            if (url.startsWith("https://")) version to url else null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Checks whether the Administrator has locked app edits (settings/app_lock).
     * Defaults to true (locked) if the document is missing or cannot be read.
     */
    suspend fun isAppLocked(): Boolean {
        return try {
            val snap = db.collection("settings").document("app_lock").get(Source.SERVER).await()
            if (!snap.exists()) true else snap.getBoolean("isLocked") != false
        } catch (_: Exception) {
            true
        }
    }
}
