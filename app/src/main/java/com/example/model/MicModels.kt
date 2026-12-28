package com.example.model

import android.media.AudioDeviceInfo
import android.media.MediaRecorder

enum class RouteTab {
    ROUTE,
    TEST,
    SETTINGS
}

enum class MicCategory {
    BUILT_IN,
    WIRED_HEADSET,
    BLUETOOTH_SCO,
    BLE_HEADSET,
    USB,
    OTHER;

    val isExternal: Boolean
        get() = this != BUILT_IN && this != OTHER
}

enum class AutoSwitchPolicy(val storageKey: String) {
    PREFER_EXTERNAL("prefer_external"),
    FORCE_PHONE("force_phone"),
    MANUAL("manual");

    companion object {
        fun fromKey(key: String?): AutoSwitchPolicy =
            entries.firstOrNull { it.storageKey == key } ?: PREFER_EXTERNAL
    }
}

enum class AudioCaptureProfile(
    val storageKey: String,
    val label: String,
    val shortLabel: String,
    val description: String,
    val audioSource: Int
) {
    VOICE_COMMUNICATION(
        storageKey = "voice_comm",
        label = "Voice Communication",
        shortLabel = "VoIP",
        description = "Echo cancellation & noise suppression tuned for calls.",
        audioSource = MediaRecorder.AudioSource.VOICE_COMMUNICATION
    ),
    MIC(
        storageKey = "mic",
        label = "Standard Microphone",
        shortLabel = "Mic",
        description = "Balanced capture for voice notes and general recording.",
        audioSource = MediaRecorder.AudioSource.MIC
    ),
    CAMCORDER(
        storageKey = "camcorder",
        label = "Camcorder",
        shortLabel = "Video",
        description = "Same orientation mic used for video capture where available.",
        audioSource = MediaRecorder.AudioSource.CAMCORDER
    ),
    UNPROCESSED(
        storageKey = "unprocessed",
        label = "Raw / Unprocessed",
        shortLabel = "Raw",
        description = "Minimal processing for accurate A/B mic comparison tests.",
        audioSource = MediaRecorder.AudioSource.UNPROCESSED
    );

    companion object {
        fun fromKey(key: String?): AudioCaptureProfile =
            entries.firstOrNull { it.storageKey == key } ?: VOICE_COMMUNICATION
    }
}

enum class ThemePreference(val storageKey: String) {
    DARK("dark"),
    LIGHT("light"),
    SYSTEM("system");

    companion object {
        fun fromKey(key: String?): ThemePreference =
            entries.firstOrNull { it.storageKey == key } ?: DARK
    }
}

data class MicDevice(
    val key: String,
    val id: Int,
    val type: Int,
    val category: MicCategory,
    val name: String,
    val subtitle: String,
    val address: String,
    val locationLabel: String?,
    val sampleRatesHz: List<Int>,
    val channelCounts: List<Int>,
    val isCommunicationAvailable: Boolean,
    val deviceInfo: AudioDeviceInfo
) {
    val maxSampleRateLabel: String
        get() = sampleRatesHz.maxOrNull()?.let { rate ->
            if (rate % 1000 == 0) "${rate / 1000} kHz" else "${"%.1f".format(rate / 1000f)} kHz"
        } ?: "Auto"

    val channelsLabel: String
        get() = when (val max = channelCounts.maxOrNull()) {
            null -> "Mono"
            1 -> "Mono"
            2 -> "Stereo"
            else -> "$max ch"
        }
}

data class MeterSnapshot(
    val rmsDb: Float = -60f,
    val peakDb: Float = -60f,
    val peakHoldDb: Float = -60f,
    val normalizedLevel: Float = 0f,
    val waveform: List<Float> = List(44) { 0f },
    val isClipping: Boolean = false,
    val routedDeviceName: String? = null,
    val routedDeviceType: Int? = null,
    val activeSampleRateHz: Int = 44100
)

enum class EchoTestState {
    IDLE,
    RECORDING,
    PLAYING
}

data class EchoCaptureSummary(
    val id: Long,
    val micName: String,
    val category: MicCategory,
    val verifiedHardwareName: String,
    val durationSec: Float,
    val avgDb: Float,
    val peakDb: Float,
    val sampleRateHz: Int,
    val profileLabel: String,
    val timestampLabel: String
)

enum class CommFallbackMode(
    val storageKey: String,
    val label: String,
    val shortLabel: String
) {
    SPEAKER_FIRST("speaker_first", "Speaker First", "Speaker"),
    EARPIECE_FIRST("earpiece_first", "Earpiece First", "Earpiece");

    companion object {
        fun fromKey(key: String?): CommFallbackMode =
            entries.firstOrNull { it.storageKey == key } ?: SPEAKER_FIRST
    }
}

data class RouteSelfTestResult(
    val passed: Boolean,
    val summary: String,
    val details: List<String>
)

data class AudioDiagnostics(
    val audioModeLabel: String = "NORMAL",
    val activeCommRouteLabel: String = "System Default",
    val availableCommDevices: List<String> = emptyList(),
    val availableOutputDevices: List<String> = emptyList(),
    val inputDevices: List<String> = emptyList(),
    val otherAppRecordingLabel: String = "Idle",
    val isOtherAppRecordingExternal: Boolean = false,
    val lastEnforcementStatus: String = "Idle",
    val voipSupportSummary: String = "",
    val eventLog: List<String> = emptyList(),
    val deviceSummary: String = "",
    val isColorOsOrRealme: Boolean = false
)

data class MicUiState(
    val selectedTab: RouteTab = RouteTab.ROUTE,
    val devices: List<MicDevice> = emptyList(),
    val selectedDeviceKey: String? = null,
    val activeCommDeviceKey: String? = null,
    val activeCommDeviceName: String? = null,
    val isMonitoring: Boolean = false,
    val isMuted: Boolean = false,
    val isRouteKeeperRunning: Boolean = false,
    val meter: MeterSnapshot = MeterSnapshot(),
    val echoState: EchoTestState = EchoTestState.IDLE,
    val hasRecordedClip: Boolean = false,
    val echoProgress: Float = 0f,
    val echoDurationSec: Float = 0f,
    val echoHistory: List<EchoCaptureSummary> = emptyList(),
    val autoSwitchPolicy: AutoSwitchPolicy = AutoSwitchPolicy.FORCE_PHONE,
    val lockCommRoute: Boolean = true,
    val experimentalCellularOverride: Boolean = false,
    val commFallbackMode: CommFallbackMode = CommFallbackMode.SPEAKER_FIRST,
    val recordingAlertEnabled: Boolean = true,
    val audioProfile: AudioCaptureProfile = AudioCaptureProfile.VOICE_COMMUNICATION,
    val themePreference: ThemePreference = ThemePreference.DARK,
    val showHardwareSpecs: Boolean = true,
    val keepScreenOn: Boolean = false,
    val hasRecordPermission: Boolean = false,
    val hasBluetoothPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val hasPhoneStatePermission: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val isBatteryUnrestricted: Boolean = false,
    val batteryReminderDismissed: Boolean = false,
    val onlyWhenEarphonesConnected: Boolean = true,
    val diagnostics: AudioDiagnostics = AudioDiagnostics(),
    val selfTestResult: RouteSelfTestResult? = null,
    val statusBanner: String? = null,
    val errorMessage: String? = null
) {
    val selectedDevice: MicDevice?
        get() = devices.firstOrNull { it.key == selectedDeviceKey }
            ?: devices.firstOrNull { it.category == MicCategory.BUILT_IN }
            ?: devices.firstOrNull()

    val phoneMicDevice: MicDevice?
        get() = devices.firstOrNull { it.category == MicCategory.BUILT_IN }

    val externalMicDevices: List<MicDevice>
        get() = devices.filter { it.category.isExternal }

    val isUsingExternalMic: Boolean
        get() = selectedDevice?.category?.isExternal == true
}
