package com.wb.attendance

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.wb.attendance.data.repository.AttendanceRepository
import com.wb.attendance.location.GeofenceAntiSpoofManager
import com.wb.attendance.security.DeviceBindingManager

class AttendanceApp : Application() {

    lateinit var deviceBindingManager: DeviceBindingManager
        private set

    lateinit var geofenceManager: GeofenceAntiSpoofManager
        private set

    lateinit var repository: AttendanceRepository
        private set

    override fun onCreate() {
        super.onCreate()
        FirebaseApp.initializeApp(this)
        deviceBindingManager = DeviceBindingManager(this)
        geofenceManager = GeofenceAntiSpoofManager(this)
        repository = AttendanceRepository(
            context = this,
            auth = FirebaseAuth.getInstance(),
            db = FirebaseFirestore.getInstance("ai-studio-wbattendanceshie-65a6b1af-fa40-4b43-a2ae-4cd32244d523"),
            deviceBindingManager = deviceBindingManager
        )
    }
}
