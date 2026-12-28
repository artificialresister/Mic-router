package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.audio.AudioMonitorEngine
import com.example.audio.AudioRouteController
import com.example.audio.CallRoutingGuard
import com.example.audio.EnforcementDecision
import com.example.data.MicPreferencesRepository
import com.example.model.AutoSwitchPolicy
import com.example.model.CommFallbackMode
import com.example.widget.MicWidgetActionReceiver
import com.example.widget.MicWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MicRouteService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var audioManager: AudioManager
    private lateinit var routeController: AudioRouteController
    private lateinit var preferencesRepository: MicPreferencesRepository

    private var currentPolicy: AutoSwitchPolicy = AutoSwitchPolicy.FORCE_PHONE
    private var lockCommRoute: Boolean = true
    private var allowExperimentalCellularOverride: Boolean = false
    private var commFallbackMode: CommFallbackMode = CommFallbackMode.SPEAKER_FIRST
    private var recordingAlertEnabled: Boolean = true
    private var onlyWhenEarphonesConnected: Boolean = true
    private var hasExternalConnected: Boolean = false
    private var hasInitializedExternalState: Boolean = false
    private var controllerListening: Boolean = false
    private var currentMicLabel: String = "Phone Mic"
    private val callGuard = CallRoutingGuard()
    private var verifyJob: Job? = null
    private var listenersRegistered = false
    private var recordingCallbackRegistered = false
    private var telephonyRegistered = false

    private var modeChangedListener: Any? = null
    private var commChangedListener: Any? = null
    private var recordingCallback: Any? = null
    private var telephonyCallback: Any? = null

    private var lastAlertTimeMs: Long = 0L
    private var lastAlertKey: String = ""

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        routeController = AudioRouteController.getInstance(applicationContext)
        preferencesRepository = MicPreferencesRepository(applicationContext)

        routeController.startListening()
        controllerListening = true
        hasExternalConnected = routeController.devices.value.any { it.category.isExternal }
        hasInitializedExternalState = true

        serviceScope.launch {
            routeController.devices.collect { list ->
                val connectedNow = list.any { it.category.isExternal }
                val changed = hasInitializedExternalState && connectedNow != hasExternalConnected
                hasExternalConnected = connectedNow
                hasInitializedExternalState = true

                if (changed) {
                    routeController.recordEvent(
                        if (connectedNow) "External earphones connected" else "External earphones disconnected"
                    )
                    if (!connectedNow && onlyWhenEarphonesConnected) {
                        verifyJob?.cancel()
                        callGuard.resetSession()
                        _lastEnforcementStatus.value = "Standby (no earphones)"
                        routeController.clearCommunicationRoute(resetMute = false)
                        MicPopupOverlay.dismiss(applicationContext)
                    } else if (connectedNow && shouldEnforcePhoneMic() && routeController.isInActiveCall()) {
                        attemptProtectedEnforcement(audioManager.mode)
                    }
                    refreshNotificationIfRunning()
                    MicQuickTileService.requestRefresh(applicationContext)
                }
            }
        }

        serviceScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                val wasEnforcing = shouldEnforcePhoneMic()
                currentPolicy = prefs.autoSwitchPolicy
                lockCommRoute = prefs.lockCommRoute
                allowExperimentalCellularOverride = prefs.experimentalCellularOverride
                commFallbackMode = prefs.commFallbackMode
                recordingAlertEnabled = prefs.recordingAlertEnabled
                onlyWhenEarphonesConnected = prefs.onlyWhenEarphonesConnected

                val nowEnforcing = shouldEnforcePhoneMic()
                if (!nowEnforcing) {
                    verifyJob?.cancel()
                    if (wasEnforcing || routeController.hasAppliedRoute()) {
                        routeController.clearCommunicationRoute(resetMute = false)
                    }
                    _lastEnforcementStatus.value = "Disabled (Standby)"
                } else if (routeController.isInActiveCall()) {
                    attemptProtectedEnforcement(audioManager.mode)
                }
                refreshNotificationIfRunning()
                MicQuickTileService.requestRefresh(applicationContext)
            }
        }

        registerCallListeners()
        registerRecordingCallback()
        registerTelephonyCallbackIfPermitted()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun releaseControllerListener() {
        if (controllerListening) {
            controllerListening = false
            routeController.stopListening()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                _isRunning.value = false
                _isAnyCallActive.value = false
                _otherAppRecordingLabel.value = "Idle"
                _isOtherAppRecordingExternal.value = false
                _lastEnforcementStatus.value = "Stopped"
                verifyJob?.cancel()
                callGuard.resetSession()
                unregisterAllListeners()
                MicPopupOverlay.dismiss(applicationContext)
                routeController.clearCommunicationRoute(resetMute = true)
                releaseControllerListener()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_FORCE_RETRY -> {
                routeController.refreshDevices()
                hasExternalConnected = routeController.devices.value.any { it.category.isExternal }
                callGuard.allowManualRetry()
                val mode = routeController.currentAudioMode()
                routeController.recordEvent("Manual retry requested (${routeController.friendlyModeName(mode)})")
                if (mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_IN_CALL) {
                    attemptProtectedEnforcement(mode)
                } else {
                    _lastEnforcementStatus.value = "Armed (waiting for call)"
                }
                refreshNotificationIfRunning()
            }
            else -> {
                currentMicLabel = intent?.getStringExtra(EXTRA_MIC_NAME) ?: currentMicLabel
                routeController.refreshDevices()
                hasExternalConnected = routeController.devices.value.any { it.category.isExternal }
                registerTelephonyCallbackIfPermitted()
                createNotificationChannels()
                val notification = buildNotification(currentMicLabel)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        startForeground(
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                    _isRunning.value = true
                    _lastEnforcementStatus.value = if (shouldEnforcePhoneMic()) {
                        "Armed (waiting for call)"
                    } else {
                        "Standby"
                    }
                    val mode = routeController.currentAudioMode()
                    _isAnyCallActive.value = mode == AudioManager.MODE_IN_CALL ||
                        mode == AudioManager.MODE_IN_COMMUNICATION
                    if (_isAnyCallActive.value && shouldEnforcePhoneMic()) {
                        attemptProtectedEnforcement(mode)
                    }
                } catch (ex: Exception) {
                    _isRunning.value = false
                    val reason = ex.javaClass.simpleName
                    _lastEnforcementStatus.value = "Service blocked ($reason)"
                    routeController.recordEvent("Route Keeper start failed: $reason")
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        _isRunning.value = false
        _isAnyCallActive.value = false
        _otherAppRecordingLabel.value = "Idle"
        _isOtherAppRecordingExternal.value = false
        _lastEnforcementStatus.value = "Stopped"
        verifyJob?.cancel()
        callGuard.resetSession()
        unregisterAllListeners()
        MicPopupOverlay.dismiss(applicationContext)
        routeController.clearCommunicationRoute(resetMute = true)
        releaseControllerListener()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun shouldEnforcePhoneMic(): Boolean {
        if (!lockCommRoute || currentPolicy != AutoSwitchPolicy.FORCE_PHONE) return false
        return if (onlyWhenEarphonesConnected) hasExternalConnected else true
    }

    private fun registerCallListeners() {
        if (listenersRegistered || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        listenersRegistered = true
        val executor = ContextCompat.getMainExecutor(this)

        val modeListener = AudioManager.OnModeChangedListener { mode ->
            val inCall = mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
            _isAnyCallActive.value = inCall
            routeController.recordEvent("Mode → ${routeController.friendlyModeName(mode)}")

            if (mode == AudioManager.MODE_NORMAL) {
                verifyJob?.cancel()
                callGuard.resetSession()
                routeController.clearCommunicationRoute(resetMute = false)
                _lastEnforcementStatus.value = if (shouldEnforcePhoneMic()) {
                    "Armed (waiting for call)"
                } else {
                    "Standby"
                }
                return@OnModeChangedListener
            }

            if (!shouldEnforcePhoneMic()) return@OnModeChangedListener

            when (mode) {
                AudioManager.MODE_IN_COMMUNICATION -> {
                    attemptProtectedEnforcement(mode)
                }
                AudioManager.MODE_IN_CALL -> {
                    attemptProtectedEnforcement(mode)
                    maybeShowAlert(
                        key = "cellular_call",
                        title = "Cellular Call · Phone Mic",
                        message = if (allowExperimentalCellularOverride) {
                            "Single Phone Mic request sent. If call audio drops, turn off Experimental cellular override in Rules."
                        } else {
                            "Safe mode kept call audio stable. Tap Speaker on your call screen to use Phone Mic with Type-C earphones."
                        },
                        showForcePhone = allowExperimentalCellularOverride
                    )
                }
            }
        }
        modeChangedListener = modeListener
        runCatching { audioManager.addOnModeChangedListener(executor, modeListener) }

        val commListener = AudioManager.OnCommunicationDeviceChangedListener { device ->
            if (!shouldEnforcePhoneMic()) return@OnCommunicationDeviceChangedListener
            val mode = routeController.currentAudioMode()
            // Only observe/verify during VoIP/game MODE_IN_COMMUNICATION; never fight cellular dialer HAL.
            if (mode != AudioManager.MODE_IN_COMMUNICATION) return@OnCommunicationDeviceChangedListener
            val isExternal = device != null &&
                device.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER &&
                device.type != AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
            if (isExternal) {
                routeController.recordEvent(
                    "App/OS switched route → ${routeController.friendlyNameForDeviceType(device.type)}"
                )
                attemptProtectedEnforcement(mode)
            }
        }
        commChangedListener = commListener
        runCatching { audioManager.addOnCommunicationDeviceChangedListener(executor, commListener) }
    }

    private fun registerRecordingCallback() {
        if (recordingCallbackRegistered || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        recordingCallbackRegistered = true
        val callback = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                val ownSessionId = AudioMonitorEngine.activeAudioSessionId
                val externalConfigs = if (AudioMonitorEngine.isCapturingInApp && ownSessionId != null) {
                    configs?.filter { it.clientAudioSessionId != ownSessionId }
                } else if (AudioMonitorEngine.isCapturingInApp) {
                    emptyList()
                } else {
                    configs
                }
                if (externalConfigs.isNullOrEmpty()) {
                    _otherAppRecordingLabel.value = "Idle"
                    _isOtherAppRecordingExternal.value = false
                    return
                }
                // Prefer VoIP/game voice communication configs (WhatsApp, BGMI, Free Fire) over generic capture.
                val voipConfig = externalConfigs.firstOrNull {
                    it.clientAudioSource == MediaRecorder.AudioSource.VOICE_COMMUNICATION
                }
                val activeConfig = voipConfig ?: externalConfigs.firstOrNull()
                val device = activeConfig?.audioDevice
                if (device == null) {
                    _otherAppRecordingLabel.value = "Active (Unknown mic)"
                    _isOtherAppRecordingExternal.value = false
                    return
                }
                val friendlyName = routeController.friendlyNameForDeviceType(device.type)
                val isExternal = routeController.isExternalInputType(device.type)
                val isVoipSource = activeConfig.clientAudioSource == MediaRecorder.AudioSource.VOICE_COMMUNICATION
                _otherAppRecordingLabel.value = if (isVoipSource) {
                    "VoIP/Game · $friendlyName"
                } else {
                    "Active · $friendlyName"
                }
                _isOtherAppRecordingExternal.value = isExternal

                if (isExternal && shouldEnforcePhoneMic()) {
                    val mode = routeController.currentAudioMode()
                    if (isVoipSource && mode == AudioManager.MODE_IN_COMMUNICATION) {
                        routeController.recordEvent("VoIP/Game recording stream on $friendlyName")
                        attemptProtectedEnforcement(mode)
                    } else if (!isVoipSource && mode == AudioManager.MODE_NORMAL) {
                        maybeShowAlert(
                            key = "external_rec_${device.type}",
                            title = "Recording App on Earphones",
                            message = "Another app is recording with $friendlyName. Android blocks switching other apps' recording mic — unplug earphones or use an audio-only adapter to record with Phone Mic.",
                            showForcePhone = false
                        )
                    }
                }
            }
        }
        recordingCallback = callback
        runCatching {
            audioManager.registerAudioRecordingCallback(
                callback,
                Handler(Looper.getMainLooper())
            )
        }
    }

    private fun registerTelephonyCallbackIfPermitted() {
        if (telephonyRegistered || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return

        val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return
        val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
                val active = state == TelephonyManager.CALL_STATE_OFFHOOK
                val mode = routeController.currentAudioMode()
                _isAnyCallActive.value = active || mode == AudioManager.MODE_IN_COMMUNICATION
                if (state == TelephonyManager.CALL_STATE_IDLE && mode == AudioManager.MODE_NORMAL) {
                    callGuard.resetSession()
                    verifyJob?.cancel()
                    routeController.clearCommunicationRoute(resetMute = false)
                    return
                }
                if (active && shouldEnforcePhoneMic()) {
                    // Never disrupt cellular dialer audio unless experimental override is explicitly enabled.
                    if (mode == AudioManager.MODE_IN_CALL && allowExperimentalCellularOverride) {
                        attemptProtectedEnforcement(mode)
                    } else if (mode == AudioManager.MODE_IN_CALL) {
                        _lastEnforcementStatus.value = EnforcementDecision.SKIP_CELLULAR_SAFE_MODE.statusLabel
                    }
                    val dialerLabel = if (com.example.util.BatteryOptimizationHelper.isColorOsOrRealme()) {
                        "Realme dialer screen"
                    } else {
                        "dialer screen"
                    }
                    maybeShowAlert(
                        key = "telephony_offhook",
                        title = "Phone Call Active",
                        message = "Call audio protected from dropouts. Tap Speaker on the $dialerLabel to talk via Phone Mic.",
                        showForcePhone = false
                    )
                }
            }
        }
        telephonyCallback = callback
        val ok = runCatching {
            tm.registerTelephonyCallback(ContextCompat.getMainExecutor(this), callback)
            true
        }.getOrDefault(false)
        telephonyRegistered = ok
    }

    private fun unregisterAllListeners() {
        if (listenersRegistered && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listenersRegistered = false
            (modeChangedListener as? AudioManager.OnModeChangedListener)?.let {
                runCatching { audioManager.removeOnModeChangedListener(it) }
            }
            (commChangedListener as? AudioManager.OnCommunicationDeviceChangedListener)?.let {
                runCatching { audioManager.removeOnCommunicationDeviceChangedListener(it) }
            }
            modeChangedListener = null
            commChangedListener = null
        }

        if (recordingCallbackRegistered && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            recordingCallbackRegistered = false
            (recordingCallback as? AudioManager.AudioRecordingCallback)?.let {
                runCatching { audioManager.unregisterAudioRecordingCallback(it) }
            }
            recordingCallback = null
        }

        if (telephonyRegistered && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            telephonyRegistered = false
            val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            (telephonyCallback as? TelephonyCallback)?.let {
                runCatching { tm?.unregisterTelephonyCallback(it) }
            }
            telephonyCallback = null
        }
    }

    private fun attemptProtectedEnforcement(mode: Int, fromVerifyJob: Boolean = false) {
        val now = System.currentTimeMillis()
        val decision = callGuard.evaluate(
            mode = mode,
            policy = currentPolicy,
            lockCommRoute = lockCommRoute,
            onlyWhenEarphonesConnected = onlyWhenEarphonesConnected,
            hasExternalConnected = hasExternalConnected,
            allowExperimentalCellularOverride = allowExperimentalCellularOverride,
            nowMs = now
        )
        if (decision != EnforcementDecision.APPLY) {
            _lastEnforcementStatus.value = decision.statusLabel
            return
        }

        callGuard.recordAttempt(now)
        val ok = routeController.enforcePhoneMicDuringCall(
            fallbackMode = commFallbackMode,
            allowCellularOverride = allowExperimentalCellularOverride
        )
        _lastEnforcementStatus.value = if (ok) {
            "Applied (${commFallbackMode.shortLabel}) · try ${callGuard.currentAttempts}"
        } else {
            "OS declined override"
        }

        // Calm follow-up verification for VoIP/games (WhatsApp, BGMI, Free Fire) — never for cellular IN_CALL.
        val remaining = callGuard.remainingAttempts(mode, allowExperimentalCellularOverride)
        if (mode == AudioManager.MODE_IN_COMMUNICATION && remaining > 0) {
            if (!fromVerifyJob) {
                verifyJob?.cancel()
            }
            verifyJob = serviceScope.launch {
                delay(1_250L)
                val currentMode = routeController.currentAudioMode()
                if (currentMode == AudioManager.MODE_IN_COMMUNICATION && shouldEnforcePhoneMic()) {
                    val active = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        runCatching { audioManager.communicationDevice }.getOrNull()
                    } else {
                        null
                    }
                    val stillExternal = active != null &&
                        active.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER &&
                        active.type != AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    if (stillExternal) {
                        attemptProtectedEnforcement(currentMode, fromVerifyJob = true)
                    } else if (active != null) {
                        _lastEnforcementStatus.value = "Verified · ${routeController.friendlyNameForDeviceType(active.type)}"
                        routeController.recordEvent(
                            "Verified sticky on ${routeController.friendlyNameForDeviceType(active.type)}"
                        )
                    }
                }
            }
        }
    }

    private fun maybeShowAlert(
        key: String,
        title: String,
        message: String,
        showForcePhone: Boolean
    ) {
        if (!recordingAlertEnabled) return
        val now = System.currentTimeMillis()
        if (key == lastAlertKey && (now - lastAlertTimeMs) < 12_000L) return
        lastAlertKey = key
        lastAlertTimeMs = now

        val shownOverlay = MicPopupOverlay.show(
            context = applicationContext,
            title = title,
            message = message,
            showForcePhoneButton = showForcePhone,
            onShowFailed = {
                showAlertNotification(title, message, showForcePhone)
            }
        )
        if (!shownOverlay) {
            showAlertNotification(title, message, showForcePhone)
        }
    }

    private fun showAlertNotification(
        title: String,
        message: String,
        showForcePhone: Boolean
    ) {
        createNotificationChannels()
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            20,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPi)

        if (showForcePhone) {
            builder.addAction(
                R.drawable.ic_stat_mic,
                "Force Phone",
                widgetActionPendingIntent(MicWidgetUpdater.ACTION_SELECT_PHONE, 21)
            )
        }
        runCatching { manager.notify(ALERT_NOTIFICATION_ID, builder.build()) }
    }

    private fun refreshNotificationIfRunning() {
        if (!_isRunning.value) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.notify(NOTIFICATION_ID, buildNotification(currentMicLabel)) }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notif_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = getString(R.string.notif_channel_desc)
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
            if (manager.getNotificationChannel(ALERT_CHANNEL_ID) == null) {
                val alertChannel = NotificationChannel(
                    ALERT_CHANNEL_ID,
                    getString(R.string.notif_alert_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = getString(R.string.notif_alert_channel_desc)
                    setShowBadge(false)
                }
                manager.createNotificationChannel(alertChannel)
            }
        }
    }

    private fun widgetActionPendingIntent(action: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, MicWidgetActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildNotification(micLabel: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, MicRouteService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusText = when {
            onlyWhenEarphonesConnected && !hasExternalConnected ->
                "Standby · Waiting for earphones"
            shouldEnforcePhoneMic() ->
                "Holding Phone Mic (${commFallbackMode.shortLabel})"
            else ->
                "Active route: $micLabel"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(statusText)
            .setOngoing(true)
            .setContentIntent(openPendingIntent)
            .addAction(
                R.drawable.ic_stat_mic,
                "Phone",
                widgetActionPendingIntent(MicWidgetUpdater.ACTION_SELECT_PHONE, 11)
            )
            .addAction(
                R.drawable.ic_stat_mic,
                "Earphones",
                widgetActionPendingIntent(MicWidgetUpdater.ACTION_SELECT_EXTERNAL, 12)
            )
            .addAction(
                R.drawable.ic_stat_mic,
                getString(R.string.bg_keeper_stop),
                stopPendingIntent
            )
            .build()
    }

    companion object {
        const val CHANNEL_ID = "mic_route_keeper"
        const val ALERT_CHANNEL_ID = "mic_route_alerts"
        const val NOTIFICATION_ID = 1042
        const val ALERT_NOTIFICATION_ID = 1043
        const val EXTRA_MIC_NAME = "extra_mic_name"
        const val ACTION_START = "com.example.action.START_ROUTE_KEEPER"
        const val ACTION_UPDATE = "com.example.action.UPDATE_ROUTE_KEEPER"
        const val ACTION_STOP = "com.example.action.STOP_ROUTE_KEEPER"
        const val ACTION_FORCE_RETRY = "com.example.action.FORCE_RETRY_ROUTE"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _isAnyCallActive = MutableStateFlow(false)
        val isAnyCallActive: StateFlow<Boolean> = _isAnyCallActive.asStateFlow()

        private val _lastEnforcementStatus = MutableStateFlow("Idle")
        val lastEnforcementStatus: StateFlow<String> = _lastEnforcementStatus.asStateFlow()

        private val _otherAppRecordingLabel = MutableStateFlow("Idle")
        val otherAppRecordingLabel: StateFlow<String> = _otherAppRecordingLabel.asStateFlow()

        private val _isOtherAppRecordingExternal = MutableStateFlow(false)
        val isOtherAppRecordingExternal: StateFlow<Boolean> = _isOtherAppRecordingExternal.asStateFlow()

        fun startOrUpdate(context: Context, micName: String): Boolean {
            val intent = Intent(context, MicRouteService::class.java).apply {
                action = if (_isRunning.value) ACTION_UPDATE else ACTION_START
                putExtra(EXTRA_MIC_NAME, micName)
            }
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            }.getOrDefault(false)
        }

        fun requestManualRetry(context: Context) {
            if (!_isRunning.value) return
            val intent = Intent(context, MicRouteService::class.java).apply {
                action = ACTION_FORCE_RETRY
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, MicRouteService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
