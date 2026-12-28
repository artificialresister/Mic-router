package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicExternalOn
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.MeterSnapshot
import com.example.model.MicCategory
import com.example.model.MicDevice
import com.example.ui.theme.StudioTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun iconForCategory(category: MicCategory): ImageVector = when (category) {
    MicCategory.BUILT_IN -> Icons.Rounded.Smartphone
    MicCategory.WIRED_HEADSET -> Icons.Rounded.HeadsetMic
    MicCategory.BLUETOOTH_SCO -> Icons.Rounded.BluetoothAudio
    MicCategory.BLE_HEADSET -> Icons.Rounded.Headphones
    MicCategory.USB -> Icons.Rounded.Usb
    MicCategory.OTHER -> Icons.Rounded.MicExternalOn
}

fun shortBadgeForCategory(category: MicCategory): String = when (category) {
    MicCategory.BUILT_IN -> "BUILT-IN"
    MicCategory.WIRED_HEADSET -> "WIRED"
    MicCategory.BLUETOOTH_SCO -> "BT HFP"
    MicCategory.BLE_HEADSET -> "LE AUDIO"
    MicCategory.USB -> "USB"
    MicCategory.OTHER -> "AUX"
}

@Composable
fun SectionIndexHeader(
    index: String,
    title: String,
    trailing: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = index,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "/",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (trailing != null) {
            Text(
                text = trailing.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun LiveStatusDot(
    label: String,
    isActive: Boolean,
    isAlert: Boolean = false,
    modifier: Modifier = Modifier
) {
    val studio = StudioTheme.colors
    val dotColor = when {
        isAlert -> studio.signalClip
        isActive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    }

    val pulseTransition = rememberInfiniteTransition(label = "monoPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(950, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "monoPulseAlpha"
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .alpha(if (isActive || isAlert) pulseAlpha else 1f)
                .background(dotColor, CircleShape)
        )
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = if (isAlert) studio.signalClip else MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Minimalist concentric hardware routing dial with 60 radial hairline ticks
 * responding in real time to live microphone amplitude.
 */
@Composable
fun RoutingDialStage(
    device: MicDevice?,
    meter: MeterSnapshot,
    isMonitoring: Boolean,
    isMuted: Boolean,
    onTapDial: () -> Unit,
    modifier: Modifier = Modifier
) {
    val studio = StudioTheme.colors
    val animatedLevel by animateFloatAsState(
        targetValue = if (isMonitoring && !isMuted) meter.normalizedLevel else 0f,
        animationSpec = tween(durationMillis = 70),
        label = "dialLevel"
    )
    val primaryColor = MaterialTheme.colorScheme.primary
    val inactiveTickColor = studio.hairline
    val innerRingColor = if (isMonitoring && !isMuted) primaryColor.copy(alpha = 0.4f) else studio.hairline
    val clipColor = studio.signalClip

    Box(
        modifier = modifier
            .size(214.dp)
            .clip(CircleShape)
            .clickable(onClick = onTapDial)
            .testTag("routing_dial_stage"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerR = size.minDimension / 2f - 4.dp.toPx()
            val tickBaseR = outerR - 12.dp.toPx()
            val tickCount = 60

            // Radial hairline ticks
            for (i in 0 until tickCount) {
                val angleDeg = -90.0 + (360.0 / tickCount) * i
                val rad = angleDeg * (PI / 180.0)
                val cosA = cos(rad).toFloat()
                val sinA = sin(rad).toFloat()

                val isQuarter = i % 15 == 0
                val threshold = i.toFloat() / tickCount.toFloat()
                val waveBoost = if (isMonitoring && !isMuted) {
                    (animatedLevel * 1.15f - kotlin.math.abs(threshold - 0.5f) * 0.25f).coerceIn(0f, 1f)
                } else {
                    0f
                }

                val isLit = isMonitoring && !isMuted && (i <= (animatedLevel * tickCount).toInt())
                val tickLength = when {
                    isLit -> (9.dp.toPx() + 6.dp.toPx() * waveBoost)
                    isQuarter -> 10.dp.toPx()
                    else -> 5.dp.toPx()
                }

                val color = when {
                    isMuted && isQuarter -> clipColor
                    isLit && meter.isClipping && i > tickCount * 0.85 -> clipColor
                    isLit -> primaryColor
                    isQuarter -> primaryColor.copy(alpha = 0.45f)
                    else -> inactiveTickColor
                }

                val start = Offset(
                    center.x + (tickBaseR - tickLength * 0.2f) * cosA,
                    center.y + (tickBaseR - tickLength * 0.2f) * sinA
                )
                val end = Offset(
                    center.x + (tickBaseR + tickLength) * cosA,
                    center.y + (tickBaseR + tickLength) * sinA
                )
                drawLine(
                    color = color,
                    start = start,
                    end = end,
                    strokeWidth = if (isQuarter || isLit) 1.8.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Inner architectural ring
            drawCircle(
                color = innerRingColor,
                radius = tickBaseR - 14.dp.toPx(),
                center = center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
            )
        }

        // Tactile inverted core disc
        val coreBg by animateColorAsState(
            targetValue = when {
                isMuted -> studio.signalClipContainer
                isMonitoring -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            },
            label = "coreBg"
        )
        val coreInk by animateColorAsState(
            targetValue = when {
                isMuted -> studio.signalClip
                isMonitoring -> MaterialTheme.colorScheme.onPrimary
                else -> MaterialTheme.colorScheme.onSurface
            },
            label = "coreInk"
        )

        Column(
            modifier = Modifier
                .size(126.dp)
                .clip(CircleShape)
                .background(coreBg)
                .border(
                    width = 1.dp,
                    color = if (isMuted) studio.signalClip else if (isMonitoring) Color.Transparent else studio.cardBorder,
                    shape = CircleShape
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = when {
                    isMuted -> Icons.Rounded.MicOff
                    device != null -> iconForCategory(device.category)
                    else -> Icons.Rounded.Mic
                },
                contentDescription = device?.name ?: "Microphone",
                tint = coreInk,
                modifier = Modifier.size(34.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = when {
                    isMuted -> "MUTED"
                    isMonitoring -> "${"%.0f".format(meter.rmsDb)} dB"
                    else -> "TAP LIVE"
                },
                style = MaterialTheme.typography.labelMedium,
                color = coreInk
            )
        }
    }
}

/**
 * Stark inverted black-and-white segmented toggle for Phone Mic vs Earphones.
 */
@Composable
fun MinimalRouteToggle(
    isExternalSelected: Boolean,
    hasExternalConnected: Boolean,
    externalLabel: String?,
    onSelectPhone: () -> Unit,
    onSelectExternal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val studio = StudioTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .border(1.dp, studio.cardBorder, CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .padding(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MinimalToggleSegment(
                label = "PHONE MIC",
                icon = Icons.Rounded.Smartphone,
                selected = !isExternalSelected,
                mutedVisual = false,
                onClick = onSelectPhone,
                modifier = Modifier
                    .weight(1f)
                    .testTag("quick_switch_phone")
            )
            MinimalToggleSegment(
                label = (externalLabel ?: "EARPHONES").uppercase(),
                icon = Icons.Rounded.HeadsetMic,
                selected = isExternalSelected && hasExternalConnected,
                mutedVisual = !hasExternalConnected,
                onClick = onSelectExternal,
                modifier = Modifier
                    .weight(1f)
                    .testTag("quick_switch_earphones")
            )
        }
    }
}

@Composable
private fun MinimalToggleSegment(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    mutedVisual: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "minSegBg"
    )
    val inkColor by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.onPrimary
            mutedVisual -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            else -> MaterialTheme.colorScheme.onSurface
        },
        label = "minSegInk"
    )

    Row(
        modifier = modifier
            .height(50.dp)
            .clip(CircleShape)
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = inkColor,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = inkColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Precision monochrome vertical-tick VU meter bar.
 */
@Composable
fun MonochromeVuMeter(
    meter: MeterSnapshot,
    isActive: Boolean,
    isMuted: Boolean,
    height: Dp = 18.dp,
    bars: Int = 36,
    modifier: Modifier = Modifier
) {
    val studio = StudioTheme.colors
    val animatedLevel by animateFloatAsState(
        targetValue = if (isActive && !isMuted) meter.normalizedLevel else 0f,
        animationSpec = tween(durationMillis = 60),
        label = "monoVu"
    )
    val peakNorm = ((meter.peakHoldDb + 56f) / 56f).coerceIn(0f, 1f)
    val primaryColor = MaterialTheme.colorScheme.primary
    val clipColor = studio.signalClip
    val trackColor = studio.meterTrack

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val step = size.width / bars
        val litCount = (animatedLevel * bars).toInt()
        val peakIdx = if (isActive && !isMuted && peakNorm > 0.04f) {
            (peakNorm * (bars - 1)).toInt().coerceIn(0, bars - 1)
        } else -1

        for (i in 0 until bars) {
            val x = i * step + step / 2f
            val isLit = i < litCount
            val isPeak = i == peakIdx
            val isMajor = i % 6 == 0
            val tickH = when {
                isLit || isPeak -> size.height
                isMajor -> size.height * 0.65f
                else -> size.height * 0.42f
            }
            val color = when {
                (isLit || isPeak) && i >= bars - 3 && meter.isClipping -> clipColor
                isLit -> primaryColor
                isPeak -> primaryColor.copy(alpha = 0.75f)
                else -> trackColor
            }
            drawLine(
                color = color,
                start = Offset(x, size.height - tickH),
                end = Offset(x, size.height),
                strokeWidth = if (isLit || isPeak) 2.2.dp.toPx() else 1.2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Editorial monochrome centered needle waveform canvas.
 */
@Composable
fun MonochromeWaveformCanvas(
    waveform: List<Float>,
    isActive: Boolean,
    isMuted: Boolean,
    height: Dp = 92.dp,
    modifier: Modifier = Modifier
) {
    val studio = StudioTheme.colors
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = studio.meterTrack
    val clipColor = studio.signalClip
    val lineColor = studio.hairline

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val midY = size.height / 2f
        drawLine(
            color = lineColor,
            start = Offset(0f, midY),
            end = Offset(size.width, midY),
            strokeWidth = 0.8.dp.toPx()
        )
        val count = waveform.size.coerceAtLeast(1)
        val step = size.width / count
        for (i in 0 until count) {
            val x = i * step + step / 2f
            val amp = if (isActive && !isMuted) waveform[i].coerceIn(0.03f, 1f) else 0.03f
            val halfH = (amp * size.height * 0.48f).coerceAtLeast(2.dp.toPx())
            val color = when {
                !isActive -> trackColor
                isMuted -> clipColor.copy(alpha = 0.35f)
                amp >= 0.88f -> clipColor
                else -> primaryColor
            }
            drawLine(
                color = color,
                start = Offset(x, midY - halfH),
                end = Offset(x, midY + halfH),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Clean hairline-separated editorial row for each detected microphone input.
 */
@Composable
fun MinimalMicRow(
    device: MicDevice,
    isSelected: Boolean,
    showSpecs: Boolean,
    showDivider: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val studio = StudioTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onSelect)
                .padding(vertical = 16.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color.Transparent
                        },
                        shape = CircleShape
                    )
                    .border(
                        width = 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            studio.cardBorder
                        },
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = iconForCategory(device.category),
                    contentDescription = device.name,
                    tint = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = device.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = shortBadgeForCategory(device.category),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (showSpecs) {
                        "${device.maxSampleRateLabel} · ${device.channelsLabel}" +
                            if (device.isCommunicationAvailable) " · CALL READY" else ""
                    } else {
                        device.subtitle
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(12.dp))

            if (isSelected) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = "ACTIVE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(thickness = 0.6.dp, color = studio.hairline)
        }
    }
}

@Composable
fun MinimalPermissionBanner(
    title: String,
    body: String,
    actionLabel: String,
    onGrantClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val studio = StudioTheme.colors
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, studio.cardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = onGrantClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = CircleShape,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("grant_permission_button")
            ) {
                Text(actionLabel.uppercase(), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
