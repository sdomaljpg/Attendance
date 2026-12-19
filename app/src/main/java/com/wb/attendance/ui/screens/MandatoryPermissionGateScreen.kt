package com.wb.attendance.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.wb.attendance.R
import com.wb.attendance.ui.components.MunicipalityWatermarkBackground

data class MandatoryPermissionStatus(
    val cameraGranted: Boolean,
    val fineLocationGranted: Boolean,
    val locationServiceEnabled: Boolean
) {
    val allSatisfied: Boolean
        get() = cameraGranted && fineLocationGranted && locationServiceEnabled
}

fun checkMandatoryPermissionStatus(context: Context): MandatoryPermissionStatus {
    val cameraGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    val fineLocationGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    val locationEnabled = if (lm == null) {
        false
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        lm.isLocationEnabled
    } else {
        @Suppress("DEPRECATION")
        lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    return MandatoryPermissionStatus(
        cameraGranted = cameraGranted,
        fineLocationGranted = fineLocationGranted,
        locationServiceEnabled = locationEnabled
    )
}

/**
 * Mandatory startup gate: blocks access to the entire app until BOTH Camera and
 * Precise Location permissions are granted AND device Location (GPS) is turned ON.
 */
@Composable
fun MandatoryPermissionGate(
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    var status by remember { mutableStateOf(checkMandatoryPermissionStatus(context)) }
    var hasPromptedOnce by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        status = checkMandatoryPermissionStatus(context)
    }

    fun requestMissingPermissions() {
        val missing = buildList {
            if (!status.cameraGranted) add(Manifest.permission.CAMERA)
            if (!status.fineLocationGranted) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            status = checkMandatoryPermissionStatus(context)
        }
    }

    // Automatically request Camera + Location immediately when app opens
    LaunchedEffect(Unit) {
        status = checkMandatoryPermissionStatus(context)
        if (!hasPromptedOnce && (!status.cameraGranted || !status.fineLocationGranted)) {
            hasPromptedOnce = true
            requestMissingPermissions()
        }
    }

    // Re-check whenever user returns from Settings or resumes the app
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = checkMandatoryPermissionStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (status.allSatisfied) {
        content()
        return
    }

    val permanentlyDeniedCamera = activity != null &&
        hasPromptedOnce &&
        !status.cameraGranted &&
        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)

    val permanentlyDeniedLocation = activity != null &&
        hasPromptedOnce &&
        !status.fineLocationGranted &&
        !ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            Manifest.permission.ACCESS_FINE_LOCATION
        )

    val needsSettings = permanentlyDeniedCamera || permanentlyDeniedLocation

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        MunicipalityWatermarkBackground(modifier = Modifier.padding(padding)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_mal_municipality_logo),
                contentDescription = "Mal Municipality Crest",
                modifier = Modifier.size(84.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Permissions Required to Open App",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Staff Attendance, Mal Municipality requires both Camera and Precise Location access (with device GPS turned ON) before opening.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(22.dp))

            PermissionStatusRow(
                icon = Icons.Default.CameraAlt,
                title = "Camera Permission",
                subtitle = if (status.cameraGranted) {
                    "Granted"
                } else {
                    "Required for live face enrollment & attendance verification"
                },
                granted = status.cameraGranted
            )
            Spacer(modifier = Modifier.height(10.dp))

            PermissionStatusRow(
                icon = Icons.Default.LocationOn,
                title = "Precise Location Permission",
                subtitle = if (status.fineLocationGranted) {
                    "Granted"
                } else {
                    "Required for 30m geofence check & Lat/Long stamping"
                },
                granted = status.fineLocationGranted
            )
            Spacer(modifier = Modifier.height(10.dp))

            PermissionStatusRow(
                icon = Icons.Default.LocationOn,
                title = "Device Location (GPS) Service",
                subtitle = if (status.locationServiceEnabled) {
                    "Turned ON"
                } else {
                    "Device Location is currently OFF — turn it ON to continue"
                },
                granted = status.locationServiceEnabled
            )

            Spacer(modifier = Modifier.height(24.dp))

            if (!status.cameraGranted || !status.fineLocationGranted) {
                Button(
                    onClick = {
                        if (needsSettings) {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            context.startActivity(intent)
                        } else {
                            hasPromptedOnce = true
                            requestMissingPermissions()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        if (needsSettings) "Open App Settings to Allow"
                        else "Grant Camera & Location"
                    )
                }

                if (needsSettings) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { requestMissingPermissions() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Try Permission Prompt Again")
                    }
                }
            } else if (!status.locationServiceEnabled) {
                Button(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text("Turn Location (GPS) ON")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = { status = checkMandatoryPermissionStatus(context) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Re-Check Permissions & Open App")
            }

            Spacer(modifier = Modifier.height(6.dp))

            TextButton(
                onClick = { activity?.finish() }
            ) {
                Text("Exit App")
            }
        }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean
) {
    val bgColor = if (granted) Color(0xFFDCFCE7) else MaterialTheme.colorScheme.surfaceVariant
    val stateColor = if (granted) Color(0xFF15803D) else MaterialTheme.colorScheme.error

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = bgColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = stateColor,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                contentDescription = if (granted) "Allowed" else "Missing",
                tint = stateColor,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
