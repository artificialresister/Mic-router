package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MicrophoneInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.model.AudioDiagnostics
import com.example.model.CommFallbackMode
import com.example.model.MicCategory
import com.example.model.MicDevice
import com.example.model.RouteSelfTestResult
import com.example.util.BatteryOptimizationHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RoutingResult(
    val success: Boolean,
    val message: String,
    val activeCommDeviceName: String? = null
)

class AudioRouteController(private val context: Context) {

    private val audioManager: AudioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _devices = MutableStateFlow<List<MicDevice>>(emptyList())
    val devices: StateFlow<List<MicDevice>> = _devices.asStateFlow()

    private val _activeCommDeviceName = MutableStateFlow<String?>(null)
    val activeCommDeviceName: StateFlow<String?> = _activeCommDeviceName.asStateFlow()

    private val _activeCommDeviceType = MutableStateFlow<Int?>(null)
    val activeCommDeviceType: StateFlow<Int?> = _activeCommDeviceType.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _eventLog = MutableStateFlow<List<String>>(emptyList())
    val eventLog: StateFlow<List<String>> = _eventLog.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var isRegistered = false
    private var listenerRefCount = 0

    @Volatile
    private var previousAudioMode: Int? = null

    @Volatile
    private var hasAppliedCommRoute = false

    @Volatile
    private var appAppliedMute = false

    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            refreshDevices()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            refreshDevices()
        }
    }

    private var commDeviceListener: Any? = null

    fun hasAppliedRoute(): Boolean = hasAppliedCommRoute

    internal fun activeListenerCountForTesting(): Int = listenerRefCount

    fun recordEvent(message: String) {
        val stamp = synchronized(timeFmt) { timeFmt.format(Date()) }
        val entry = "$stamp · $message"
        val updated = (listOf(entry) + _eventLog.value).take(MAX_EVENT_LOG)
        _eventLog.value = updated
    }

    fun startListening() {
        listenerRefCount++
        if (isRegistered) {
            refreshDevices()
            return
        }
        isRegistered = true
        audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val listener = AudioManager.OnCommunicationDeviceChangedListener { device ->
                _activeCommDeviceName.value = device?.let { friendlyNameForCommDevice(it) }
                _activeCommDeviceType.value = device?.type
            }
            commDeviceListener = listener
            runCatching {
                audioManager.addOnCommunicationDeviceChangedListener(
                    ContextCompat.getMainExecutor(context),
                    listener
                )
            }
        }
        refreshDevices()
    }

    fun stopListening() {
        listenerRefCount = (listenerRefCount - 1).coerceAtLeast(0)
        if (!isRegistered || listenerRefCount > 0) return
        isRegistered = false
        runCatching { audioManager.unregisterAudioDeviceCallback(deviceCallback) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (commDeviceListener as? AudioManager.OnCommunicationDeviceChangedListener)?.let {
                runCatching { audioManager.removeOnCommunicationDeviceChangedListener(it) }
            }
            commDeviceListener = null
        }
    }

    fun refreshDevices() {
        val rawInputs = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).toList()
        }.getOrDefault(emptyList())

        val commDevices = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { audioManager.availableCommunicationDevices }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val micDetailsByAddress: Map<String, MicrophoneInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                buildMap {
                    audioManager.microphones.forEach { mic ->
                        val key = "${mic.type}:${mic.address}"
                        if (mic.address.isNotBlank() && !containsKey(key)) {
                            put(key, mic)
                        }
                    }
                }
            }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }

        val filtered = rawInputs.filter { isSupportedInputType(it.type) }
        val builtInCounters = mutableMapOf<Int, Int>()

        val mapped = filtered.map { info ->
            val category = categorize(info.type)
            val detailKey = "${info.type}:${info.address}"
            val micInfo = micDetailsByAddress[detailKey]
            val locationLabel = extractLocationLabel(info, micInfo)
            val commAvailable = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                    when (category) {
                        MicCategory.BUILT_IN -> commDevices.any {
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE ||
                                it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                        }
                        MicCategory.WIRED_HEADSET -> commDevices.any {
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                        }
                        MicCategory.BLUETOOTH_SCO -> commDevices.any {
                            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                        }
                        MicCategory.BLE_HEADSET -> commDevices.any {
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                        }
                        MicCategory.USB -> commDevices.any {
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                                it.type == AudioDeviceInfo.TYPE_USB_DEVICE
                        }
                        MicCategory.OTHER -> false
                    }
                }
                else -> category == MicCategory.BUILT_IN ||
                    category == MicCategory.WIRED_HEADSET ||
                    category == MicCategory.BLUETOOTH_SCO
            }

            val index = builtInCounters.getOrDefault(info.type, 0)
            builtInCounters[info.type] = index + 1

            val stableAddress = info.address?.takeIf { it.isNotBlank() } ?: "idx_$index"
            val stableKey = "${info.type}:$stableAddress"

            MicDevice(
                key = stableKey,
                id = info.id,
                type = info.type,
                category = category,
                name = buildDisplayName(info, category, locationLabel, index),
                subtitle = buildSubtitle(info, category, micInfo),
                address = info.address.orEmpty(),
                locationLabel = locationLabel,
                sampleRatesHz = info.sampleRates.toList().sorted(),
                channelCounts = info.channelCounts.toList().sorted(),
                isCommunicationAvailable = commAvailable,
                deviceInfo = info
            )
        }.sortedWith(
            compareBy<MicDevice> {
                when (it.category) {
                    MicCategory.WIRED_HEADSET -> 0
                    MicCategory.BLE_HEADSET -> 1
                    MicCategory.BLUETOOTH_SCO -> 2
                    MicCategory.USB -> 3
                    MicCategory.BUILT_IN -> 4
                    MicCategory.OTHER -> 5
                }
            }.thenBy { it.name }
        )

        _devices.value = mapped

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val activeComm = runCatching { audioManager.communicationDevice }.getOrNull()
            _activeCommDeviceName.value = activeComm?.let { friendlyNameForCommDevice(it) }
            _activeCommDeviceType.value = activeComm?.type
        } else {
            @Suppress("DEPRECATION")
            val scoOn = audioManager.isBluetoothScoOn
            _activeCommDeviceName.value = if (scoOn) "Bluetooth Headset (SCO)" else "System Default"
            _activeCommDeviceType.value = if (scoOn) AudioDeviceInfo.TYPE_BLUETOOTH_SCO else null
        }

        _isMuted.value = runCatching { audioManager.isMicrophoneMute }.getOrDefault(false)
    }

    @SuppressLint("Deprecation")
    fun applyCommunicationRoute(
        device: MicDevice,
        enableSystemRoute: Boolean,
        fallbackMode: CommFallbackMode = CommFallbackMode.SPEAKER_FIRST,
        allowCellularOverride: Boolean = false
    ): RoutingResult {
        if (!enableSystemRoute) {
            clearCommunicationRoute()
            return RoutingResult(
                success = true,
                message = "Selected ${device.name} for in-app capture & tests."
            )
        }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            applyModernCommunicationDevice(device, fallbackMode, allowCellularOverride)
        } else {
            applyLegacyScoRoute(device, fallbackMode, allowCellularOverride)
        }
    }

    /**
     * Attempts setCommunicationDevice(target). Per official Android 14+ documentation,
     * if the first call returns false, calls clearCommunicationDevice() once and retries.
     */
    private fun setCommDeviceWithRecovery(target: AudioDeviceInfo): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val firstTry = runCatching { audioManager.setCommunicationDevice(target) }.getOrDefault(false)
        if (firstTry) return true

        recordEvent("setCommunicationDevice(${friendlyNameForCommDevice(target)}) declined — clearing & retrying")
        runCatching { audioManager.clearCommunicationDevice() }
        return runCatching { audioManager.setCommunicationDevice(target) }.getOrDefault(false)
    }

    private fun applyModernCommunicationDevice(
        device: MicDevice,
        fallbackMode: CommFallbackMode,
        allowCellularOverride: Boolean
    ): RoutingResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return RoutingResult(false, "Modern communication routing requires Android 12+.")
        }

        return runCatching {
            val currentMode = audioManager.mode

            // Never hold a stale global setCommunicationDevice() lease while idle (MODE_NORMAL).
            // On ColorOS / Android 12-16, a lingering third-party lease conflicts with Telecom
            // when a real call connects, causing brief ~0.3s audio bursts or dead uplink.
            if (currentMode == AudioManager.MODE_NORMAL || currentMode == AudioManager.MODE_RINGTONE) {
                if (hasAppliedCommRoute) {
                    runCatching { audioManager.clearCommunicationDevice() }
                    hasAppliedCommRoute = false
                    recordEvent("Released idle route lock (${friendlyModeName(currentMode)})")
                }
                return RoutingResult(
                    success = true,
                    message = "${device.name} armed — activates cleanly when a VoIP call or game starts."
                )
            }

            if (currentMode == AudioManager.MODE_IN_CALL && !allowCellularOverride) {
                recordEvent("Cellular call protected (Safe mode ON)")
                return RoutingResult(
                    success = false,
                    message = "Cellular call active — dialer owns routing (tap Speaker on call screen)."
                )
            }

            val available = audioManager.availableCommunicationDevices
            val targetComm = when (device.category) {
                MicCategory.BUILT_IN -> pickBuiltInCommDevice(available, fallbackMode)
                MicCategory.WIRED_HEADSET -> {
                    available.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }
                }
                MicCategory.BLUETOOTH_SCO -> {
                    available.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO &&
                            (device.address.isBlank() || it.address == device.address)
                    } ?: available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
                }
                MicCategory.BLE_HEADSET -> {
                    available.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET &&
                            (device.address.isBlank() || it.address == device.address)
                    } ?: available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }
                }
                MicCategory.USB -> {
                    available.firstOrNull {
                        it.type == device.type &&
                            (device.address.isBlank() || it.address == device.address)
                    } ?: available.firstOrNull { it.type == device.type }
                        ?: available.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                                it.type == AudioDeviceInfo.TYPE_USB_DEVICE
                        }
                }
                MicCategory.OTHER -> null
            }

            if (targetComm == null) {
                recordEvent("Target unavailable for ${device.name} in ${friendlyModeName(currentMode)}")
                return RoutingResult(
                    success = false,
                    message = "${device.name} is set for in-app capture (system call route unavailable)."
                )
            }

            val existing = audioManager.communicationDevice
            if (existing?.type == targetComm.type && existing.id == targetComm.id) {
                val label = friendlyNameForCommDevice(targetComm)
                _activeCommDeviceName.value = label
                _activeCommDeviceType.value = targetComm.type
                return RoutingResult(true, "Already routed to $label", label)
            }

            val ok = setCommDeviceWithRecovery(targetComm)
            if (ok) {
                hasAppliedCommRoute = true
                val readback = audioManager.communicationDevice
                val label = friendlyNameForCommDevice(readback ?: targetComm)
                _activeCommDeviceName.value = label
                _activeCommDeviceType.value = (readback ?: targetComm).type
                recordEvent("Routed → $label (${friendlyModeName(currentMode)})")
                RoutingResult(
                    success = true,
                    message = "Routed to ${device.name}",
                    activeCommDeviceName = label
                )
            } else {
                recordEvent("OS rejected ${friendlyNameForCommDevice(targetComm)} in ${friendlyModeName(currentMode)}")
                RoutingResult(
                    success = false,
                    message = "Android declined system switch; ${device.name} used for in-app capture."
                )
            }
        }.getOrElse { ex ->
            recordEvent("Route error: ${ex.javaClass.simpleName}")
            RoutingResult(
                success = false,
                message = "Could not lock system route (${ex.javaClass.simpleName})."
            )
        }
    }

    /**
     * Safely applies Phone Mic communication routing during an active session.
     * In cellular MODE_IN_CALL, this is a no-op unless allowCellularOverride is true so
     * Marshal's Mic never fights the dialer HAL and cuts off live call audio.
     */
    @SuppressLint("Deprecation")
    fun enforcePhoneMicDuringCall(
        fallbackMode: CommFallbackMode = CommFallbackMode.SPEAKER_FIRST,
        allowCellularOverride: Boolean = false
    ): Boolean {
        val mode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        if (mode == AudioManager.MODE_IN_CALL && !allowCellularOverride) {
            recordEvent("Blocked cellular override (Safe mode ON)")
            return false
        }
        val inCall = mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
        if (!inCall) return false

        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val available = audioManager.availableCommunicationDevices
                val target = pickBuiltInCommDevice(available, fallbackMode)
                if (target != null) {
                    val current = audioManager.communicationDevice
                    if (current?.type != target.type || current.id != target.id) {
                        val ok = setCommDeviceWithRecovery(target)
                        if (ok) {
                            hasAppliedCommRoute = true
                            val readback = audioManager.communicationDevice ?: target
                            val label = friendlyNameForCommDevice(readback)
                            _activeCommDeviceName.value = label
                            _activeCommDeviceType.value = readback.type
                            recordEvent("Enforced → $label (${friendlyModeName(mode)})")
                        } else {
                            recordEvent("Enforce declined for ${friendlyNameForCommDevice(target)}")
                        }
                        return@runCatching ok
                    }
                    true
                } else {
                    recordEvent("No built-in Phone Mic route exposed in ${friendlyModeName(mode)}")
                    false
                }
            } else {
                if (audioManager.isBluetoothScoOn) {
                    audioManager.isBluetoothScoOn = false
                    audioManager.stopBluetoothSco()
                }
                audioManager.isSpeakerphoneOn = fallbackMode == CommFallbackMode.SPEAKER_FIRST
                hasAppliedCommRoute = true
                val label = if (fallbackMode == CommFallbackMode.SPEAKER_FIRST) {
                    "Phone Mic (Speaker)"
                } else {
                    "Phone Mic (Earpiece)"
                }
                _activeCommDeviceName.value = label
                recordEvent("Legacy route → $label")
                true
            }
        }.getOrDefault(false)
    }

    /**
     * Runs a real hardware/OS self-test using AudioManager without disturbing an active
     * cellular call. Tells the user truthfully what their device exposes and whether
     * Type-C earphones carry an inline mic line.
     */
    fun runLiveRouteSelfTest(
        fallbackMode: CommFallbackMode,
        allowCellularOverride: Boolean
    ): RouteSelfTestResult {
        val mode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        val inputs = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).toList() }
            .getOrDefault(emptyList())
        val outputs = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }
            .getOrDefault(emptyList())
        val commDevices = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { audioManager.availableCommunicationDevices }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val currentComm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { audioManager.communicationDevice }.getOrNull()
        } else {
            null
        }

        val hasBuiltInSpeaker = commDevices.any { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        val hasBuiltInEarpiece = commDevices.any { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
        val hasExternalOut = outputs.any {
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
        val hasExternalMic = inputs.any {
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }

        val details = mutableListOf<String>()
        details += "Audio mode: ${friendlyModeName(mode)}"
        details += "Current route: ${currentComm?.let { friendlyNameForCommDevice(it) } ?: "System Default"}"
        details += "Built-in Speaker route: ${if (hasBuiltInSpeaker) "Exposed" else "Missing"}"
        details += "Built-in Earpiece route: ${if (hasBuiltInEarpiece) "Exposed" else "Missing"}"

        when {
            hasExternalOut && hasExternalMic ->
                details += "Earphones: Combined output + mic (OS couples both during calls)"
            hasExternalOut && !hasExternalMic ->
                details += "Earphones: Audio-only (Phone Mic works natively in ALL apps!)"
            else ->
                details += "Earphones: None connected right now"
        }

        var passed = hasBuiltInSpeaker || hasBuiltInEarpiece || Build.VERSION.SDK_INT < Build.VERSION_CODES.S
        val summary: String

        if (mode == AudioManager.MODE_IN_COMMUNICATION && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val target = pickBuiltInCommDevice(commDevices, fallbackMode)
            if (target != null) {
                val ok = setCommDeviceWithRecovery(target)
                val readback = runCatching { audioManager.communicationDevice }.getOrNull()
                val actualMatches = readback?.type == target.type
                if (ok) {
                    hasAppliedCommRoute = true
                    _activeCommDeviceName.value = friendlyNameForCommDevice(readback ?: target)
                    _activeCommDeviceType.value = (readback ?: target).type
                }
                passed = ok && actualMatches
                summary = when {
                    passed -> "Live VoIP/game test PASSED — routed to ${friendlyNameForCommDevice(target)}"
                    ok -> "OS accepted request, but current route stayed ${readback?.let { friendlyNameForCommDevice(it) } ?: "Default"}"
                    else -> "OS rejected Phone Mic switch during VoIP/game call"
                }
                details += "Live switch test: $summary"
            } else {
                passed = false
                summary = "No built-in Phone Mic route exposed in active VoIP/game session"
            }
        } else if (mode == AudioManager.MODE_IN_CALL) {
            summary = if (allowCellularOverride) {
                "Cellular call active (Experimental override ON — test via dialer Speaker if needed)"
            } else {
                "Cellular call active — Safe mode kept call audio stable (tap Speaker on dialer)"
            }
        } else {
            summary = if (passed) {
                "Ready for WhatsApp, BGMI & Free Fire (${fallbackMode.label})"
            } else {
                "No built-in call routes reported by Android while idle — test again during a WhatsApp call"
            }
        }

        recordEvent("Self-test: $summary")
        return RouteSelfTestResult(passed = passed, summary = summary, details = details)
    }

    private fun pickBuiltInCommDevice(
        available: List<AudioDeviceInfo>,
        fallbackMode: CommFallbackMode
    ): AudioDeviceInfo? {
        return when (fallbackMode) {
            CommFallbackMode.SPEAKER_FIRST -> {
                available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    ?: available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
            }
            CommFallbackMode.EARPIECE_FIRST -> {
                available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                    ?: available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            }
        }
    }

    fun isInActiveCall(): Boolean {
        val mode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
    }

    fun currentAudioMode(): Int = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)

    fun friendlyModeName(mode: Int): String = when (mode) {
        AudioManager.MODE_NORMAL -> "NORMAL (Idle)"
        AudioManager.MODE_RINGTONE -> "RINGTONE"
        AudioManager.MODE_IN_CALL -> "IN_CALL (Cellular)"
        AudioManager.MODE_IN_COMMUNICATION -> "IN_COMMUNICATION (VoIP/Game)"
        AudioManager.MODE_CALL_SCREENING -> "CALL_SCREENING"
        else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            mode == AudioManager.MODE_CALL_REDIRECT
        ) {
            "CALL_REDIRECT"
        } else {
            "MODE_$mode"
        }
    }

    fun buildDiagnostics(
        otherAppRecordingLabel: String = "Idle",
        isOtherAppRecordingExternal: Boolean = false,
        lastEnforcementStatus: String = "Idle"
    ): AudioDiagnostics {
        val mode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        val commDevices = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                audioManager.availableCommunicationDevices.map { friendlyNameForCommDevice(it) }.distinct()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val outputDevices = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .map { friendlyNameForOutputType(it.type) }
                .distinct()
        }.getOrDefault(emptyList())
        val inputDevices = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
                .filter { isSupportedInputType(it.type) }
                .map { friendlyNameForDeviceType(it.type) }
                .distinct()
        }.getOrDefault(emptyList())
        val activeComm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { audioManager.communicationDevice?.let { friendlyNameForCommDevice(it) } }.getOrNull()
                ?: "System Default"
        } else {
            @Suppress("DEPRECATION")
            if (audioManager.isBluetoothScoOn) "Bluetooth (SCO)" else "System Default"
        }
        val hasExternalMic = inputDevices.any { it != "Phone Mic" }
        val hasExternalOut = outputDevices.any {
            it.contains("Headset") || it.contains("Earphones") || it.contains("Bluetooth") ||
                it.contains("USB") || it.contains("Wired") || it.contains("LE Audio")
        }
        val voipSummary = when {
            hasExternalOut && !hasExternalMic -> "Audio-only earphones · Phone Mic forced natively"
            hasExternalOut && hasExternalMic -> "Headset has inline mic · VoIP/games use guarded route"
            else -> "No earphones connected · waiting in standby"
        }
        val deviceSummary = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}"
        return AudioDiagnostics(
            audioModeLabel = friendlyModeName(mode),
            activeCommRouteLabel = activeComm,
            availableCommDevices = commDevices,
            availableOutputDevices = outputDevices,
            inputDevices = inputDevices,
            otherAppRecordingLabel = otherAppRecordingLabel,
            isOtherAppRecordingExternal = isOtherAppRecordingExternal,
            lastEnforcementStatus = lastEnforcementStatus,
            voipSupportSummary = voipSummary,
            eventLog = _eventLog.value,
            deviceSummary = deviceSummary,
            isColorOsOrRealme = BatteryOptimizationHelper.isColorOsOrRealme()
        )
    }

    @Suppress("DEPRECATION")
    private fun applyLegacyScoRoute(
        device: MicDevice,
        fallbackMode: CommFallbackMode,
        allowCellularOverride: Boolean
    ): RoutingResult {
        return runCatching {
            val mode = audioManager.mode
            if (mode == AudioManager.MODE_IN_CALL && !allowCellularOverride) {
                return RoutingResult(false, "Cellular call active — dialer owns routing.")
            }
            if (mode == AudioManager.MODE_NORMAL || mode == AudioManager.MODE_RINGTONE) {
                return RoutingResult(true, "${device.name} armed for calls & VoIP.")
            }
            when (device.category) {
                MicCategory.BLUETOOTH_SCO -> {
                    if (previousAudioMode == null && audioManager.mode != AudioManager.MODE_IN_COMMUNICATION) {
                        previousAudioMode = audioManager.mode
                    }
                    audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                    audioManager.startBluetoothSco()
                    audioManager.isBluetoothScoOn = true
                    hasAppliedCommRoute = true
                    _activeCommDeviceName.value = device.name
                    recordEvent("Legacy BT SCO → ${device.name}")
                    RoutingResult(true, "Bluetooth SCO route requested for ${device.name}", device.name)
                }
                MicCategory.BUILT_IN -> {
                    if (audioManager.isBluetoothScoOn) {
                        audioManager.isBluetoothScoOn = false
                        audioManager.stopBluetoothSco()
                    }
                    val useSpeaker = fallbackMode == CommFallbackMode.SPEAKER_FIRST
                    audioManager.isSpeakerphoneOn = useSpeaker
                    hasAppliedCommRoute = true
                    val label = if (useSpeaker) "Phone Mic (Speaker)" else "Phone Mic (Earpiece)"
                    _activeCommDeviceName.value = label
                    recordEvent("Legacy route → $label")
                    RoutingResult(true, "Switched to $label", label)
                }
                else -> {
                    if (audioManager.isBluetoothScoOn) {
                        audioManager.isBluetoothScoOn = false
                        audioManager.stopBluetoothSco()
                    }
                    audioManager.isSpeakerphoneOn = false
                    _activeCommDeviceName.value = device.name
                    recordEvent("Legacy route → ${device.name}")
                    RoutingResult(true, "Routed to ${device.name}", device.name)
                }
            }
        }.getOrElse { ex ->
            recordEvent("Legacy route error: ${ex.javaClass.simpleName}")
            RoutingResult(false, "Legacy route failed (${ex.javaClass.simpleName}).")
        }
    }

    @Suppress("DEPRECATION")
    fun clearCommunicationRoute(resetMute: Boolean = true) {
        runCatching {
            if (hasAppliedCommRoute) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    audioManager.clearCommunicationDevice()
                } else {
                    if (audioManager.isBluetoothScoOn) {
                        audioManager.isBluetoothScoOn = false
                        audioManager.stopBluetoothSco()
                    }
                    audioManager.isSpeakerphoneOn = false
                }
                previousAudioMode?.let { mode ->
                    audioManager.mode = mode
                }
                previousAudioMode = null
                hasAppliedCommRoute = false
                recordEvent("Cleared communication route")
            }
            if (resetMute && appAppliedMute) {
                audioManager.isMicrophoneMute = false
                appAppliedMute = false
                _isMuted.value = false
            }
        }
        refreshDevices()
    }

    fun setMicrophoneMute(muted: Boolean): Boolean {
        val result = runCatching {
            audioManager.isMicrophoneMute = muted
            val actual = audioManager.isMicrophoneMute
            appAppliedMute = muted && actual
            _isMuted.value = actual
            if (actual != muted) {
                recordEvent("OS rejected mic ${if (muted) "mute" else "unmute"}")
            }
            actual == muted
        }.getOrElse { ex ->
            val actual = runCatching { audioManager.isMicrophoneMute }.getOrDefault(_isMuted.value)
            _isMuted.value = actual
            recordEvent("Mic mute error (${ex.javaClass.simpleName})")
            false
        }
        return result
    }

    fun isExternalInputType(type: Int): Boolean {
        if (type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
            type == AudioDeviceInfo.TYPE_LINE_DIGITAL ||
            type == AudioDeviceInfo.TYPE_AUX_LINE
        ) {
            return true
        }
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            type == AudioDeviceInfo.TYPE_BLE_HEADSET
    }

    fun friendlyNameForDeviceType(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Phone Mic"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Phone Earpiece Mic"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone Speaker Mic"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Earphones"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Headset"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Headset Mic"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB Microphone"
        AudioDeviceInfo.TYPE_LINE_ANALOG -> "Line-In (Analog)"
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Line-In (Digital)"
        AudioDeviceInfo.TYPE_AUX_LINE -> "Aux Input"
        else -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                type == AudioDeviceInfo.TYPE_BLE_HEADSET
            ) {
                "LE Audio Headset"
            } else {
                "Audio Input"
            }
        }
    }

    private fun friendlyNameForOutputType(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone Speaker"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headphones (no mic)"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Call Audio"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth Audio"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB-C Headset"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB Audio"
        else -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                type == AudioDeviceInfo.TYPE_BLE_HEADSET
            ) {
                "LE Audio Headset"
            } else {
                "Output"
            }
        }
    }

    private fun friendlyNameForCommDevice(info: AudioDeviceInfo): String {
        val product = info.productName?.toString()?.trim().orEmpty()
        val typeName = friendlyNameForDeviceType(info.type)
        return when (info.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone Mic (Speaker)"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Phone Mic (Earpiece)"
            else -> if (product.isNotBlank() && !isGenericProductName(product)) product else typeName
        }
    }

    private fun isSupportedInputType(type: Int): Boolean {
        if (type == AudioDeviceInfo.TYPE_BUILTIN_MIC ||
            type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
            type == AudioDeviceInfo.TYPE_LINE_DIGITAL ||
            type == AudioDeviceInfo.TYPE_AUX_LINE
        ) {
            return true
        }
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            type == AudioDeviceInfo.TYPE_BLE_HEADSET
    }

    private fun categorize(type: Int): MicCategory = when {
        type == AudioDeviceInfo.TYPE_BUILTIN_MIC -> MicCategory.BUILT_IN
        type == AudioDeviceInfo.TYPE_WIRED_HEADSET -> MicCategory.WIRED_HEADSET
        type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> MicCategory.BLUETOOTH_SCO
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            type == AudioDeviceInfo.TYPE_BLE_HEADSET -> MicCategory.BLE_HEADSET
        type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_DEVICE -> MicCategory.USB
        else -> MicCategory.OTHER
    }

    private fun extractLocationLabel(
        info: AudioDeviceInfo,
        micInfo: MicrophoneInfo?
    ): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && micInfo != null) {
            val loc = when (micInfo.location) {
                MicrophoneInfo.LOCATION_MAINBODY -> "Body"
                MicrophoneInfo.LOCATION_MAINBODY_MOVABLE -> "Movable"
                MicrophoneInfo.LOCATION_PERIPHERAL -> "External"
                else -> null
            }
            val addr = info.address?.lowercase().orEmpty()
            val pos = when {
                addr.contains("bottom") -> "Bottom"
                addr.contains("top") -> "Top"
                addr.contains("back") || addr.contains("rear") -> "Back"
                addr.contains("front") -> "Front"
                else -> null
            }
            return pos ?: loc
        }
        val addr = info.address?.lowercase().orEmpty()
        return when {
            addr.contains("bottom") -> "Bottom"
            addr.contains("top") -> "Top"
            addr.contains("back") || addr.contains("rear") -> "Back"
            addr.contains("front") -> "Front"
            else -> null
        }
    }

    private fun buildDisplayName(
        info: AudioDeviceInfo,
        category: MicCategory,
        locationLabel: String?,
        index: Int
    ): String {
        val product = info.productName?.toString()?.trim().orEmpty()
        return when (category) {
            MicCategory.BUILT_IN -> {
                when {
                    locationLabel != null && locationLabel != "Body" -> "Phone Mic ($locationLabel)"
                    index > 0 -> "Phone Mic ${index + 1}"
                    else -> "Phone Mic"
                }
            }
            MicCategory.WIRED_HEADSET -> {
                if (product.isNotBlank() && !isGenericProductName(product)) product
                else "Wired Earphones"
            }
            MicCategory.BLUETOOTH_SCO -> {
                if (product.isNotBlank() && !isGenericProductName(product)) product
                else "Bluetooth Headset"
            }
            MicCategory.BLE_HEADSET -> {
                if (product.isNotBlank() && !isGenericProductName(product)) product
                else "LE Audio Earphones"
            }
            MicCategory.USB -> {
                if (product.isNotBlank() && !isGenericProductName(product)) product
                else if (info.type == AudioDeviceInfo.TYPE_USB_HEADSET) "Type-C Earphones"
                else "USB Microphone"
            }
            MicCategory.OTHER -> {
                if (product.isNotBlank() && !isGenericProductName(product)) product
                else friendlyNameForDeviceType(info.type)
            }
        }
    }

    private fun buildSubtitle(
        info: AudioDeviceInfo,
        category: MicCategory,
        micInfo: MicrophoneInfo?
    ): String {
        val base = when (category) {
            MicCategory.BUILT_IN -> "Built-in phone microphone"
            MicCategory.WIRED_HEADSET -> "Wired / Type-C headset mic"
            MicCategory.BLUETOOTH_SCO -> "Bluetooth HFP hands-free mic"
            MicCategory.BLE_HEADSET -> "Bluetooth LE Audio headset"
            MicCategory.USB -> if (info.type == AudioDeviceInfo.TYPE_USB_HEADSET) {
                "Type-C digital headset mic"
            } else {
                "USB audio input device"
            }
            MicCategory.OTHER -> friendlyNameForDeviceType(info.type)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && micInfo != null) {
            val dir = when (micInfo.directionality) {
                MicrophoneInfo.DIRECTIONALITY_OMNI -> "Omni"
                MicrophoneInfo.DIRECTIONALITY_CARDIOID -> "Cardioid"
                MicrophoneInfo.DIRECTIONALITY_HYPER_CARDIOID -> "Hyper-cardioid"
                MicrophoneInfo.DIRECTIONALITY_SUPER_CARDIOID -> "Super-cardioid"
                MicrophoneInfo.DIRECTIONALITY_BI_DIRECTIONAL -> "Bi-directional"
                else -> null
            }
            if (dir != null) return "$base • $dir"
        }
        return base
    }

    private fun isGenericProductName(name: String): Boolean {
        val lower = name.lowercase()
        return lower == "unknown" ||
            lower == "generic" ||
            lower == "android" ||
            lower.startsWith("sdk_gphone")
    }

    companion object {
        private const val MAX_EVENT_LOG = 10

        @Volatile
        private var instance: AudioRouteController? = null

        fun getInstance(context: Context): AudioRouteController {
            return instance ?: synchronized(this) {
                instance ?: AudioRouteController(context.applicationContext).also { instance = it }
            }
        }

        internal fun resetInstanceForTesting() {
            synchronized(this) {
                instance = null
            }
        }
    }
}
