package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.MicUiState
import com.example.model.RouteTab
import com.example.ui.MicSwitchViewModel
import com.example.ui.screens.RouteScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TestScreen
import com.example.ui.theme.MicSwitchTheme
import com.example.ui.theme.StudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MicSwitchViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            DisposableEffect(uiState.keepScreenOn, uiState.isMonitoring) {
                if (uiState.keepScreenOn && uiState.isMonitoring) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            MicSwitchTheme(themePreference = uiState.themePreference) {
                MarshalsMicApp(
                    uiState = uiState,
                    viewModel = viewModel
                )
            }
        }
    }
}

@Composable
private fun MarshalsMicApp(
    uiState: MicUiState,
    viewModel: MicSwitchViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }

    val recordPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.onPermissionsUpdated()
    }

    val bluetoothPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.onPermissionsUpdated()
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.onPermissionsUpdated()
    }

    val phoneStatePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.onPermissionsUpdated()
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.onPermissionsUpdated()
                viewModel.refreshBatteryOptimization()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    BackHandler(enabled = uiState.selectedTab != RouteTab.ROUTE) {
        viewModel.selectTab(RouteTab.ROUTE)
    }

    LaunchedEffect(uiState.statusBanner) {
        val message = uiState.statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.dismissBanner()
    }

    LaunchedEffect(uiState.errorMessage) {
        val err = uiState.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(err)
        viewModel.dismissError()
    }

    val requestRecord = { recordPermLauncher.launch(Manifest.permission.RECORD_AUDIO) }
    val requestBluetooth = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            bluetoothPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }
    val requestNotification = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val requestPhoneState = {
        phoneStatePermLauncher.launch(Manifest.permission.READ_PHONE_STATE)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    MinimalBottomBar(
                        selectedTab = uiState.selectedTab,
                        onSelectTab = viewModel::selectTab
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    MinimalNavigationRail(
                        selectedTab = uiState.selectedTab,
                        onSelectTab = viewModel::selectTab
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    Crossfade(
                        targetState = uiState.selectedTab,
                        animationSpec = tween(durationMillis = 160),
                        label = "tabTransition"
                    ) { tab ->
                        when (tab) {
                            RouteTab.ROUTE -> RouteScreen(
                                uiState = uiState,
                                onSelectDevice = viewModel::selectDevice,
                                onQuickPhone = viewModel::quickSelectPhoneMic,
                                onQuickEarphones = viewModel::quickSelectEarphones,
                                onToggleMonitor = viewModel::toggleMonitoring,
                                onToggleMute = viewModel::toggleMute,
                                onRefreshDevices = viewModel::refreshDevices,
                                onOpenEchoTest = { viewModel.selectTab(RouteTab.TEST) },
                                onRequestRecordPermission = requestRecord,
                                onRequestBluetoothPermission = requestBluetooth,
                                onStartRouteKeeper = { viewModel.toggleRouteKeeper(true) }
                            )
                            RouteTab.TEST -> TestScreen(
                                uiState = uiState,
                                onToggleMonitor = viewModel::toggleMonitoring,
                                onToggleMute = viewModel::toggleMute,
                                onResetPeak = viewModel::resetPeakHold,
                                onToggleEchoRecord = viewModel::toggleEchoRecording,
                                onToggleEchoPlay = viewModel::toggleEchoPlayback,
                                onClearEchoClip = viewModel::clearEchoClip,
                                onSelectProfile = viewModel::setAudioProfile,
                                onRequestRecordPermission = requestRecord
                            )
                            RouteTab.SETTINGS -> SettingsScreen(
                                uiState = uiState,
                                onSelectPolicy = viewModel::setAutoSwitchPolicy,
                                onToggleLockCommRoute = viewModel::setLockCommRoute,
                                onToggleExperimentalCellular = viewModel::setExperimentalCellularOverride,
                                onSelectCommFallback = viewModel::setCommFallbackMode,
                                onToggleRecordingAlert = viewModel::setRecordingAlertEnabled,
                                onToggleRouteKeeper = viewModel::toggleRouteKeeper,
                                onSelectTheme = viewModel::setThemePreference,
                                onToggleShowSpecs = viewModel::setShowHardwareSpecs,
                                onToggleKeepScreenOn = viewModel::setKeepScreenOn,
                                onRequestRecordPermission = requestRecord,
                                onRequestBluetoothPermission = requestBluetooth,
                                onRequestNotificationPermission = requestNotification,
                                onRequestPhoneStatePermission = requestPhoneState,
                                onRefreshBatteryOptimization = viewModel::refreshBatteryOptimization,
                                onSetBatteryReminderDismissed = viewModel::setBatteryReminderDismissed,
                                onToggleOnlyWhenEarphones = viewModel::setOnlyWhenEarphonesConnected,
                                onRefreshDiagnostics = viewModel::refreshDiagnostics,
                                onRunSelfTest = viewModel::runRouteSelfTest,
                                onShowStatusMessage = viewModel::showStatusMessage
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalBottomBar(
    selectedTab: RouteTab,
    onSelectTab: (RouteTab) -> Unit
) {
    val studio = StudioTheme.colors
    Column {
        HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp
        ) {
            val items = listOf(
                Triple(RouteTab.ROUTE, R.string.nav_route, Icons.Rounded.Mic to Icons.Outlined.Mic),
                Triple(RouteTab.TEST, R.string.nav_test, Icons.Rounded.GraphicEq to Icons.Outlined.GraphicEq),
                Triple(RouteTab.SETTINGS, R.string.nav_settings, Icons.Rounded.Tune to Icons.Outlined.Tune)
            )
            items.forEach { (tab, labelRes, iconPair) ->
                val selected = tab == selectedTab
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(tab) },
                    icon = {
                        Icon(
                            imageVector = if (selected) iconPair.first else iconPair.second,
                            contentDescription = stringResource(labelRes)
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(labelRes).uppercase(),
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                        selectedTextColor = MaterialTheme.colorScheme.onBackground,
                        indicatorColor = MaterialTheme.colorScheme.primary,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                )
            }
        }
    }
}

@Composable
private fun MinimalNavigationRail(
    selectedTab: RouteTab,
    onSelectTab: (RouteTab) -> Unit
) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.background
    ) {
        val items = listOf(
            Triple(RouteTab.ROUTE, R.string.nav_route, Icons.Rounded.Mic to Icons.Outlined.Mic),
            Triple(RouteTab.TEST, R.string.nav_test, Icons.Rounded.GraphicEq to Icons.Outlined.GraphicEq),
            Triple(RouteTab.SETTINGS, R.string.nav_settings, Icons.Rounded.Tune to Icons.Outlined.Tune)
        )
        items.forEach { (tab, labelRes, iconPair) ->
            val selected = tab == selectedTab
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                icon = {
                    Icon(
                        imageVector = if (selected) iconPair.first else iconPair.second,
                        contentDescription = stringResource(labelRes)
                    )
                },
                label = { Text(stringResource(labelRes).uppercase()) },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                    selectedTextColor = MaterialTheme.colorScheme.onBackground,
                    indicatorColor = MaterialTheme.colorScheme.primary,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}
