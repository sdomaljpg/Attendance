package com.wb.attendance

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.wb.attendance.data.model.UserProfile
import com.wb.attendance.data.model.UserRole
import com.wb.attendance.ui.screens.EmployeeDashboardScreen
import com.wb.attendance.ui.screens.ExecutiveDashboardScreen
import com.wb.attendance.ui.screens.LoginScreen
import com.wb.attendance.ui.theme.WBAttendanceTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as AttendanceApp

        setContent {
            WBAttendanceTheme {
                var authenticatedProfile by remember { mutableStateOf<UserProfile?>(null) }

                when (val profile = authenticatedProfile) {
                    null -> LoginScreen(
                        repository = app.repository,
                        deviceBindingManager = app.deviceBindingManager,
                        onAuthenticated = { authenticatedProfile = it }
                    )

                    else -> when (profile.userRole) {
                        UserRole.EXECUTIVE_OFFICER -> ExecutiveDashboardScreen(
                            executive = profile,
                            repository = app.repository,
                            onSignedOut = { authenticatedProfile = null }
                        )

                        UserRole.EMPLOYEE -> EmployeeDashboardScreen(
                            profile = profile,
                            repository = app.repository,
                            geofenceManager = app.geofenceManager,
                            onSignedOut = { authenticatedProfile = null }
                        )
                    }
                }
            }
        }
    }
}
