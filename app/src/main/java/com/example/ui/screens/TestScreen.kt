package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AudioCaptureProfile
import com.example.model.EchoCaptureSummary
import com.example.model.EchoTestState
import com.example.model.MicUiState
import com.example.ui.components.LiveStatusDot
import com.example.ui.components.MinimalPermissionBanner
import com.example.ui.components.MonochromeVuMeter
import com.example.ui.components.MonochromeWaveformCanvas
import com.example.ui.components.SectionIndexHeader
import com.example.ui.theme.StudioTheme

@Composable
fun TestScreen(
    uiState: MicUiState,
    onToggleMonitor: () -> Unit,
    onToggleMute: () -> Unit,
    onResetPeak: () -> Unit,
    onToggleEchoRecord: () -> Unit,
    onToggleEchoPlay: () -> Unit,
    onClearEchoClip: () -> Unit,
    onSelectProfile: (AudioCaptureProfile) -> Unit,
    onRequestRecordPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val studio = StudioTheme.colors
    val isRecordingEcho = uiState.echoState == EchoTestState.RECORDING
    val isPlayingEcho = uiState.echoState == EchoTestState.PLAYING

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item(key = "test_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "ANALYZER & ECHO",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = (uiState.selectedDevice?.name ?: "NO INPUT").uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LiveStatusDot(
                        label = when {
                            isRecordingEcho -> "REC"
                            isPlayingEcho -> "PLAY"
                            uiState.meter.isClipping && uiState.isMonitoring -> "CLIP"
                            uiState.isMonitoring -> "LIVE"
                            else -> "IDLE"
                        },
                        isActive = uiState.isMonitoring || isPlayingEcho,
                        isAlert = isRecordingEcho || uiState.isMuted || (uiState.meter.isClipping && uiState.isMonitoring)
                    )
                }
            }

            if (!uiState.hasRecordPermission) {
                item(key = "test_perm") {
                    MinimalPermissionBanner(
                        title = stringResource(R.string.permission_needed_title),
                        body = stringResource(R.string.permission_needed_body),
                        actionLabel = stringResource(R.string.grant_permission),
                        onGrantClick = onRequestRecordPermission
                    )
                }
            }

            // Minimalist Giant dBFS Analyzer
            item(key = "analyzer_stage") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "INPUT LEVEL",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (uiState.isMonitoring && !uiState.isMuted) {
                                        "%.1f".format(uiState.meter.rmsDb)
                                    } else {
                                        "-∞"
                                    },
                                    style = MaterialTheme.typography.displayLarge,
                                    color = if (uiState.isMuted || (uiState.meter.isClipping && uiState.isMonitoring)) {
                                        studio.signalClip
                                    } else {
                                        MaterialTheme.colorScheme.onBackground
                                    }
                                )
                                Text(
                                    text = "dBFS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 11.dp)
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, studio.cardBorder),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onResetPeak)
                                .testTag("reset_peak_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "PEAK",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = if (uiState.isMonitoring) {
                                            "${"%.1f".format(uiState.meter.peakHoldDb)}"
                                        } else "—",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (uiState.meter.peakHoldDb >= -1f && uiState.isMonitoring) {
                                            studio.signalClip
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.RestartAlt,
                                    contentDescription = stringResource(R.string.reset_peak),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    MonochromeWaveformCanvas(
                        waveform = uiState.meter.waveform,
                        isActive = uiState.isMonitoring,
                        isMuted = uiState.isMuted,
                        height = 98.dp
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MonochromeVuMeter(
                            meter = uiState.meter,
                            isActive = uiState.isMonitoring,
                            isMuted = uiState.isMuted,
                            height = 18.dp,
                            bars = 42
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            listOf("-60", "-40", "-20", "-6", "0 dB").forEach { mark ->
                                Text(
                                    text = mark,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (uiState.isMonitoring) {
                                "VERIFIED: ${(uiState.meter.routedDeviceName ?: "ACTIVE").uppercase()}"
                            } else {
                                "START METER TO VERIFY ROUTE"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${uiState.meter.activeSampleRateHz / 1000} kHz · ${uiState.audioProfile.shortLabel.uppercase()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onToggleMonitor,
                            enabled = !isPlayingEcho,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (uiState.isMonitoring && !isRecordingEcho) {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                contentColor = if (uiState.isMonitoring && !isRecordingEcho) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onPrimary
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("test_toggle_monitor_button")
                        ) {
                            Icon(
                                imageVector = if (uiState.isMonitoring && !isRecordingEcho) Icons.Rounded.Stop else Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (uiState.isMonitoring && !isRecordingEcho) "STOP METER" else "START METER",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        OutlinedButton(
                            onClick = onToggleMute,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, if (uiState.isMuted) studio.signalClip else studio.cardBorder),
                            modifier = Modifier.height(50.dp)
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

            // Echo Test Section
            item(key = "echo_section") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SectionIndexHeader(
                            index = "01",
                            title = "ECHO TEST",
                            trailing = if (uiState.hasRecordedClip) {
                                "${"%.1f".format(uiState.echoDurationSec)}S CLIP"
                            } else "MAX 10S",
                            modifier = Modifier.weight(1f)
                        )
                        if (uiState.hasRecordedClip && uiState.echoState == EchoTestState.IDLE) {
                            IconButton(
                                onClick = onClearEchoClip,
                                modifier = Modifier.testTag("clear_echo_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.echo_clear),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.echo_test_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (isRecordingEcho || isPlayingEcho || uiState.hasRecordedClip) {
                        LinearProgressIndicator(
                            progress = {
                                if (isRecordingEcho || isPlayingEcho) uiState.echoProgress else 1f
                            },
                            color = if (isRecordingEcho) studio.signalClip else MaterialTheme.colorScheme.primary,
                            trackColor = studio.meterTrack,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onToggleEchoRecord,
                            enabled = !isPlayingEcho,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRecordingEcho) studio.signalClip else MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = if (isRecordingEcho) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("echo_record_button")
                        ) {
                            Icon(
                                imageVector = if (isRecordingEcho) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                                contentDescription = null,
                                tint = if (isRecordingEcho) MaterialTheme.colorScheme.onError else studio.signalClip,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isRecordingEcho) "STOP REC" else "RECORD",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        OutlinedButton(
                            onClick = onToggleEchoPlay,
                            enabled = uiState.hasRecordedClip && !isRecordingEcho,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, studio.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("echo_play_button")
                        ) {
                            Icon(
                                imageVector = if (isPlayingEcho) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isPlayingEcho) "STOP" else "PLAY CLIP",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }

            // Capture Profile Grid
            item(key = "profile_section") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    SectionIndexHeader(index = "02", title = "CAPTURE PROFILE")
                    val rows = AudioCaptureProfile.entries.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows.forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { profile ->
                                    val selected = profile == uiState.audioProfile
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        },
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else studio.cardBorder
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { onSelectProfile(profile) }
                                            .testTag("profile_${profile.storageKey}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = profile.shortLabel.uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f)
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                            Text(
                                                text = profile.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.onPrimary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Recent Captures Ledger
            item(key = "history_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
                    SectionIndexHeader(
                        index = "03",
                        title = "RECENT CAPTURES",
                        trailing = "${uiState.echoHistory.size}"
                    )
                }
            }

            if (uiState.echoHistory.isEmpty()) {
                item(key = "history_empty") {
                    Text(
                        text = stringResource(R.string.recent_captures_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            } else {
                itemsIndexed(
                    items = uiState.echoHistory,
                    key = { _, item -> item.id }
                ) { index, summary ->
                    EchoLedgerRow(
                        summary = summary,
                        showDivider = index < uiState.echoHistory.lastIndex
                    )
                }
            }

            item(key = "test_bottom_pad") {
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun EchoLedgerRow(
    summary: EchoCaptureSummary,
    showDivider: Boolean
) {
    val studio = StudioTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = summary.micName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${summary.verifiedHardwareName.uppercase()} · ${"%.1f".format(summary.durationSec)}S · ${summary.sampleRateHz / 1000} KHZ",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${"%.1f".format(summary.avgDb)} dB",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "PK ${"%.1f".format(summary.peakDb)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (summary.peakDb >= -1f) studio.signalClip else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
        }
    }
}
