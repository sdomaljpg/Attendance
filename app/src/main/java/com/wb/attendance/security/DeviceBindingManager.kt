package com.wb.attendance.security

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.util.UUID

/**
 * Generates and persists a strict, hardware-plus-installation device binding identifier:
 * SHA-256(Settings.Secure.ANDROID_ID + ":" + EncryptedSharedPreferences Installation UUID).
 */
class DeviceBindingManager(private val context: Context) {

    companion object {
        private const val PREFS_FILE = "wb_attendance_secure_device_prefs"
        private const val KEY_INSTALL_UUID = "install_uuid"
        private const val KEY_REMEMBER_ENABLED = "remember_me_enabled"
        private const val KEY_REMEMBER_EMAIL = "remember_me_email"
        private const val KEY_REMEMBER_PASSWORD = "remember_me_password"
        const val UNAUTHORIZED_DEVICE_MESSAGE =
            "Unauthorized Device: Account locked to another phone. Contact Executive Officer to reset."
    }

    private val encryptedPrefs by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        EncryptedSharedPreferences.create(
            context,
            PREFS_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    @SuppressLint("HardwareIds")
    fun getAndroidId(): String {
        return Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ) ?: "unknown_android_id"
    }

    fun getOrCreateInstallationUuid(): String {
        val existing = encryptedPrefs.getString(KEY_INSTALL_UUID, null)
        if (!existing.isNullOrBlank()) {
            return existing
        }
        val created = UUID.randomUUID().toString()
        encryptedPrefs.edit().putString(KEY_INSTALL_UUID, created).apply()
        return created
    }

    fun getDeviceFingerprint(): String {
        val raw = "${getAndroidId()}:${getOrCreateInstallationUuid()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun getDeviceModel(): String {
        val manufacturer = Build.MANUFACTURER.trim().replaceFirstChar { it.uppercase() }
        val model = Build.MODEL.trim()
        return if (model.startsWith(manufacturer, ignoreCase = true)) {
            model
        } else {
            "$manufacturer $model"
        }
    }

    fun verifyBoundDevice(boundDeviceId: String?): Boolean {
        if (boundDeviceId.isNullOrBlank()) return false
        return boundDeviceId == getDeviceFingerprint()
    }

    fun saveRememberedCredentials(email: String, password: String) {
        encryptedPrefs.edit()
            .putBoolean(KEY_REMEMBER_ENABLED, true)
            .putString(KEY_REMEMBER_EMAIL, email.trim())
            .putString(KEY_REMEMBER_PASSWORD, password)
            .apply()
    }

    fun clearRememberedCredentials() {
        encryptedPrefs.edit()
            .putBoolean(KEY_REMEMBER_ENABLED, false)
            .remove(KEY_REMEMBER_EMAIL)
            .remove(KEY_REMEMBER_PASSWORD)
            .apply()
    }

    fun loadRememberedCredentials(): Triple<Boolean, String, String> {
        val enabled = encryptedPrefs.getBoolean(KEY_REMEMBER_ENABLED, false)
        if (!enabled) return Triple(false, "", "")
        val savedEmail = encryptedPrefs.getString(KEY_REMEMBER_EMAIL, "") ?: ""
        val savedPassword = encryptedPrefs.getString(KEY_REMEMBER_PASSWORD, "") ?: ""
        return Triple(true, savedEmail, savedPassword)
    }
}
