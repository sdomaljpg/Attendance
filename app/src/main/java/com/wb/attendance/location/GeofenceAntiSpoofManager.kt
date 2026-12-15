package com.wb.attendance.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.wb.attendance.data.model.GeofenceCheckResult
import com.wb.attendance.data.model.OfficeSettings
import kotlinx.coroutines.tasks.await
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * High-accuracy 30m GPS Geofence & Anti-Spoofing Guard.
 * Verifies:
 * 1. Device Location Services (GPS) are turned ON
 * 2. Device automatic network time (Settings.Global.AUTO_TIME == 1)
 * 3. No mock GPS provider (isFromMockProvider / isMock)
 * 4. Haversine distance from settings/office <= geofenceRadiusMetres (default 30m)
 */
class GeofenceAntiSpoofManager(private val context: Context) {

    private val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)

    fun isDeviceLocationEnabled(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm.isLocationEnabled
        } else {
            @Suppress("DEPRECATION")
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }

    fun isAutomaticNetworkTimeEnabled(): Boolean {
        return try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AUTO_TIME, 0) == 1
        } catch (_: Exception) {
            false
        }
    }

    fun isLocationMocked(location: Location): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            location.isMock
        } else {
            @Suppress("DEPRECATION")
            location.isFromMockProvider
        }
    }

    /**
     * Great-circle Haversine distance in metres between two WGS-84 coordinates.
     */
    fun calculateHaversineDistanceMetres(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val earthRadiusMetres = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadiusMetres * c
    }

    @SuppressLint("MissingPermission")
    suspend fun verifyGeofenceAndAntiSpoofing(office: OfficeSettings): GeofenceCheckResult {
        if (!isDeviceLocationEnabled()) {
            return GeofenceCheckResult(
                isAllowed = false,
                distanceMetres = Double.POSITIVE_INFINITY,
                latitude = 0.0,
                longitude = 0.0,
                accuracyMetres = 0f,
                isMockProvider = false,
                isAutoTimeEnabled = isAutomaticNetworkTimeEnabled(),
                isLocationServiceEnabled = false,
                blockReason = "Device Location (GPS) is turned OFF. Turn Location ON to stamp your Lat/Long coordinates."
            )
        }

        val autoTimeEnabled = isAutomaticNetworkTimeEnabled()
        if (!autoTimeEnabled) {
            return GeofenceCheckResult(
                isAllowed = false,
                distanceMetres = Double.POSITIVE_INFINITY,
                latitude = 0.0,
                longitude = 0.0,
                accuracyMetres = 0f,
                isMockProvider = false,
                isAutoTimeEnabled = false,
                isLocationServiceEnabled = true,
                blockReason = "Automatic network time is disabled. Enable 'Set time automatically' in Android Date & Time settings."
            )
        }

        val cts = CancellationTokenSource()
        val location: Location? = try {
            fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).await()
        } catch (e: Exception) {
            return GeofenceCheckResult(
                isAllowed = false,
                distanceMetres = Double.POSITIVE_INFINITY,
                latitude = 0.0,
                longitude = 0.0,
                accuracyMetres = 0f,
                isMockProvider = false,
                isAutoTimeEnabled = true,
                isLocationServiceEnabled = true,
                blockReason = "Unable to acquire high-accuracy GPS fix: ${e.localizedMessage ?: "Location unavailable"}"
            )
        }

        if (location == null || (location.latitude == 0.0 && location.longitude == 0.0)) {
            return GeofenceCheckResult(
                isAllowed = false,
                distanceMetres = Double.POSITIVE_INFINITY,
                latitude = 0.0,
                longitude = 0.0,
                accuracyMetres = 0f,
                isMockProvider = false,
                isAutoTimeEnabled = true,
                isLocationServiceEnabled = true,
                blockReason = "Live GPS coordinates unavailable. Ensure GPS is ON outdoors or near a window and retry."
            )
        }

        val isMock = isLocationMocked(location)
        val distanceMetres = calculateHaversineDistanceMetres(
            location.latitude,
            location.longitude,
            office.latitude,
            office.longitude
        )

        if (isMock) {
            return GeofenceCheckResult(
                isAllowed = false,
                distanceMetres = distanceMetres,
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMetres = location.accuracy,
                isMockProvider = true,
                isAutoTimeEnabled = true,
                blockReason = "Mock GPS / Fake Location provider detected. Attendance punch blocked."
            )
        }

        val maxRadius = office.radiusMetres
        if (distanceMetres > maxRadius) {
            return GeofenceCheckResult(
                isAllowed = false,
                distanceMetres = distanceMetres,
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMetres = location.accuracy,
                isMockProvider = false,
                isAutoTimeEnabled = true,
                blockReason = "Outside ${maxRadius.toInt()}m office geofence (${String.format("%.1f", distanceMetres)}m away). Move closer to ${office.officeName}."
            )
        }

        return GeofenceCheckResult(
            isAllowed = true,
            distanceMetres = distanceMetres,
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMetres = location.accuracy,
            isMockProvider = false,
            isAutoTimeEnabled = true,
            blockReason = null
        )
    }
}
