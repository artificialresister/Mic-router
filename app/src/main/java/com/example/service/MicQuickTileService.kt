package com.example.service

import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.audio.AudioRouteController
import com.example.data.MicPreferencesRepository
import com.example.model.AutoSwitchPolicy
import com.example.model.MicCategory
import com.example.widget.MicWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Quick Settings Tile so users can lock Phone Mic <-> Earphones directly from
 * the ColorOS notification shade inside BGMI, Free Fire, WhatsApp, or calls.
 */
class MicQuickTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        val appContext = applicationContext
        tileScope.launch {
            runCatching {
                val repo = MicPreferencesRepository(appContext)
                val prefs = repo.preferences.first()
                val controller = AudioRouteController.getInstance(appContext)
                controller.refreshDevices()
                val devices = controller.devices.value
                val externals = devices.filter { it.category.isExternal }
                val phoneMic = devices.firstOrNull { it.category == MicCategory.BUILT_IN }
                val isCurrentlyLockedPhone = prefs.autoSwitchPolicy == AutoSwitchPolicy.FORCE_PHONE

                val nextPolicy = if (isCurrentlyLockedPhone) {
                    AutoSwitchPolicy.PREFER_EXTERNAL
                } else {
                    AutoSwitchPolicy.FORCE_PHONE
                }
                repo.setAutoSwitchPolicy(nextPolicy)

                val target = if (nextPolicy == AutoSwitchPolicy.FORCE_PHONE) {
                    phoneMic ?: devices.firstOrNull()
                } else {
                    externals.firstOrNull() ?: phoneMic ?: devices.firstOrNull()
                }

                if (nextPolicy == AutoSwitchPolicy.FORCE_PHONE && target != null) {
                    repo.setPreferredDeviceKey(target.key)
                    val shouldApply = prefs.lockCommRoute &&
                        (!prefs.onlyWhenEarphonesConnected || externals.isNotEmpty())
                    val result = controller.applyCommunicationRoute(
                        target,
                        shouldApply,
                        prefs.commFallbackMode,
                        prefs.experimentalCellularOverride
                    )
                    if (!result.success && shouldApply) {
                        MicRouteService.requestManualRetry(appContext)
                    }
                } else {
                    if (target != null) repo.setPreferredDeviceKey(target.key)
                    controller.clearCommunicationRoute(resetMute = false)
                }

                MicWidgetUpdater.updateAll(
                    appContext,
                    MicWidgetUpdater.buildSnapshot(
                        selectedDevice = target,
                        autoSwitchPolicy = nextPolicy,
                        externalDevices = externals
                    )
                )
                withContext(Dispatchers.Main) {
                    updateTileUi(
                        lockedToPhone = nextPolicy == AutoSwitchPolicy.FORCE_PHONE,
                        hasExternal = externals.isNotEmpty(),
                        onlyWithEarphones = prefs.onlyWhenEarphonesConnected
                    )
                }
            }
        }
    }

    private fun refreshTileState() {
        val appContext = applicationContext
        tileScope.launch {
            runCatching {
                val prefs = MicPreferencesRepository(appContext).preferences.first()
                val controller = AudioRouteController.getInstance(appContext)
                controller.refreshDevices()
                val hasExternal = controller.devices.value.any { it.category.isExternal }
                withContext(Dispatchers.Main) {
                    updateTileUi(
                        lockedToPhone = prefs.autoSwitchPolicy == AutoSwitchPolicy.FORCE_PHONE,
                        hasExternal = hasExternal,
                        onlyWithEarphones = prefs.onlyWhenEarphonesConnected
                    )
                }
            }
        }
    }

    private fun updateTileUi(
        lockedToPhone: Boolean,
        hasExternal: Boolean,
        onlyWithEarphones: Boolean
    ) {
        val tile = qsTile ?: return
        tile.label = "Marshal's Mic"
        when {
            onlyWithEarphones && !hasExternal -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = if (lockedToPhone) "Armed · Standby" else "Standby"
                }
            }
            lockedToPhone -> {
                tile.state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Phone Locked"
                }
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = "Earphones"
                }
            }
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }

    companion object {
        fun requestRefresh(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching {
                    requestListeningState(
                        context,
                        android.content.ComponentName(context, MicQuickTileService::class.java)
                    )
                }
            }
        }
    }
}
