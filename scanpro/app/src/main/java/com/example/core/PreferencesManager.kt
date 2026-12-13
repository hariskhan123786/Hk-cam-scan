package com.example.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.MessageDigest

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "scanpro_settings")

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Obsidian Dark"),
    LIGHT("Paper Light")
}

data class UserPreferences(
    val onboardingCompleted: Boolean = false,
    val guestModeEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val appLockEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    val pinHash: String = "",
    val defaultFilter: String = "AUTO_ENHANCE",
    val scanQuality: String = "HIGH",
    val autoCaptureEnabled: Boolean = false
)

class PreferencesManager(private val context: Context) {
    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val GUEST_MODE_ENABLED = booleanPreferencesKey("guest_mode_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val DEFAULT_FILTER = stringPreferencesKey("default_filter")
        val SCAN_QUALITY = stringPreferencesKey("scan_quality")
        val AUTO_CAPTURE = booleanPreferencesKey("auto_capture")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        val modeName = prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name
        val mode = ThemeMode.entries.firstOrNull { it.name == modeName } ?: ThemeMode.DARK
        UserPreferences(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            guestModeEnabled = prefs[Keys.GUEST_MODE_ENABLED] ?: false,
            themeMode = mode,
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            pinHash = prefs[Keys.PIN_HASH] ?: "",
            defaultFilter = prefs[Keys.DEFAULT_FILTER] ?: "AUTO_ENHANCE",
            scanQuality = prefs[Keys.SCAN_QUALITY] ?: "HIGH",
            autoCaptureEnabled = prefs[Keys.AUTO_CAPTURE] ?: false
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setGuestMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.GUEST_MODE_ENABLED] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAppLock(enabled: Boolean, biometric: Boolean) {
        context.dataStore.edit {
            it[Keys.APP_LOCK_ENABLED] = enabled
            it[Keys.BIOMETRIC_ENABLED] = biometric
        }
    }

    suspend fun setPin(pin: String) {
        context.dataStore.edit {
            it[Keys.PIN_HASH] = if (pin.isBlank()) "" else hashPin(pin)
        }
    }

    suspend fun setDefaultFilter(filter: String) {
        context.dataStore.edit { it[Keys.DEFAULT_FILTER] = filter }
    }

    suspend fun setScanQuality(quality: String) {
        context.dataStore.edit { it[Keys.SCAN_QUALITY] = quality }
    }

    suspend fun setAutoCapture(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CAPTURE] = enabled }
    }

    fun verifyPin(pin: String, storedHash: String): Boolean {
        if (storedHash.isBlank()) return false
        return hashPin(pin) == storedHash
    }

    private fun hashPin(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("scanpro_salt:$pin".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
