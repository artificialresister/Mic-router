package com.example.ui.screens

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.MicDevice
import com.example.model.MicUiState
import com.example.ui.components.LiveStatusDot
import com.example.ui.components.MinimalMicRow
import com.example.ui.components.MinimalPermissionBanner
import com.example.ui.components.MinimalRouteToggle
import com.example.ui.components.MonochromeVuMeter
import com.example.ui.components.RoutingDialStage
import com.example.ui.components.SectionIndexHeader
import com.example.ui.theme.CrestBgDark
import com.example.ui.theme.StudioTheme

@Composable
fun RouteScreen(
    uiState: MicUiState,
    onSelectDevice: (MicDevice) -> Unit,
    onQuickPhone: () -> Unit,
    onQuickEarphones: () -> Unit,
    onToggleMonitor: () -> Unit,
    onToggleMute: () -> Unit,
    onRefreshDevices: () -> Unit,
    onOpenEchoTest: () -> Unit,
    onRequestRecordPermission: () -> Unit,
    onRequestBluetoothPermission: () -> Unit,
    onStartRouteKeeper: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val studio = StudioTheme.colors
    val context = LocalContext.current
    val selectedDevice = uiState.selectedDevice
    val firstExternal = uiState.externalMicDevices.firstOrNull()

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .testTag("route_list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Minimal Brand Wordmark Header with uploaded Marshal's Mic crest
            item(key = "brand_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(CrestBgDark)
                            .border(0.8.dp, studio.cardBorder, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_marshal_crest_clean),
                            contentDescription = stringResource(R.string.app_name),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(2.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.app_name).uppercase(),
                        style = MaterialTheme.typography.titleSmall.copy(letterSpacing = 2.0.sp),
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    LiveStatusDot(
                        label = when {
                            uiState.isMuted -> "MUTED"
                            uiState.isMonitoring -> "LIVE"
                            uiState.isRouteKeeperRunning -> "LOCKED"
                            else -> "STANDBY"
                        },
                        isActive = uiState.isMonitoring || uiState.isRouteKeeperRunning,
                        isAlert = uiState.isMuted
                    )
                    IconButton(
                        onClick = onRefreshDevices,
                        modifier = Modifier.testTag("refresh_devices_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.refresh_devices),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Signature Concentric Hardware Dial Centerpiece
            item(key = "routing_dial_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    RoutingDialStage(
                        device = selectedDevice,
                        meter = uiState.meter,
                        isMonitoring = uiState.isMonitoring,
                        isMuted = uiState.isMuted,
                        onTapDial = onToggleMonitor
                    )

                    Spacer(Modifier.height(18.dp))

                    Text(
                        text = selectedDevice?.name ?: "No Input Detected",
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = when {
                            uiState.isMonitoring -> "HARDWARE: ${(uiState.meter.routedDeviceName ?: "ACTIVE").uppercase()}"
                            uiState.lockCommRoute && uiState.activeCommDeviceName != null ->
                                "CALL ROUTE: ${uiState.activeCommDeviceName.uppercase()}"
                            else -> selectedDevice?.subtitle?.uppercase() ?: "READY"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // One-tap stark inverted Phone / Earphones switcher
            item(key = "quick_toggle") {
                MinimalRouteToggle(
                    isExternalSelected = uiState.isUsingExternalMic,
                    hasExternalConnected = firstExternal != null,
                    externalLabel = firstExternal?.let {
                        if (it.name.length > 13) "EARPHONES" else it.name
                    },
                    onSelectPhone = onQuickPhone,
                    onSelectExternal = onQuickEarphones
                )
            }

            // Actionable guidance when Phone Mic is chosen while earphones are still connected
            if (!uiState.isUsingExternalMic && firstExternal != null) {
                item(key = "call_routing_helper") {
                    val isBt = firstExternal.category == com.example.model.MicCategory.BLUETOOTH_SCO ||
                        firstExternal.category == com.example.model.MicCategory.BLE_HEADSET
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, studio.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (isBt) "CALLS & GAMES · BLUETOOTH" else "TYPE-C / WIRED EARPHONES",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isBt) {
                                    "Turn off \"Calls\" under your earphones in Bluetooth Settings to keep using Phone Mic. Note: forcing Phone Mic via Speaker/Earpiece also moves call audio off your headset."
                                } else {
                                    "Route Keeper re-applies Phone Mic when WhatsApp, BGMI, or Free Fire starts voice chat. On non-rooted Android, switching to Phone Mic via Speaker/Earpiece routes both mic and call audio to the phone — Android does not split earphone output with phone mic."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (!uiState.isRouteKeeperRunning && uiState.hasRecordPermission) {
                                    Button(
                                        onClick = onStartRouteKeeper,
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("start_keeper_from_route")
                                    ) {
                                        Text(
                                            text = "ENABLE KEEPER",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                                if (isBt) {
                                    OutlinedButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                            }
                                        },
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, studio.cardBorder),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = MaterialTheme.colorScheme.background,
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("open_bt_for_calls_button")
                                    ) {
                                        Text(
                                            text = "BT SETTINGS",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (uiState.onlyWhenEarphonesConnected && firstExternal == null) {
                item(key = "waiting_for_earphones") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, studio.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "STANDBY · EARPHONES ONLY",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Connect Type-C, wired, or Bluetooth earphones to activate mic control.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Minimal hairline live analyzer strip & primary controls
            item(key = "meter_strip") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SIGNAL MONITOR",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = when {
                                uiState.isMuted -> "MUTED"
                                uiState.isMonitoring -> "${"%.1f".format(uiState.meter.rmsDb)} dBFS"
                                else -> "— dBFS"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (uiState.isMuted || (uiState.meter.isClipping && uiState.isMonitoring)) {
                                studio.signalClip
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }

                    MonochromeVuMeter(
                        meter = uiState.meter,
                        isActive = uiState.isMonitoring,
                        isMuted = uiState.isMuted,
                        height = 20.dp,
                        bars = 38
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onToggleMonitor,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (uiState.isMonitoring) {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                contentColor = if (uiState.isMonitoring) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onPrimary
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("toggle_monitor_button")
                        ) {
                            Icon(
                                imageVector = if (uiState.isMonitoring) Icons.Rounded.Stop else Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (uiState.isMonitoring) "STOP MONITOR" else "START MONITOR",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        OutlinedButton(
                            onClick = onToggleMute,
                            shape = CircleShape,
                            border = BorderStroke(
                                1.dp,
                                if (uiState.isMuted) studio.signalClip else studio.cardBorder
                            ),
                            modifier = Modifier
                                .height(50.dp)
                                .testTag("toggle_mute_button")
                        ) {
                            Icon(
                                imageVector = if (uiState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = if (uiState.isMuted) studio.signalClip else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (uiState.isMuted) "UNMUTE" else "MUTE",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.isMuted) studio.signalClip else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (!uiState.hasRecordPermission) {
                item(key = "perm_record") {
                    MinimalPermissionBanner(
                        title = stringResource(R.string.permission_needed_title),
                        body = stringResource(R.string.permission_needed_body),
                        actionLabel = stringResource(R.string.grant_permission),
                        onGrantClick = onRequestRecordPermission
                    )
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !uiState.hasBluetoothPermission) {
                item(key = "perm_bt") {
                    MinimalPermissionBanner(
                        title = stringResource(R.string.bluetooth_permission_title),
                        body = stringResource(R.string.bluetooth_permission_body),
                        actionLabel = stringResource(R.string.grant_permission),
                        onGrantClick = onRequestBluetoothPermission
                    )
                }
            }

            // Detected Microphones Editorial List
            item(key = "inputs_section_header") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    Spacer(Modifier.height(2.dp))
                    SectionIndexHeader(
                        index = "01",
                        title = "INPUTS",
                        trailing = "${uiState.devices.size} DETECTED"
                    )
                }
            }

            if (uiState.devices.isEmpty()) {
                item(key = "empty_inputs") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.empty_inputs_title).uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.empty_inputs_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = uiState.devices,
                    key = { _, device -> device.key }
                ) { index, device ->
                    MinimalMicRow(
                        device = device,
                        isSelected = device.key == selectedDevice?.key,
                        showSpecs = uiState.showHardwareSpecs,
                        showDivider = index < uiState.devices.lastIndex,
                        onSelect = { onSelectDevice(device) },
                        modifier = Modifier.testTag("mic_device_card_${device.id}")
                    )
                }
            }

            // Minimal Echo Test Action Row
            item(key = "echo_link") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, studio.cardBorder),
                    onClick = onOpenEchoTest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_echo_test_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "02 / ECHO TEST",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "Record & compare phone vs earphone clarity",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Open Echo Test",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            item(key = "bottom_pad") {
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}
