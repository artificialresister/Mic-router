package com.example.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioMonitorEngine
import com.example.audio.AudioRouteController
import com.example.audio.RoutingResult
import com.example.data.MicPreferencesRepository
import com.example.model.AudioCaptureProfile
import com.example.model.AutoSwitchPolicy
import com.example.model.CommFallbackMode
import com.example.model.EchoTestState
import com.example.model.MicCategory
import com.example.model.MicDevice
import com.example.model.MicUiState
import com.example.model.RouteTab
import com.example.model.ThemePreference
import com.example.service.MicQuickTileService
import com.example.service.MicRouteService
import com.example.util.BatteryOptimizationHelper
import com.example.widget.MicWidgetUpdater
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MicSwitchViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val preferencesRepository = MicPreferencesRepository(appContext)
    private val routeController = AudioRouteController.getInstance(appContext)
    private val monitorEngine = AudioMonitorEngine(appContext, routeController)

    private val _uiState = MutableStateFlow(MicUiState())
    val uiState: StateFlow<MicUiState> = _uiState.asStateFlow()

    private var savedPreferredKey: String? = null
    private var previousExternalKeys: Set<String> = emptySet()
    private var hasLoadedPreferences = false
    private var hasInitializedSelection = false
    private var bannerClearJob: kotlinx.coroutines.Job? = null

    init {
        refreshPermissions()
        refreshBatteryOptimization()

        monitorEngine.setEchoCompletedListener { summary ->
            _uiState.update { state ->
                val updatedHistory = (listOf(summary) + state.echoHistory).take(6)
                state.copy(
                    echoHistory = updatedHistory,
                    statusBanner = "Captured ${"%.1f".format(summary.durationSec)}s via ${summary.verifiedHardwareName}"
                )
            }
            scheduleBannerClear()
        }

        routeController.startListening()

        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                savedPreferredKey = prefs.preferredDeviceKey
                hasLoadedPreferences = true
                _uiState.update { state ->
                    val syncedKey = if (hasInitializedSelection &&
                        prefs.preferredDeviceKey != null &&
                        state.devices.any { it.key == prefs.preferredDeviceKey }
                    ) {
                        prefs.preferredDeviceKey
                    } else {
                        state.selectedDeviceKey
                    }
                    state.copy(
                        selectedDeviceKey = syncedKey,
                        autoSwitchPolicy = prefs.autoSwitchPolicy,
                        lockCommRoute = prefs.lockCommRoute,
                        experimentalCellularOverride = prefs.experimentalCellularOverride,
                        commFallbackMode = prefs.commFallbackMode,
                        recordingAlertEnabled = prefs.recordingAlertEnabled,
                        audioProfile = prefs.audioProfile,
                        themePreference = prefs.themePreference,
                        showHardwareSpecs = prefs.showHardwareSpecs,
                        keepScreenOn = prefs.keepScreenOn,
                        batteryReminderDismissed = prefs.batteryReminderDismissed,
                        onlyWhenEarphonesConnected = prefs.onlyWhenEarphonesConnected
                    )
                }
                if (!hasInitializedSelection && _uiState.value.devices.isNotEmpty()) {
                    hasInitializedSelection = true
                    previousExternalKeys = _uiState.value.devices
                        .filter { it.category.isExternal }
                        .map { it.key }
                        .toSet()
                    applyAutoPolicy(initial = true)
                } else {
                    syncWidgets()
                }
            }
        }

        viewModelScope.launch {
            routeController.devices.collect { deviceList ->
                val externalKeys = deviceList
                    .filter { it.category.isExternal }
                    .map { it.key }
                    .toSet()
                val externalJustPluggedIn = hasInitializedSelection &&
                    externalKeys.any { it !in previousExternalKeys }
                previousExternalKeys = externalKeys

                _uiState.update { state ->
                    state.copy(devices = deviceList)
                }

                if (!hasInitializedSelection && hasLoadedPreferences && deviceList.isNotEmpty()) {
                    hasInitializedSelection = true
                    applyAutoPolicy(initial = true)
                } else if (externalJustPluggedIn) {
                    handleExternalDeviceConnected(deviceList)
                } else if (hasInitializedSelection) {
                    ensureSelectedDeviceStillPresent(deviceList)
                }
                syncWidgets()
            }
        }

        viewModelScope.launch {
            routeController.activeCommDeviceName.collect { commName ->
                _uiState.update { it.copy(activeCommDeviceName = commName) }
            }
        }

        viewModelScope.launch {
            routeController.eventLog.collect {
                refreshDiagnostics()
            }
        }

        viewModelScope.launch {
            routeController.isMuted.collect { muted ->
                monitorEngine.setMutedFlag(muted)
                _uiState.update { it.copy(isMuted = muted) }
            }
        }

        viewModelScope.launch {
            monitorEngine.meter.collect { snapshot ->
                _uiState.update { it.copy(meter = snapshot) }
            }
        }

        viewModelScope.launch {
            monitorEngine.isMonitoring.collect { active ->
                _uiState.update { it.copy(isMonitoring = active) }
            }
        }

        viewModelScope.launch {
            monitorEngine.echoState.collect { echoState ->
                _uiState.update { it.copy(echoState = echoState) }
            }
        }

        viewModelScope.launch {
            monitorEngine.echoProgress.collect { progress ->
                _uiState.update { it.copy(echoProgress = progress) }
            }
        }

        viewModelScope.launch {
            monitorEngine.echoDurationSec.collect { dur ->
                _uiState.update { it.copy(echoDurationSec = dur) }
            }
        }

        viewModelScope.launch {
            monitorEngine.hasRecordedClip.collect { hasClip ->
                _uiState.update { it.copy(hasRecordedClip = hasClip) }
            }
        }

        viewModelScope.launch {
            monitorEngine.lastError.collect { err ->
                if (err != null) {
                    _uiState.update { it.copy(errorMessage = err) }
                    monitorEngine.clearError()
                }
            }
        }

        viewModelScope.launch {
            MicRouteService.isRunning.collect { running ->
                _uiState.update { it.copy(isRouteKeeperRunning = running) }
                refreshDiagnostics()
                syncWidgets()
            }
        }

        viewModelScope.launch {
            MicRouteService.otherAppRecordingLabel.collect {
                refreshDiagnostics()
            }
        }

        viewModelScope.launch {
            MicRouteService.lastEnforcementStatus.collect {
                refreshDiagnostics()
            }
        }

        viewModelScope.launch {
            MicRouteService.isAnyCallActive.collect { active ->
                if (active && _uiState.value.isMonitoring) {
                    // Release our AudioRecord immediately so we never steal mic focus from a live call
                    monitorEngine.stopMonitoring()
                    showBanner("Live monitor paused during active call")
                }
            }
        }

        refreshDiagnostics()
    }

    fun selectTab(tab: RouteTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun refreshPermissions() {
        val recordGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val btGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val phoneStateGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        val overlayGranted = BatteryOptimizationHelper.canDrawOverlays(appContext)

        _uiState.update {
            it.copy(
                hasRecordPermission = recordGranted,
                hasBluetoothPermission = btGranted,
                hasNotificationPermission = notifGranted,
                hasPhoneStatePermission = phoneStateGranted,
                hasOverlayPermission = overlayGranted
            )
        }
    }

    fun onPermissionsUpdated() {
        refreshPermissions()
        routeController.refreshDevices()
        refreshDiagnostics()
    }

    fun refreshDevices() {
        routeController.refreshDevices()
        refreshDiagnostics()
        showBanner("Audio devices refreshed")
    }

    fun refreshDiagnostics() {
        val diag = routeController.buildDiagnostics(
            otherAppRecordingLabel = MicRouteService.otherAppRecordingLabel.value,
            isOtherAppRecordingExternal = MicRouteService.isOtherAppRecordingExternal.value,
            lastEnforcementStatus = MicRouteService.lastEnforcementStatus.value
        )
        _uiState.update { it.copy(diagnostics = diag) }
    }

    fun runRouteSelfTest() {
        val state = _uiState.value
        val result = routeController.runLiveRouteSelfTest(
            fallbackMode = state.commFallbackMode,
            allowCellularOverride = state.experimentalCellularOverride
        )
        _uiState.update { it.copy(selfTestResult = result) }
        refreshDiagnostics()
        showBanner(result.summary)
    }

    private fun applyRouteForCurrentState(device: MicDevice, enableSystemRoute: Boolean): RoutingResult {
        val state = _uiState.value
        return routeController.applyCommunicationRoute(
            device = device,
            enableSystemRoute = enableSystemRoute,
            fallbackMode = state.commFallbackMode,
            allowCellularOverride = state.experimentalCellularOverride
        )
    }

    fun selectDevice(device: MicDevice, updatePolicyToMatch: Boolean = true) {
        val state = _uiState.value
        val nextPolicy = if (updatePolicyToMatch) {
            when {
                device.category.isExternal && state.autoSwitchPolicy == AutoSwitchPolicy.FORCE_PHONE ->
                    AutoSwitchPolicy.MANUAL
                device.category == MicCategory.BUILT_IN && state.autoSwitchPolicy == AutoSwitchPolicy.PREFER_EXTERNAL ->
                    AutoSwitchPolicy.MANUAL
                else -> state.autoSwitchPolicy
            }
        } else {
            state.autoSwitchPolicy
        }

        _uiState.update {
            it.copy(
                selectedDeviceKey = device.key,
                autoSwitchPolicy = nextPolicy,
                errorMessage = null
            )
        }
        viewModelScope.launch {
            if (nextPolicy != state.autoSwitchPolicy) {
                preferencesRepository.setAutoSwitchPolicy(nextPolicy)
            }
            preferencesRepository.setPreferredDeviceKey(device.key)
            if (device.category.isExternal) {
                preferencesRepository.setLastExternalDeviceKey(device.key)
            }
        }

        val hasExternal = state.externalMicDevices.isNotEmpty()
        val applySystem = state.lockCommRoute && (!state.onlyWhenEarphonesConnected || hasExternal)
        val result = applyRouteForCurrentState(device, applySystem)

        if (device.category == MicCategory.BUILT_IN && applySystem && !result.success) {
            MicRouteService.requestManualRetry(appContext)
        }

        val bannerText = if (state.onlyWhenEarphonesConnected && !hasExternal) {
            "${device.name} saved — activates when earphones connect"
        } else {
            result.message
        }
        showBanner(bannerText)
        refreshDiagnostics()
        syncWidgets()

        if (state.isRouteKeeperRunning) {
            MicRouteService.startOrUpdate(appContext, device.name)
        }

        // Seamlessly re-bind active AudioRecord stream so user sees instant routed hardware switch
        if (state.isMonitoring && state.echoState == EchoTestState.IDLE) {
            monitorEngine.startMonitoring(device, state.audioProfile)
        }
    }

    fun quickSelectPhoneMic() {
        val phone = _uiState.value.phoneMicDevice
        if (phone != null) {
            selectDevice(phone, updatePolicyToMatch = true)
        } else {
            showBanner("Built-in phone mic not found")
        }
    }

    fun quickSelectEarphones() {
        val external = _uiState.value.externalMicDevices.firstOrNull()
        if (external != null) {
            selectDevice(external, updatePolicyToMatch = true)
        } else {
            showBanner("Connect wired, Bluetooth, or USB earphones first")
        }
    }

    fun toggleMonitoring() {
        val state = _uiState.value
        if (state.isMonitoring && state.echoState == EchoTestState.IDLE) {
            monitorEngine.stopMonitoring()
            return
        }
        if (routeController.isInActiveCall() || MicRouteService.isAnyCallActive.value) {
            _uiState.update { it.copy(errorMessage = "Pause your call/game first — live monitor shares the mic.") }
            return
        }
        if (state.hasRecordPermission) {
            monitorEngine.startMonitoring(state.selectedDevice, state.audioProfile)
        } else {
            _uiState.update { it.copy(errorMessage = "Allow microphone permission to monitor live levels.") }
        }
    }

    fun toggleMute() {
        val targetMuted = !_uiState.value.isMuted
        routeController.setMicrophoneMute(targetMuted)
        monitorEngine.setMutedFlag(targetMuted)
        showBanner(if (targetMuted) "Microphone muted" else "Microphone unmuted")
    }

    fun resetPeakHold() {
        monitorEngine.resetPeakHold()
    }

    fun toggleEchoRecording() {
        val state = _uiState.value
        if (state.echoState == EchoTestState.RECORDING) {
            monitorEngine.stopEchoRecording()
            return
        }
        if (routeController.isInActiveCall() || MicRouteService.isAnyCallActive.value) {
            _uiState.update { it.copy(errorMessage = "Finish your call/game before running Echo Test.") }
            return
        }
        if (state.hasRecordPermission) {
            monitorEngine.startEchoRecording(state.selectedDevice, state.audioProfile)
        } else {
            _uiState.update { it.copy(errorMessage = "Allow microphone permission to run Echo Test.") }
        }
    }

    fun toggleEchoPlayback() {
        val state = _uiState.value
        if (state.echoState == EchoTestState.PLAYING) {
            monitorEngine.stopPlayback()
        } else {
            monitorEngine.startEchoPlayback()
        }
    }

    fun clearEchoClip() {
        monitorEngine.clearEchoClip()
        showBanner("Test clip cleared")
    }

    fun setAutoSwitchPolicy(policy: AutoSwitchPolicy) {
        viewModelScope.launch { preferencesRepository.setAutoSwitchPolicy(policy) }
        _uiState.update { it.copy(autoSwitchPolicy = policy) }
        when (policy) {
            AutoSwitchPolicy.FORCE_PHONE -> {
                _uiState.value.phoneMicDevice?.let { selectDevice(it, updatePolicyToMatch = false) }
                if (_uiState.value.hasRecordPermission && !_uiState.value.isRouteKeeperRunning) {
                    val label = _uiState.value.phoneMicDevice?.name ?: "Phone Mic"
                    MicRouteService.startOrUpdate(appContext, label)
                }
            }
            AutoSwitchPolicy.PREFER_EXTERNAL -> {
                val target = _uiState.value.externalMicDevices.firstOrNull()
                    ?: _uiState.value.phoneMicDevice
                target?.let { selectDevice(it, updatePolicyToMatch = false) }
            }
            AutoSwitchPolicy.MANUAL -> {
                showBanner("Manual selection mode enabled")
            }
        }
        syncWidgets()
    }

    fun setLockCommRoute(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setLockCommRoute(enabled) }
        _uiState.update { it.copy(lockCommRoute = enabled) }
        val state = _uiState.value
        val device = state.selectedDevice
        val hasExternal = state.externalMicDevices.isNotEmpty()
        if (enabled && device != null) {
            if (!state.onlyWhenEarphonesConnected || hasExternal) {
                val result = applyRouteForCurrentState(device, true)
                showBanner(result.message)
            } else {
                routeController.clearCommunicationRoute(resetMute = false)
                showBanner("Armed — locks automatically when earphones connect")
            }
        } else {
            routeController.clearCommunicationRoute(resetMute = false)
            showBanner("System call route returned to default")
        }
        refreshDiagnostics()
        syncWidgets()
    }

    fun setCommFallbackMode(mode: CommFallbackMode) {
        viewModelScope.launch { preferencesRepository.setCommFallbackMode(mode) }
        _uiState.update { it.copy(commFallbackMode = mode) }
        val state = _uiState.value
        val device = state.selectedDevice
        if (device?.category == MicCategory.BUILT_IN && state.lockCommRoute &&
            (!state.onlyWhenEarphonesConnected || state.externalMicDevices.isNotEmpty())
        ) {
            val result = applyRouteForCurrentState(device, true)
            if (!result.success) {
                MicRouteService.requestManualRetry(appContext)
            }
        }
        refreshDiagnostics()
        syncWidgets()
        showBanner("VoIP / game fallback: ${mode.label}")
    }

    fun setRecordingAlertEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setRecordingAlertEnabled(enabled) }
        _uiState.update { it.copy(recordingAlertEnabled = enabled) }
        showBanner(if (enabled) "Pop-up alerts enabled" else "Pop-up alerts muted")
    }

    fun setExperimentalCellularOverride(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setExperimentalCellularOverride(enabled) }
        _uiState.update { it.copy(experimentalCellularOverride = enabled) }
        refreshDiagnostics()
        syncWidgets()
        showBanner(
            if (enabled) "Experimental cellular override ON (single try only)"
            else "Safe cellular mode ON (dialer audio protected)"
        )
    }

    fun toggleRouteKeeper(enabled: Boolean) {
        val state = _uiState.value
        if (!enabled) {
            MicRouteService.stop(appContext)
            showBanner("Background Route Keeper stopped")
            return
        }
        if (!state.hasRecordPermission) {
            _uiState.update { it.copy(errorMessage = "Grant microphone permission first to start Route Keeper.") }
            return
        }
        val label = state.selectedDevice?.name ?: "Phone Mic"
        val started = MicRouteService.startOrUpdate(appContext, label)
        if (started) {
            showBanner("Route Keeper active for $label")
        } else {
            _uiState.update { it.copy(errorMessage = "Could not start background service.") }
        }
    }

    fun setAudioProfile(profile: AudioCaptureProfile) {
        viewModelScope.launch { preferencesRepository.setAudioProfile(profile) }
        _uiState.update { it.copy(audioProfile = profile) }
        if (_uiState.value.isMonitoring && _uiState.value.echoState == EchoTestState.IDLE) {
            monitorEngine.startMonitoring(_uiState.value.selectedDevice, profile)
        }
        showBanner("Capture profile: ${profile.label}")
    }

    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch { preferencesRepository.setThemePreference(theme) }
        _uiState.update { it.copy(themePreference = theme) }
    }

    fun setShowHardwareSpecs(show: Boolean) {
        viewModelScope.launch { preferencesRepository.setShowHardwareSpecs(show) }
        _uiState.update { it.copy(showHardwareSpecs = show) }
    }

    fun setKeepScreenOn(keep: Boolean) {
        viewModelScope.launch { preferencesRepository.setKeepScreenOn(keep) }
        _uiState.update { it.copy(keepScreenOn = keep) }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun applyAutoPolicy(initial: Boolean) {
        val state = _uiState.value
        val devices = state.devices
        if (devices.isEmpty()) return

        val chosen = when (state.autoSwitchPolicy) {
            AutoSwitchPolicy.FORCE_PHONE -> {
                devices.firstOrNull { it.category == MicCategory.BUILT_IN } ?: devices.first()
            }
            AutoSwitchPolicy.PREFER_EXTERNAL -> {
                devices.firstOrNull { it.category.isExternal }
                    ?: devices.firstOrNull { it.category == MicCategory.BUILT_IN }
                    ?: devices.first()
            }
            AutoSwitchPolicy.MANUAL -> {
                savedPreferredKey?.let { key -> devices.firstOrNull { it.key == key } }
                    ?: devices.firstOrNull { it.category == MicCategory.BUILT_IN }
                    ?: devices.first()
            }
        }

        _uiState.update { it.copy(selectedDeviceKey = chosen.key) }
        val hasExternal = devices.any { it.category.isExternal }
        if (state.lockCommRoute) {
            if (!state.onlyWhenEarphonesConnected || hasExternal) {
                if (!initial) {
                    applyRouteForCurrentState(chosen, true)
                }
                if (state.autoSwitchPolicy == AutoSwitchPolicy.FORCE_PHONE &&
                    hasExternal &&
                    state.hasRecordPermission &&
                    !state.isRouteKeeperRunning
                ) {
                    MicRouteService.startOrUpdate(appContext, chosen.name)
                }
            } else {
                routeController.clearCommunicationRoute(resetMute = false)
            }
        }
    }

    private fun handleExternalDeviceConnected(devices: List<MicDevice>) {
        val state = _uiState.value
        if (state.autoSwitchPolicy == AutoSwitchPolicy.PREFER_EXTERNAL) {
            val newestExternal = devices.firstOrNull { it.category.isExternal } ?: return
            selectDevice(newestExternal, updatePolicyToMatch = false)
            showBanner("Switched to ${newestExternal.name}")
        } else if (state.autoSwitchPolicy == AutoSwitchPolicy.FORCE_PHONE) {
            val phone = devices.firstOrNull { it.category == MicCategory.BUILT_IN }
            if (phone != null) {
                _uiState.update { it.copy(selectedDeviceKey = phone.key) }
                if (state.lockCommRoute) {
                    applyRouteForCurrentState(phone, true)
                }
                if (state.hasRecordPermission && !state.isRouteKeeperRunning) {
                    MicRouteService.startOrUpdate(appContext, phone.name)
                }
            }
            refreshDiagnostics()
            showBanner("Earphones connected — Route Keeper armed on Phone Mic")
        }
    }

    private fun ensureSelectedDeviceStillPresent(devices: List<MicDevice>) {
        val state = _uiState.value
        val currentKey = state.selectedDeviceKey ?: return
        val hasExternal = devices.any { it.category.isExternal }
        if (devices.none { it.key == currentKey }) {
            val fallback = devices.firstOrNull { it.category == MicCategory.BUILT_IN }
                ?: devices.firstOrNull()
            if (fallback != null) {
                _uiState.update { it.copy(selectedDeviceKey = fallback.key) }
                if (state.onlyWhenEarphonesConnected && !hasExternal) {
                    routeController.clearCommunicationRoute(resetMute = false)
                    showBanner("Earphones disconnected — standby")
                } else {
                    if (state.lockCommRoute) {
                        applyRouteForCurrentState(fallback, true)
                    }
                    showBanner("Disconnected — switched back to ${fallback.name}")
                }
                if (state.isMonitoring && state.echoState == EchoTestState.IDLE) {
                    monitorEngine.startMonitoring(fallback, state.audioProfile)
                }
            }
        } else if (state.onlyWhenEarphonesConnected && !hasExternal) {
            routeController.clearCommunicationRoute(resetMute = false)
        }
    }

    fun refreshBatteryOptimization() {
        val unrestricted = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(appContext)
        _uiState.update { it.copy(isBatteryUnrestricted = unrestricted) }
    }

    fun setBatteryReminderDismissed(dismissed: Boolean) {
        viewModelScope.launch { preferencesRepository.setBatteryReminderDismissed(dismissed) }
        _uiState.update { it.copy(batteryReminderDismissed = dismissed) }
    }

    fun setOnlyWhenEarphonesConnected(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setOnlyWhenEarphonesConnected(enabled) }
        _uiState.update { it.copy(onlyWhenEarphonesConnected = enabled) }
        val hasExternal = _uiState.value.externalMicDevices.isNotEmpty()
        if (enabled && !hasExternal) {
            routeController.clearCommunicationRoute(resetMute = false)
            showBanner("Standby until earphones are connected")
        } else {
            showBanner(if (enabled) "Active only with earphones" else "Always active")
        }
        refreshDiagnostics()
        syncWidgets()
    }

    fun showStatusMessage(message: String) {
        showBanner(message)
    }

    private fun syncWidgets() {
        val state = _uiState.value
        val snapshot = MicWidgetUpdater.buildSnapshot(
            selectedDevice = state.selectedDevice,
            autoSwitchPolicy = state.autoSwitchPolicy,
            externalDevices = state.externalMicDevices,
            isKeeperRunning = state.isRouteKeeperRunning,
            liveDb = if (state.isMonitoring && !state.isMuted) state.meter.rmsDb else null
        )
        runCatching { MicWidgetUpdater.updateAll(appContext, snapshot) }
        MicQuickTileService.requestRefresh(appContext)
    }

    private fun showBanner(message: String) {
        _uiState.update { it.copy(statusBanner = message) }
        scheduleBannerClear()
    }

    private fun scheduleBannerClear() {
        bannerClearJob?.cancel()
        bannerClearJob = viewModelScope.launch {
            delay(3200)
            _uiState.update { it.copy(statusBanner = null) }
        }
    }

    override fun onCleared() {
        monitorEngine.release()
        routeController.stopListening()
        super.onCleared()
    }
}
