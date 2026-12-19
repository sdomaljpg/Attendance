package com.wb.attendance

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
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
import com.wb.attendance.ui.screens.MandatoryPermissionGate
import com.wb.attendance.ui.screens.SelfRegistrationScreen
import com.wb.attendance.ui.theme.WBAttendanceTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                Color.parseColor("#FFF7ED"),
                Color.parseColor("#FFF7ED")
            ),
            navigationBarStyle = SystemBarStyle.light(
                Color.parseColor("#FFF7ED"),
                Color.parseColor("#FFF7ED")
            )
        )

        val app = application as AttendanceApp

        setContent {
            WBAttendanceTheme {
                // Blocks opening LoginScreen or Dashboards until Camera & Location are granted + GPS ON
                MandatoryPermissionGate {
                    var authenticatedProfile by remember { mutableStateOf<UserProfile?>(null) }
                    var showSelfRegister by remember { mutableStateOf(false) }

                    when (val profile = authenticatedProfile) {
                        null -> if (showSelfRegister) {
                            SelfRegistrationScreen(
                                repository = app.repository,
                                deviceBindingManager = app.deviceBindingManager,
                                onRegistered = { newProfile, email, password ->
                                    app.deviceBindingManager.saveRememberedCredentials(email, password)
                                    showSelfRegister = false
                                    authenticatedProfile = newProfile
                                },
                                onBackToLogin = { showSelfRegister = false }
                            )
                        } else {
                            LoginScreen(
                                repository = app.repository,
                                deviceBindingManager = app.deviceBindingManager,
                                onAuthenticated = { authenticatedProfile = it },
                                onOpenRegister = { showSelfRegister = true }
                            )
                        }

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
}
