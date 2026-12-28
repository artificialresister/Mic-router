package com.example.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.audio.AudioRouteController
import com.example.data.MicPreferencesRepository
import com.example.model.AutoSwitchPolicy
import com.example.model.MicCategory
import com.example.model.MicDevice
import com.example.service.MicQuickTileService
import com.example.service.MicRouteService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MicWidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = MicPreferencesRepository(appContext)
                val prefs = repo.preferences.first()
                val controller = AudioRouteController.getInstance(appContext)
                controller.refreshDevices()
                val devices = controller.devices.value
                val externalDevices = devices.filter { it.category.isExternal }
                val phoneMic = devices.firstOrNull { it.category == MicCategory.BUILT_IN }
                val current = when {
                    prefs.autoSwitchPolicy == AutoSwitchPolicy.FORCE_PHONE -> phoneMic ?: devices.firstOrNull()
                    prefs.preferredDeviceKey != null -> devices.firstOrNull { it.key == prefs.preferredDeviceKey }
                        ?: phoneMic
                        ?: devices.firstOrNull()
                    else -> phoneMic ?: devices.firstOrNull()
                }

                val shouldApplyRoute = prefs.lockCommRoute &&
                    (!prefs.onlyWhenEarphonesConnected || externalDevices.isNotEmpty())

                when (action) {
                    MicWidgetUpdater.ACTION_SELECT_PHONE -> {
                        if (current?.category?.isExternal == true) {
                            repo.setLastExternalDeviceKey(current.key)
                        }
                        val target = phoneMic ?: devices.firstOrNull()
                        if (target != null) {
                            val nextPolicy = if (prefs.autoSwitchPolicy == AutoSwitchPolicy.PREFER_EXTERNAL) {
                                AutoSwitchPolicy.FORCE_PHONE
                            } else {
                                prefs.autoSwitchPolicy
                            }
                            repo.setAutoSwitchPolicy(nextPolicy)
                            repo.setPreferredDeviceKey(target.key)
                            val applied = applyRouteSafely(
                                appContext,
                                controller,
                                target,
                                shouldApplyRoute,
                                prefs.commFallbackMode,
                                prefs.experimentalCellularOverride
                            )
                            if (!applied && shouldApplyRoute) {
                                MicRouteService.requestManualRetry(appContext)
                            }
                            MicWidgetUpdater.updateAll(
                                appContext,
                                MicWidgetUpdater.buildSnapshot(target, nextPolicy, externalDevices)
                            )
                        } else {
                            MicWidgetUpdater.openAppSafely(appContext)
                        }
                    }

                    MicWidgetUpdater.ACTION_SELECT_EXTERNAL -> {
                        val external = prefs.lastExternalDeviceKey?.let { key ->
                            externalDevices.firstOrNull { it.key == key }
                        } ?: externalDevices.firstOrNull()

                        if (external == null) {
                            MicWidgetUpdater.openAppSafely(appContext)
                            MicWidgetUpdater.updateAll(
                                appContext,
                                MicWidgetUpdater.buildSnapshot(current, prefs.autoSwitchPolicy, externalDevices)
                            )
                        } else {
                            val nextPolicy = if (prefs.autoSwitchPolicy == AutoSwitchPolicy.FORCE_PHONE) {
                                AutoSwitchPolicy.MANUAL
                            } else {
                                prefs.autoSwitchPolicy
                            }
                            repo.setAutoSwitchPolicy(nextPolicy)
                            repo.setLastExternalDeviceKey(external.key)
                            repo.setPreferredDeviceKey(external.key)
                            val ok = applyRouteSafely(
                                appContext,
                                controller,
                                external,
                                shouldApplyRoute,
                                prefs.commFallbackMode,
                                prefs.experimentalCellularOverride
                            )
                            MicWidgetUpdater.updateAll(
                                appContext,
                                MicWidgetUpdater.buildSnapshot(external, nextPolicy, externalDevices)
                            )
                            if (!ok) {
                                MicWidgetUpdater.openAppSafely(appContext)
                            }
                        }
                    }

                    MicWidgetUpdater.ACTION_TOGGLE_ROUTE -> {
                        val isCurrentlyExternal = current?.category?.isExternal == true
                        if (isCurrentlyExternal) {
                            repo.setLastExternalDeviceKey(current.key)
                            val target = phoneMic ?: devices.firstOrNull()
                            if (target != null) {
                                val nextPolicy = if (prefs.autoSwitchPolicy == AutoSwitchPolicy.PREFER_EXTERNAL) {
                                    AutoSwitchPolicy.FORCE_PHONE
                                } else {
                                    prefs.autoSwitchPolicy
                                }
                                repo.setAutoSwitchPolicy(nextPolicy)
                                repo.setPreferredDeviceKey(target.key)
                                val applied = applyRouteSafely(
                                    appContext,
                                    controller,
                                    target,
                                    shouldApplyRoute,
                                    prefs.commFallbackMode,
                                    prefs.experimentalCellularOverride
                                )
                                if (!applied && shouldApplyRoute) {
                                    MicRouteService.requestManualRetry(appContext)
                                }
                                MicWidgetUpdater.updateAll(
                                    appContext,
                                    MicWidgetUpdater.buildSnapshot(target, nextPolicy, externalDevices)
                                )
                            } else {
                                MicWidgetUpdater.openAppSafely(appContext)
                            }
                        } else {
                            val external = prefs.lastExternalDeviceKey?.let { key ->
                                externalDevices.firstOrNull { it.key == key }
                            } ?: externalDevices.firstOrNull()

                            if (external == null) {
                                MicWidgetUpdater.openAppSafely(appContext)
                                MicWidgetUpdater.updateAll(
                                    appContext,
                                    MicWidgetUpdater.buildSnapshot(current, prefs.autoSwitchPolicy, externalDevices)
                                )
                            } else {
                                val nextPolicy = if (prefs.autoSwitchPolicy == AutoSwitchPolicy.FORCE_PHONE) {
                                    AutoSwitchPolicy.MANUAL
                                } else {
                                    prefs.autoSwitchPolicy
                                }
                                repo.setAutoSwitchPolicy(nextPolicy)
                                repo.setLastExternalDeviceKey(external.key)
                                repo.setPreferredDeviceKey(external.key)
                                val ok = applyRouteSafely(
                                    appContext,
                                    controller,
                                    external,
                                    shouldApplyRoute,
                                    prefs.commFallbackMode,
                                    prefs.experimentalCellularOverride
                                )
                                MicWidgetUpdater.updateAll(
                                    appContext,
                                    MicWidgetUpdater.buildSnapshot(external, nextPolicy, externalDevices)
                                )
                                if (!ok) {
                                    MicWidgetUpdater.openAppSafely(appContext)
                                }
                            }
                        }
                    }

                    MicWidgetUpdater.ACTION_TOGGLE_LOCK -> {
                        val isLockedToPhone = current?.category == MicCategory.BUILT_IN &&
                            prefs.autoSwitchPolicy == AutoSwitchPolicy.FORCE_PHONE
                        if (isLockedToPhone) {
                            val nextPolicy = AutoSwitchPolicy.PREFER_EXTERNAL
                            repo.setAutoSwitchPolicy(nextPolicy)
                            val target = externalDevices.firstOrNull() ?: current
                            repo.setPreferredDeviceKey(target.key)
                            if (target.category.isExternal && shouldApplyRoute) {
                                applyRouteSafely(
                                    appContext,
                                    controller,
                                    target,
                                    shouldApplyRoute,
                                    prefs.commFallbackMode,
                                    prefs.experimentalCellularOverride
                                )
                            } else {
                                controller.clearCommunicationRoute(resetMute = false)
                            }
                            MicWidgetUpdater.updateAll(
                                appContext,
                                MicWidgetUpdater.buildSnapshot(target, nextPolicy, externalDevices)
                            )
                        } else {
                            val nextPolicy = AutoSwitchPolicy.FORCE_PHONE
                            if (current?.category?.isExternal == true) {
                                repo.setLastExternalDeviceKey(current.key)
                            }
                            repo.setAutoSwitchPolicy(nextPolicy)
                            val target = phoneMic ?: current
                            if (target != null) {
                                repo.setPreferredDeviceKey(target.key)
                                val applied = applyRouteSafely(
                                    appContext,
                                    controller,
                                    target,
                                    shouldApplyRoute,
                                    prefs.commFallbackMode,
                                    prefs.experimentalCellularOverride
                                )
                                if (!applied && shouldApplyRoute) {
                                    MicRouteService.requestManualRetry(appContext)
                                }
                            }
                            MicWidgetUpdater.updateAll(
                                appContext,
                                MicWidgetUpdater.buildSnapshot(target, nextPolicy, externalDevices)
                            )
                        }
                    }
                }
                MicQuickTileService.requestRefresh(appContext)
            } catch (_: Exception) {
                MicWidgetUpdater.openAppSafely(appContext)
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }

    private fun applyRouteSafely(
        context: Context,
        controller: AudioRouteController,
        device: MicDevice,
        lockCommRoute: Boolean,
        fallbackMode: com.example.model.CommFallbackMode,
        allowCellularOverride: Boolean
    ): Boolean {
        return try {
            val result = controller.applyCommunicationRoute(device, lockCommRoute, fallbackMode, allowCellularOverride)
            if (MicRouteService.isRunning.value) {
                runCatching { MicRouteService.startOrUpdate(context, device.name) }
            }
            result.success || !lockCommRoute
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            false
        }
    }
}
