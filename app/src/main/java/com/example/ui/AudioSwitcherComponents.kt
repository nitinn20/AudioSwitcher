package com.example.ui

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioRoute
import com.example.audio.AudioRoutingState
import com.example.ui.theme.BluetoothCyan
import com.example.ui.theme.BluetoothCyanBright
import com.example.ui.theme.BluetoothCyanContainer
import com.example.ui.theme.BluetoothCyanMutedBorder
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.GraphiteSurfaceElevated
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.SpeakerAmber
import com.example.ui.theme.SpeakerAmberBright
import com.example.ui.theme.SpeakerAmberContainer
import com.example.ui.theme.SpeakerAmberMutedBorder
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusEmeraldContainer
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningContainer
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ActiveOutputHeroCard(
    state: AudioRoutingState,
    modifier: Modifier = Modifier
) {
    val isSpeaker = state.isSpeakerActive
    val accent by animateColorAsState(
        targetValue = if (isSpeaker) SpeakerAmber else BluetoothCyan,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "hero_accent"
    )
    val accentContainer by animateColorAsState(
        targetValue = if (isSpeaker) SpeakerAmberContainer else BluetoothCyanContainer,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "hero_container"
    )
    val borderAccent by animateColorAsState(
        targetValue = if (isSpeaker) SpeakerAmberMutedBorder else BluetoothCyanMutedBorder,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "hero_border"
    )

    val outputTitle = if (isSpeaker) {
        stringResource(R.string.output_phone_speaker)
    } else {
        stringResource(R.string.output_bluetooth)
    }

    val outputSubtitle = when {
        isSpeaker -> stringResource(R.string.status_routing_speaker)
        state.isBluetoothConnected -> state.connectedBluetoothDevice?.name
            ?: stringResource(R.string.status_routing_bluetooth)
        else -> stringResource(R.string.status_routing_bluetooth)
    }

    val isOverride = state.requestedRoute != AudioRoute.DEFAULT
    val badgeText = when {
        state.isSpeakerActive && state.isSpeakerRouteVerified && state.isSpeakerGuardActive ->
            stringResource(R.string.status_badge_override)
        state.isSpeakerActive -> "GUARDING"
        state.isBluetoothActive -> "BT ACTIVE"
        else -> stringResource(R.string.status_badge_auto)
    }

    val apiLabel = if (state.usingModernCommApi) {
        stringResource(R.string.audio_route_api_comm)
    } else {
        stringResource(R.string.audio_route_api_legacy)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("active_output_card"),
        shape = RoundedCornerShape(24.dp),
        color = GraphiteSurface,
        border = BorderStroke(1.dp, borderAccent)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        radius = 420f
                    )
                )
                .padding(20.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.active_output_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isOverride) accentContainer else GraphiteSurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (isOverride) accent.copy(alpha = 0.6f) else HairlineBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (isOverride) accent else TextMuted)
                            )
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isOverride) accent else TextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(accentContainer)
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isSpeaker) Icons.Rounded.VolumeUp else Icons.Rounded.BluetoothAudio,
                            contentDescription = stringResource(R.string.cd_active_indicator),
                            tint = accent,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = outputTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = outputSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    SignalBarsIndicator(
                        color = accent,
                        isActive = true,
                        modifier = Modifier.size(width = 30.dp, height = 28.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(HairlineBorder.copy(alpha = 0.7f))
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${stringResource(R.string.audio_route_mode_label)} · $apiLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Text(
                        text = if (state.isAudioModeInCommunication) "IN_COMM" else "NORMAL",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.isAudioModeInCommunication) accent else TextMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun SignalBarsIndicator(
    color: Color,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "signal_bars")
    val bar1 by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(680, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar1"
    )
    val bar2 by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 0.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(520, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar2"
    )
    val bar3 by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(760, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar3"
    )

    Canvas(modifier = modifier) {
        val bars = if (isActive) listOf(bar1, bar2, bar3, bar1 * 0.8f) else listOf(0.25f, 0.25f, 0.25f, 0.25f)
        val count = bars.size
        val barWidth = size.width / (count * 1.8f)
        val spacing = (size.width - barWidth * count) / (count - 1).coerceAtLeast(1)

        bars.forEachIndexed { index, fraction ->
            val h = (size.height * fraction).coerceAtLeast(barWidth)
            val x = index * (barWidth + spacing)
            val y = (size.height - h) / 2f
            drawRoundRect(
                color = color.copy(alpha = 0.45f + 0.55f * fraction),
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun BluetoothDeviceCard(
    state: AudioRoutingState,
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val device = state.connectedBluetoothDevice
    val hasPerm = state.hasBluetoothPermission

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("bluetooth_device_card"),
        shape = RoundedCornerShape(20.dp),
        color = GraphiteSurface,
        border = BorderStroke(
            1.dp,
            when {
                !hasPerm -> StatusWarning.copy(alpha = 0.45f)
                device != null -> BluetoothCyanMutedBorder
                else -> HairlineBorder
            }
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.bluetooth_card_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                if (device != null && hasPerm) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = StatusEmeraldContainer
                    ) {
                        Text(
                            text = device.typeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusEmerald,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            when {
                                !hasPerm -> StatusWarningContainer
                                device != null -> BluetoothCyanContainer
                                else -> GraphiteSurfaceElevated
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (device != null) Icons.Rounded.Bluetooth else Icons.Rounded.BluetoothDisabled,
                        contentDescription = stringResource(R.string.cd_bluetooth_icon),
                        tint = when {
                            !hasPerm -> StatusWarning
                            device != null -> BluetoothCyan
                            else -> TextMuted
                        },
                        modifier = Modifier.size(24.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            !hasPerm -> stringResource(R.string.bluetooth_permission_needed)
                            device != null -> device.name
                            else -> stringResource(R.string.no_bluetooth_connected)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (device != null || !hasPerm) TextPrimary else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = when {
                            !hasPerm -> stringResource(R.string.bluetooth_permission_hint)
                            device != null -> stringResource(R.string.bluetooth_connected_status)
                            else -> stringResource(R.string.bluetooth_disconnected_status)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (!hasPerm) StatusWarning.copy(alpha = 0.9f) else TextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!hasPerm) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("grant_bluetooth_permission_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StatusWarning,
                        contentColor = ObsidianBackground
                    )
                ) {
                    Text(
                        text = stringResource(R.string.action_grant_permission),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
fun OutputToggleButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    accentColor: Color,
    accentBright: Color,
    containerColor: Color,
    mutedBorderColor: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.985f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "toggle_scale"
    )
    val bg by animateColorAsState(
        targetValue = if (selected) containerColor else GraphiteSurface,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "toggle_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accentColor else HairlineBorder,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "toggle_border"
    )
    val iconColor by animateColorAsState(
        targetValue = if (selected) accentBright else TextSecondary,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "toggle_icon"
    )

    Surface(
        modifier = modifier
            .scale(scale)
            .height(152.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(22.dp),
        color = bg,
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
        tonalElevation = if (selected) 6.dp else 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) accentColor.copy(alpha = 0.2f) else GraphiteSurfaceElevated
                        )
                        .border(
                            1.dp,
                            if (selected) mutedBorderColor else HairlineBorder,
                            RoundedCornerShape(14.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(26.dp)
                    )
                }

                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = stringResource(R.string.cd_active_indicator),
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, HairlineBorder, CircleShape)
                    )
                }
            }

            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (selected) TextPrimary else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) accentBright.copy(alpha = 0.9f) else TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun KeepAliveServiceCard(
    isRunning: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("keep_alive_service_card"),
        shape = RoundedCornerShape(20.dp),
        color = GraphiteSurface,
        border = BorderStroke(
            1.dp,
            if (isRunning) StatusEmerald.copy(alpha = 0.5f) else HairlineBorder
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isRunning) StatusEmeraldContainer else GraphiteSurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = stringResource(R.string.cd_keep_alive_icon),
                    tint = if (isRunning) StatusEmerald else TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.service_toggle_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isRunning) StatusEmeraldContainer else GraphiteSurfaceElevated
                    ) {
                        Text(
                            text = if (isRunning) {
                                stringResource(R.string.service_status_active)
                            } else {
                                stringResource(R.string.service_status_inactive)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isRunning) StatusEmerald else TextMuted,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.service_toggle_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            Switch(
                checked = isRunning,
                onCheckedChange = onToggle,
                modifier = Modifier.testTag("keep_alive_switch"),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = ObsidianBackground,
                    checkedTrackColor = StatusEmerald,
                    uncheckedThumbColor = TextSecondary,
                    uncheckedTrackColor = GraphiteSurfaceElevated,
                    uncheckedBorderColor = HairlineBorder
                )
            )
        }
    }
}

@Composable
fun WidgetPreviewCard(
    state: AudioRoutingState,
    onPinWidget: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSpeaker = state.isSpeakerActive
    val accent = if (isSpeaker) SpeakerAmber else BluetoothCyan
    val widgetBg = if (isSpeaker) SpeakerAmberContainer else BluetoothCyanContainer
    val widgetLabel = if (isSpeaker) {
        stringResource(R.string.widget_label_speaker)
    } else {
        stringResource(R.string.widget_label_bluetooth)
    }
    val widgetSublabel = when {
        isSpeaker -> "Active • Tap for BT"
        state.connectedBluetoothDevice != null -> state.connectedBluetoothDevice.name
        else -> "Tap for Speaker"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("widget_preview_card"),
        shape = RoundedCornerShape(20.dp),
        color = GraphiteSurface,
        border = BorderStroke(1.dp, HairlineBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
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
                        imageVector = Icons.Rounded.Widgets,
                        contentDescription = stringResource(R.string.cd_widget_icon),
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.widget_tip_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }

                Text(
                    text = "2×1",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Live miniature preview of the 2x1 home screen widget
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(18.dp),
                    color = widgetBg,
                    border = BorderStroke(1.5.dp, accent)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isSpeaker) Icons.Rounded.VolumeUp else Icons.Rounded.BluetoothAudio,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = widgetLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = widgetSublabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                    }
                }

                Button(
                    onClick = onPinWidget,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("add_widget_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GraphiteSurfaceElevated,
                        contentColor = TextPrimary
                    ),
                    border = BorderStroke(1.dp, HairlineBorder)
                ) {
                    Text(
                        text = stringResource(R.string.action_pin_widget),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.widget_tip_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
        }
    }
}

@Composable
fun QuickSettingsTileCard(
    state: AudioRoutingState,
    onAddTile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSpeaker = state.isSpeakerActive
    val accent = if (isSpeaker) SpeakerAmber else BluetoothCyan
    val tileBg = if (isSpeaker) SpeakerAmber else GraphiteSurfaceElevated
    val tileContentColor = if (isSpeaker) ObsidianBackground else TextPrimary
    val tileSubColor = if (isSpeaker) ObsidianBackground.copy(alpha = 0.72f) else TextSecondary
    val tileLabel = if (isSpeaker) {
        stringResource(R.string.tile_label_speaker)
    } else {
        stringResource(R.string.tile_label_bluetooth)
    }
    val tileSubtitle = when {
        isSpeaker -> stringResource(R.string.tile_subtitle_speaker)
        state.connectedBluetoothDevice != null -> state.connectedBluetoothDevice.name
        else -> stringResource(R.string.tile_subtitle_bluetooth)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("quick_settings_tile_card"),
        shape = RoundedCornerShape(20.dp),
        color = GraphiteSurface,
        border = BorderStroke(1.dp, HairlineBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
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
                        contentDescription = stringResource(R.string.cd_tile_icon),
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.tile_card_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }

                Text(
                    text = "QS TILE",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Live miniature Control Center / Quick Settings pill tile preview
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(26.dp),
                    color = tileBg,
                    border = BorderStroke(
                        1.dp,
                        if (isSpeaker) SpeakerAmberBright.copy(alpha = 0.4f) else HairlineBorder
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isSpeaker) Icons.Rounded.VolumeUp else Icons.Rounded.BluetoothAudio,
                            contentDescription = null,
                            tint = if (isSpeaker) ObsidianBackground else accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tileLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = tileContentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tileSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = tileSubColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Button(
                    onClick = onAddTile,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("add_tile_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GraphiteSurfaceElevated,
                        contentColor = TextPrimary
                    ),
                    border = BorderStroke(1.dp, HairlineBorder)
                ) {
                    Text(
                        text = stringResource(R.string.action_add_tile),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.tile_card_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
        }
    }
}

