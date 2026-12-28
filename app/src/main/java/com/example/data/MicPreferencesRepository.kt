package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AudioCaptureProfile
import com.example.model.AutoSwitchPolicy
import com.example.model.CommFallbackMode
import com.example.model.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.micPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mic_switch_prefs"
)

data class StoredPreferences(
    val preferredDeviceKey: String? = null,
    val lastExternalDeviceKey: String? = null,
    val autoSwitchPolicy: AutoSwitchPolicy = AutoSwitchPolicy.FORCE_PHONE,
    val lockCommRoute: Boolean = true,
    val experimentalCellularOverride: Boolean = false,
    val commFallbackMode: CommFallbackMode = CommFallbackMode.SPEAKER_FIRST,
    val recordingAlertEnabled: Boolean = true,
    val audioProfile: AudioCaptureProfile = AudioCaptureProfile.VOICE_COMMUNICATION,
    val themePreference: ThemePreference = ThemePreference.DARK,
    val showHardwareSpecs: Boolean = true,
    val keepScreenOn: Boolean = false,
    val batteryReminderDismissed: Boolean = false,
    val onlyWhenEarphonesConnected: Boolean = true
)

class MicPreferencesRepository(private val context: Context) {

    private object Keys {
        val PREFERRED_DEVICE_KEY = stringPreferencesKey("preferred_device_key")
        val LAST_EXTERNAL_DEVICE_KEY = stringPreferencesKey("last_external_device_key")
        val AUTO_SWITCH_POLICY = stringPreferencesKey("auto_switch_policy")
        val LOCK_COMM_ROUTE = booleanPreferencesKey("lock_comm_route")
        val EXPERIMENTAL_CELLULAR_OVERRIDE = booleanPreferencesKey("experimental_cellular_override")
        val COMM_FALLBACK_MODE = stringPreferencesKey("comm_fallback_mode")
        val RECORDING_ALERT_ENABLED = booleanPreferencesKey("recording_alert_enabled")
        val AUDIO_PROFILE = stringPreferencesKey("audio_profile")
        val THEME_PREFERENCE = stringPreferencesKey("theme_preference")
        val SHOW_HARDWARE_SPECS = booleanPreferencesKey("show_hardware_specs")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val BATTERY_REMINDER_DISMISSED = booleanPreferencesKey("battery_reminder_dismissed")
        val ONLY_WHEN_EARPHONES = booleanPreferencesKey("only_when_earphones_connected")
    }

    val preferences: Flow<StoredPreferences> = context.micPrefsDataStore.data.map { prefs ->
        StoredPreferences(
            preferredDeviceKey = prefs[Keys.PREFERRED_DEVICE_KEY],
            lastExternalDeviceKey = prefs[Keys.LAST_EXTERNAL_DEVICE_KEY],
            autoSwitchPolicy = prefs[Keys.AUTO_SWITCH_POLICY]?.let { AutoSwitchPolicy.fromKey(it) }
                ?: AutoSwitchPolicy.FORCE_PHONE,
            lockCommRoute = prefs[Keys.LOCK_COMM_ROUTE] ?: true,
            experimentalCellularOverride = prefs[Keys.EXPERIMENTAL_CELLULAR_OVERRIDE] ?: false,
            commFallbackMode = CommFallbackMode.fromKey(prefs[Keys.COMM_FALLBACK_MODE]),
            recordingAlertEnabled = prefs[Keys.RECORDING_ALERT_ENABLED] ?: true,
            audioProfile = AudioCaptureProfile.fromKey(prefs[Keys.AUDIO_PROFILE]),
            themePreference = ThemePreference.fromKey(prefs[Keys.THEME_PREFERENCE]),
            showHardwareSpecs = prefs[Keys.SHOW_HARDWARE_SPECS] ?: true,
            keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: false,
            batteryReminderDismissed = prefs[Keys.BATTERY_REMINDER_DISMISSED] ?: false,
            onlyWhenEarphonesConnected = prefs[Keys.ONLY_WHEN_EARPHONES] ?: true
        )
    }

    suspend fun setPreferredDeviceKey(key: String?) {
        context.micPrefsDataStore.edit { prefs ->
            if (key == null) prefs.remove(Keys.PREFERRED_DEVICE_KEY)
            else prefs[Keys.PREFERRED_DEVICE_KEY] = key
        }
    }

    suspend fun setLastExternalDeviceKey(key: String?) {
        context.micPrefsDataStore.edit { prefs ->
            if (key == null) prefs.remove(Keys.LAST_EXTERNAL_DEVICE_KEY)
            else prefs[Keys.LAST_EXTERNAL_DEVICE_KEY] = key
        }
    }

    suspend fun setAutoSwitchPolicy(policy: AutoSwitchPolicy) {
        context.micPrefsDataStore.edit { it[Keys.AUTO_SWITCH_POLICY] = policy.storageKey }
    }

    suspend fun setLockCommRoute(enabled: Boolean) {
        context.micPrefsDataStore.edit { it[Keys.LOCK_COMM_ROUTE] = enabled }
    }

    suspend fun setExperimentalCellularOverride(enabled: Boolean) {
        context.micPrefsDataStore.edit { it[Keys.EXPERIMENTAL_CELLULAR_OVERRIDE] = enabled }
    }

    suspend fun setCommFallbackMode(mode: CommFallbackMode) {
        context.micPrefsDataStore.edit { it[Keys.COMM_FALLBACK_MODE] = mode.storageKey }
    }

    suspend fun setRecordingAlertEnabled(enabled: Boolean) {
        context.micPrefsDataStore.edit { it[Keys.RECORDING_ALERT_ENABLED] = enabled }
    }

    suspend fun setAudioProfile(profile: AudioCaptureProfile) {
        context.micPrefsDataStore.edit { it[Keys.AUDIO_PROFILE] = profile.storageKey }
    }

    suspend fun setThemePreference(theme: ThemePreference) {
        context.micPrefsDataStore.edit { it[Keys.THEME_PREFERENCE] = theme.storageKey }
    }

    suspend fun setShowHardwareSpecs(show: Boolean) {
        context.micPrefsDataStore.edit { it[Keys.SHOW_HARDWARE_SPECS] = show }
    }

    suspend fun setKeepScreenOn(keep: Boolean) {
        context.micPrefsDataStore.edit { it[Keys.KEEP_SCREEN_ON] = keep }
    }

    suspend fun setBatteryReminderDismissed(dismissed: Boolean) {
        context.micPrefsDataStore.edit { it[Keys.BATTERY_REMINDER_DISMISSED] = dismissed }
    }

    suspend fun setOnlyWhenEarphonesConnected(enabled: Boolean) {
        context.micPrefsDataStore.edit { it[Keys.ONLY_WHEN_EARPHONES] = enabled }
    }
}
