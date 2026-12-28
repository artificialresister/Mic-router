package com.example.ui.screens

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.model.AutoSwitchPolicy
import com.example.model.CommFallbackMode
import com.example.model.MicUiState
import com.example.model.ThemePreference
import com.example.ui.components.ColorOsChecklistBlock
import com.example.ui.components.CommFallbackSelector
import com.example.ui.components.LiveDiagnosticsCard
import com.example.ui.components.SectionIndexHeader
import com.example.ui.theme.StudioTheme
import com.example.util.BatteryOptimizationHelper
import com.example.widget.MicWidgetUpdater

@Composable
fun SettingsScreen(
    uiState: MicUiState,
    onSelectPolicy: (AutoSwitchPolicy) -> Unit,
    onToggleLockCommRoute: (Boolean) -> Unit,
    onToggleExperimentalCellular: (Boolean) -> Unit,
    onSelectCommFallback: (CommFallbackMode) -> Unit,
    onToggleRecordingAlert: (Boolean) -> Unit,
    onToggleRouteKeeper: (Boolean) -> Unit,
    onSelectTheme: (ThemePreference) -> Unit,
    onToggleShowSpecs: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onRequestRecordPermission: () -> Unit,
    onRequestBluetoothPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestPhoneStatePermission: () -> Unit,
    onRefreshBatteryOptimization: () -> Unit,
    onSetBatteryReminderDismissed: (Boolean) -> Unit,
    onToggleOnlyWhenEarphones: (Boolean) -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onRunSelfTest: () -> Unit,
    onShowStatusMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val studio = StudioTheme.colors
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Refresh battery optimization state immediately when returning from Android Settings
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshBatteryOptimization()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .testTag("settings_list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "settings_header") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "RULES & THEME",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Configure automatic mic switching and monochrome appearance",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 01 / Routing Rule
            item(key = "policy_section") {
                Column {
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    Spacer(Modifier.height(12.dp))
                    SectionIndexHeader(index = "01", title = "ROUTING RULE")
                    Spacer(Modifier.height(6.dp))

                    MinimalPolicyRow(
                        title = stringResource(R.string.policy_prefer_external_title),
                        description = stringResource(R.string.policy_prefer_external_desc),
                        selected = uiState.autoSwitchPolicy == AutoSwitchPolicy.PREFER_EXTERNAL,
                        onClick = { onSelectPolicy(AutoSwitchPolicy.PREFER_EXTERNAL) },
                        modifier = Modifier.testTag("policy_prefer_external")
                    )
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    MinimalPolicyRow(
                        title = stringResource(R.string.policy_force_phone_title),
                        description = stringResource(R.string.policy_force_phone_desc),
                        selected = uiState.autoSwitchPolicy == AutoSwitchPolicy.FORCE_PHONE,
                        onClick = { onSelectPolicy(AutoSwitchPolicy.FORCE_PHONE) },
                        modifier = Modifier.testTag("policy_force_phone")
                    )
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    MinimalPolicyRow(
                        title = stringResource(R.string.policy_manual_title),
                        description = stringResource(R.string.policy_manual_desc),
                        selected = uiState.autoSwitchPolicy == AutoSwitchPolicy.MANUAL,
                        onClick = { onSelectPolicy(AutoSwitchPolicy.MANUAL) },
                        modifier = Modifier.testTag("policy_manual")
                    )
                }
            }

            // 02 / Theme (Special Pure Black vs Monochrome White)
            item(key = "theme_section") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    SectionIndexHeader(index = "02", title = "THEME", trailing = "SPECIAL BLACK")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MinimalThemeTile(
                            label = stringResource(R.string.theme_dark),
                            sublabel = "OLED #000",
                            selected = uiState.themePreference == ThemePreference.DARK,
                            onClick = { onSelectTheme(ThemePreference.DARK) },
                            modifier = Modifier.weight(1f)
                        )
                        MinimalThemeTile(
                            label = stringResource(R.string.theme_light),
                            sublabel = "B&W #FFF",
                            selected = uiState.themePreference == ThemePreference.LIGHT,
                            onClick = { onSelectTheme(ThemePreference.LIGHT) },
                            modifier = Modifier.weight(1f)
                        )
                        MinimalThemeTile(
                            label = stringResource(R.string.theme_system),
                            sublabel = "AUTO",
                            selected = uiState.themePreference == ThemePreference.SYSTEM,
                            onClick = { onSelectTheme(ThemePreference.SYSTEM) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 03 / System & Keeper
            item(key = "system_section") {
                Column {
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    Spacer(Modifier.height(12.dp))
                    SectionIndexHeader(index = "03", title = "SYSTEM & DISPLAY")
                    Spacer(Modifier.height(4.dp))

                    MinimalSwitchRow(
                        title = "Active only with earphones",
                        description = "Stay dormant until Type-C, wired, or Bluetooth earphones are connected.",
                        checked = uiState.onlyWhenEarphonesConnected,
                        onCheckedChange = onToggleOnlyWhenEarphones,
                        modifier = Modifier.testTag("switch_only_when_earphones")
                    )
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    MinimalSwitchRow(
                        title = stringResource(R.string.lock_comm_title),
                        description = stringResource(R.string.lock_comm_desc),
                        checked = uiState.lockCommRoute,
                        onCheckedChange = onToggleLockCommRoute,
                        modifier = Modifier.testTag("switch_lock_comm")
                    )
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    MinimalSwitchRow(
                        title = "Experimental cellular override",
                        description = "Off by default to prevent 0.3s call cutouts on ColorOS. Turn on only to test a single gentle try during cellular calls.",
                        checked = uiState.experimentalCellularOverride,
                        onCheckedChange = onToggleExperimentalCellular,
                        modifier = Modifier.testTag("switch_experimental_cellular")
                    )
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    CommFallbackSelector(
                        selectedMode = uiState.commFallbackMode,
                        onSelectMode = onSelectCommFallback
                    )
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    MinimalSwitchRow(
                        title = "Pop-up alert for other apps",
                        description = "Alert when Recorder, Camera, or a cellular call uses your Type-C mic.",
                        checked = uiState.recordingAlertEnabled,
                        onCheckedChange = onToggleRecordingAlert,
                        modifier = Modifier.testTag("switch_recording_alert")
                    )
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    MinimalSwitchRow(
                        title = stringResource(R.string.bg_keeper_title),
                        description = stringResource(R.string.bg_keeper_desc),
                        checked = uiState.isRouteKeeperRunning,
                        onCheckedChange = onToggleRouteKeeper,
                        modifier = Modifier.testTag("switch_route_keeper")
                    )
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    MinimalSwitchRow(
                        title = stringResource(R.string.show_specs_title),
                        description = stringResource(R.string.show_specs_desc),
                        checked = uiState.showHardwareSpecs,
                        onCheckedChange = onToggleShowSpecs,
                        modifier = Modifier.testTag("switch_show_specs")
                    )
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    MinimalSwitchRow(
                        title = stringResource(R.string.keep_screen_on_title),
                        description = stringResource(R.string.keep_screen_on_desc),
                        checked = uiState.keepScreenOn,
                        onCheckedChange = onToggleKeepScreenOn,
                        modifier = Modifier.testTag("switch_keep_screen_on")
                    )
                }
            }

            // 04 / Permissions & Shortcuts
            item(key = "permissions_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    Spacer(Modifier.height(4.dp))
                    SectionIndexHeader(index = "04", title = "PERMISSIONS")

                    MinimalPermissionRow(
                        title = stringResource(R.string.perm_record_title),
                        granted = uiState.hasRecordPermission,
                        optional = false,
                        onRequest = onRequestRecordPermission
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                        MinimalPermissionRow(
                            title = stringResource(R.string.perm_bt_title),
                            granted = uiState.hasBluetoothPermission,
                            optional = false,
                            onRequest = onRequestBluetoothPermission
                        )
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                        MinimalPermissionRow(
                            title = stringResource(R.string.perm_notif_title),
                            granted = uiState.hasNotificationPermission,
                            optional = true,
                            onRequest = onRequestNotificationPermission
                        )
                    }
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    MinimalPermissionRow(
                        title = stringResource(R.string.perm_phone_state_title),
                        granted = uiState.hasPhoneStatePermission,
                        optional = true,
                        onRequest = onRequestPhoneStatePermission
                    )
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    MinimalPermissionRow(
                        title = stringResource(R.string.perm_overlay_title),
                        granted = uiState.hasOverlayPermission,
                        optional = true,
                        onRequest = {
                            val opened = BatteryOptimizationHelper.openOverlaySettings(context)
                            if (!opened) {
                                onShowStatusMessage("Open Settings -> Apps -> Marshal's Mic -> Display over other apps.")
                            }
                        }
                    )

                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
                            },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, studio.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text("SOUND", style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = stringResource(R.string.open_sound_settings),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                            },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, studio.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text("BLUETOOTH", style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = stringResource(R.string.open_bt_settings),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            // 05 / Home Screen Widgets
            item(key = "widgets_section") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    Spacer(Modifier.height(2.dp))
                    SectionIndexHeader(index = "05", title = "HOME WIDGETS")
                    WidgetsPinCard(
                        onAddCompact = {
                            val ok = MicWidgetUpdater.requestPinCompact(context)
                            if (!ok) {
                                onShowStatusMessage(context.getString(R.string.widget_pin_unsupported))
                            }
                        },
                        onAddControl = {
                            val ok = MicWidgetUpdater.requestPinControl(context)
                            if (!ok) {
                                onShowStatusMessage(context.getString(R.string.widget_pin_unsupported))
                            }
                        }
                    )
                }
            }

            // 06 / Battery Optimization Helper
            item(key = "battery_section") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    Spacer(Modifier.height(2.dp))
                    SectionIndexHeader(index = "06", title = "BATTERY")
                    BatteryOptimizationCard(
                        isUnrestricted = uiState.isBatteryUnrestricted,
                        isDismissed = uiState.batteryReminderDismissed,
                        oemGuide = BatteryOptimizationHelper.manufacturerGuide(),
                        checklistSteps = BatteryOptimizationHelper.checklistSteps(),
                        isColorOsOrRealme = BatteryOptimizationHelper.isColorOsOrRealme(),
                        onOpenSettings = {
                            val opened = BatteryOptimizationHelper.openBatterySettings(context)
                            if (!opened) {
                                onShowStatusMessage(context.getString(R.string.battery_settings_open_error))
                            }
                        },
                        onDismissReminder = { onSetBatteryReminderDismissed(true) },
                        onResetReminder = { onSetBatteryReminderDismissed(false) }
                    )
                }
            }

            // 07 / Live Audio Diagnostics
            item(key = "diagnostics_section") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    Spacer(Modifier.height(2.dp))
                    SectionIndexHeader(index = "07", title = "DIAGNOSTICS")
                    LiveDiagnosticsCard(
                        diagnostics = uiState.diagnostics,
                        selfTestResult = uiState.selfTestResult,
                        onRefresh = onRefreshDiagnostics,
                        onRunSelfTest = onRunSelfTest
                    )
                }
            }

            // Minimal OS Routing Note
            item(key = "os_note") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, studio.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.os_note_title).uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.os_note_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item(key = "settings_bottom_pad") {
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun MinimalPolicyRow(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent
                )
                .border(
                    width = 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun MinimalThemeTile(
    label: String,
    sublabel: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val studio = StudioTheme.colors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else studio.cardBorder
        ),
        modifier = modifier
            .height(62.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = sublabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
private fun MinimalSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                uncheckedBorderColor = MaterialTheme.colorScheme.outline
            )
        )
    }
}

@Composable
private fun MinimalPermissionRow(
    title: String,
    granted: Boolean,
    optional: Boolean,
    onRequest: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (granted) {
            Text(
                text = "GRANTED",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        } else {
            TextButton(
                onClick = onRequest,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = if (optional) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier.height(48.dp)
            ) {
                Text(
                    text = if (optional) "ENABLE" else "ALLOW",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun WidgetsPinCard(
    onAddCompact: () -> Unit,
    onAddControl: () -> Unit
) {
    val cardColor = Color(0xFF141414)
    val borderColor = Color(0xFF2A2A2A)
    val white = Color(0xFFFFFFFF)
    val black = Color(0xFF080808)
    val secondary = Color(0xFF8E8E93)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Widgets,
                    contentDescription = null,
                    tint = white,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.widgets_section_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = white
                    )
                    Text(
                        text = stringResource(R.string.widgets_section_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = secondary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onAddCompact,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = white,
                        contentColor = black
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("add_widget_compact_button")
                ) {
                    Text(
                        text = stringResource(R.string.add_widget_compact).uppercase(),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                OutlinedButton(
                    onClick = onAddControl,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, borderColor),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = black,
                        contentColor = white
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("add_widget_control_button")
                ) {
                    Text(
                        text = stringResource(R.string.add_widget_control).uppercase(),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun BatteryOptimizationCard(
    isUnrestricted: Boolean,
    isDismissed: Boolean,
    oemGuide: String,
    checklistSteps: List<String>,
    isColorOsOrRealme: Boolean,
    onOpenSettings: () -> Unit,
    onDismissReminder: () -> Unit,
    onResetReminder: () -> Unit
) {
    val cardColor = Color(0xFF141414)
    val borderColor = Color(0xFF2A2A2A)
    val white = Color(0xFFFFFFFF)
    val black = Color(0xFF080808)
    val secondary = Color(0xFF8E8E93)

    if (isDismissed && !isUnrestricted) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cardColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.battery_reminder_hidden),
                    style = MaterialTheme.typography.bodySmall,
                    color = secondary
                )
                TextButton(
                    onClick = onResetReminder,
                    colors = ButtonDefaults.textButtonColors(contentColor = white),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("battery_reset_reminder_button")
                ) {
                    Text(
                        text = stringResource(R.string.battery_show_again).uppercase(),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cardColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("battery_optimization_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = white,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.battery_card_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = white
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = if (isUnrestricted) white else black,
                    border = if (isUnrestricted) null else BorderStroke(1.dp, borderColor),
                    modifier = Modifier.testTag("battery_status_badge")
                ) {
                    Text(
                        text = stringResource(
                            if (isUnrestricted) {
                                R.string.battery_badge_unrestricted
                            } else {
                                R.string.battery_badge_restricted
                            }
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isUnrestricted) black else white,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(
                        if (isUnrestricted) {
                            R.string.battery_desc_unrestricted
                        } else {
                            R.string.battery_desc_restricted
                        }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = white.copy(alpha = 0.9f)
                )
                Text(
                    text = oemGuide,
                    style = MaterialTheme.typography.labelSmall,
                    color = secondary
                )
            }

            ColorOsChecklistBlock(
                steps = checklistSteps,
                isColorOsOrRealme = isColorOsOrRealme
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isUnrestricted) {
                    OutlinedButton(
                        onClick = onOpenSettings,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, borderColor),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = black,
                            contentColor = white
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("battery_action_button")
                    ) {
                        Text(
                            text = stringResource(R.string.battery_btn_settings),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                } else {
                    Button(
                        onClick = onOpenSettings,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = white,
                            contentColor = black
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("battery_action_button")
                    ) {
                        Text(
                            text = stringResource(R.string.battery_btn_unrestricted),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = onDismissReminder,
                        colors = ButtonDefaults.textButtonColors(contentColor = secondary),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("battery_dismiss_button")
                    ) {
                        Text(
                            text = stringResource(R.string.battery_dont_remind),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}

