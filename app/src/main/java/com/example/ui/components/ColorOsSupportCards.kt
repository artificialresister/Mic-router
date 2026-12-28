package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.AudioDiagnostics
import com.example.model.CommFallbackMode
import com.example.model.RouteSelfTestResult
import com.example.ui.theme.StudioTheme

@Composable
fun CommFallbackSelector(
    selectedMode: CommFallbackMode,
    onSelectMode: (CommFallbackMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val studio = StudioTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Call / game Phone Mic fallback",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Speaker First uses the strongest Phone Mic lock in WhatsApp, BGMI, and Free Fire; Earpiece First is quieter. Both move call audio off earphones on non-rooted Android.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CommFallbackMode.entries.forEach { mode ->
                val active = mode == selectedMode
                if (active) {
                    Button(
                        onClick = { onSelectMode(mode) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("fallback_${mode.storageKey}")
                    ) {
                        Text(
                            text = mode.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = { onSelectMode(mode) },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, studio.cardBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("fallback_${mode.storageKey}")
                    ) {
                        Text(
                            text = mode.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ColorOsChecklistBlock(
    steps: List<String>,
    isColorOsOrRealme: Boolean,
    modifier: Modifier = Modifier
) {
    val studio = StudioTheme.colors
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, studio.cardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = if (isColorOsOrRealme) "REALME / COLOROS CHECKLIST" else "BACKGROUND CHECKLIST",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            steps.forEachIndexed { idx, step ->
                Text(
                    text = "${idx + 1}. $step",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun LiveDiagnosticsCard(
    diagnostics: AudioDiagnostics,
    selfTestResult: RouteSelfTestResult? = null,
    onRefresh: () -> Unit,
    onRunSelfTest: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val studio = StudioTheme.colors
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, studio.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("live_diagnostics_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Live Audio Diagnostics",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                OutlinedButton(
                    onClick = onRefresh,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, studio.cardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("refresh_diagnostics_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh diagnostics",
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "REFRESH",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            HorizontalDivider(thickness = 0.6.dp, color = studio.cardBorder)

            DiagnosticRow("Device", diagnostics.deviceSummary.ifBlank { "Unknown" })
            DiagnosticRow("Audio Mode", diagnostics.audioModeLabel)
            DiagnosticRow("Active Call Route", diagnostics.activeCommRouteLabel)
            DiagnosticRow("Guard Status", diagnostics.lastEnforcementStatus)
            if (diagnostics.voipSupportSummary.isNotBlank()) {
                DiagnosticRow("Headset Type", diagnostics.voipSupportSummary)
            }
            DiagnosticRow(
                "Available Routes",
                if (diagnostics.availableCommDevices.isEmpty()) "None reported"
                else diagnostics.availableCommDevices.joinToString(" · ")
            )
            DiagnosticRow(
                "Inputs",
                if (diagnostics.inputDevices.isEmpty()) "None reported"
                else diagnostics.inputDevices.joinToString(" · ")
            )
            DiagnosticRow(
                "Outputs",
                if (diagnostics.availableOutputDevices.isEmpty()) "None reported"
                else diagnostics.availableOutputDevices.joinToString(" · ")
            )
            DiagnosticRow(
                "Other App Recording",
                diagnostics.otherAppRecordingLabel,
                highlight = diagnostics.isOtherAppRecordingExternal
            )

            Button(
                onClick = onRunSelfTest,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("run_self_test_button")
            ) {
                Text(
                    text = "RUN LIVE ROUTE SELF-TEST",
                    style = MaterialTheme.typography.labelSmall
                )
            }

            if (selfTestResult != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(
                        1.dp,
                        if (selfTestResult.passed) MaterialTheme.colorScheme.primary else studio.cardBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("self_test_result_card")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (selfTestResult.passed) "SELF-TEST · OK" else "SELF-TEST · NOTICE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = selfTestResult.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f)
                        )
                        selfTestResult.details.forEach { line ->
                            Text(
                                text = "• $line",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Honest app compatibility matrix
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, studio.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "APP SUPPORT MATRIX",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    DiagnosticRow("WhatsApp / VoIP", "Guarded Speaker/Earpiece switch (moves audio off earphones)")
                    DiagnosticRow("BGMI / Free Fire", "Guarded voice-chat route + stream detection")
                    DiagnosticRow("Cellular Calls", "Protected by dialer — tap Speaker on call screen")
                    DiagnosticRow("Recorder / Camera", "OS blocks hijacking — alert pop-up shown")
                }
            }

            if (diagnostics.eventLog.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, studio.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("diagnostics_event_log")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "LIVE EVENT LOG",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        diagnostics.eventLog.forEach { entry ->
                            Text(
                                text = entry,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Text(
                text = if (diagnostics.isColorOsOrRealme) {
                    "Tip for Realme / ColorOS + Type-C earphones: Standard Android treats USB-C headsets with an inline mic as one combined device (no OS split between earphone audio and Phone Mic). For guaranteed split audio in ALL apps (calls, WhatsApp, BGMI, Free Fire, Recorder), use audio-only earphones or a DAC adapter without a mic line."
                } else {
                    "Android couples speaker + mic on USB-C headsets with inline mics. Audio-only earphones or adapters without a mic line automatically force Phone Mic across all apps."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    value: String,
    highlight: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(126.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = if (highlight) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
            },
            modifier = Modifier.weight(1f)
        )
    }
}
