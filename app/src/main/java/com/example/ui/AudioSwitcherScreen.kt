package com.example.ui

import android.Manifest
import android.app.StatusBarManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.audio.AudioRoute
import com.example.audio.AudioRouteManager
import com.example.ui.theme.BluetoothCyan
import com.example.ui.theme.BluetoothCyanBright
import com.example.ui.theme.BluetoothCyanContainer
import com.example.ui.theme.BluetoothCyanMutedBorder
import com.example.ui.theme.GraphiteSurfaceElevated
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.SpeakerAmber
import com.example.ui.theme.SpeakerAmberBright
import com.example.ui.theme.SpeakerAmberContainer
import com.example.ui.theme.SpeakerAmberMutedBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun AudioSwitcherScreen(
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var pendingStartService by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refresh()
        if (pendingStartService) {
            pendingStartService = false
            val started = viewModel.toggleKeepAliveService(true)
            if (!started) {
                Toast.makeText(
                    context,
                    context.getString(R.string.service_permission_error),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun requestRuntimePermissions(startServiceAfter: Boolean = false) {
        val perms = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (perms.isEmpty()) {
            if (startServiceAfter) {
                viewModel.toggleKeepAliveService(true)
            } else {
                viewModel.refresh()
            }
            return
        }
        pendingStartService = startServiceAfter
        permissionLauncher.launch(perms.toTypedArray())
    }

    // Request Bluetooth permission smoothly on first launch on Android 12+
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !AudioRouteManager.hasBluetoothConnectPermission(context)
        ) {
            requestRuntimePermissions(startServiceAfter = false)
        }
    }

    // Keep state fresh whenever the user returns to the app
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val scrollState = rememberScrollState()
    val ambientAccent = if (state.isSpeakerActive) SpeakerAmber else BluetoothCyan

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = ObsidianBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            ambientAccent.copy(alpha = 0.08f),
                            ObsidianBackground,
                            ObsidianBackground
                        )
                    )
                )
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(ambientAccent)
                            )
                            Text(
                                text = stringResource(R.string.screen_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary
                            )
                        }
                        Text(
                            text = stringResource(R.string.screen_subtitle),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextMuted,
                            modifier = Modifier.padding(start = 17.dp)
                        )
                    }

                    IconButton(
                        onClick = { viewModel.refresh() },
                        modifier = Modifier.testTag("refresh_devices_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.cd_refresh_devices),
                            tint = TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Active Audio Output Status Hero
                ActiveOutputHeroCard(state = state)

                // Large Primary Toggle Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutputToggleButton(
                        title = stringResource(R.string.output_phone_speaker),
                        subtitle = stringResource(R.string.btn_speaker_subtitle),
                        icon = Icons.Rounded.VolumeUp,
                        selected = state.isSpeakerActive,
                        accentColor = SpeakerAmber,
                        accentBright = SpeakerAmberBright,
                        containerColor = SpeakerAmberContainer,
                        mutedBorderColor = SpeakerAmberMutedBorder,
                        testTag = "speaker_toggle_button",
                        onClick = { viewModel.selectPhoneSpeaker() },
                        modifier = Modifier.weight(1f)
                    )

                    OutputToggleButton(
                        title = stringResource(R.string.output_bluetooth),
                        subtitle = state.connectedBluetoothDevice?.name
                            ?: stringResource(R.string.btn_bluetooth_subtitle_default),
                        icon = Icons.Rounded.Bluetooth,
                        selected = state.isBluetoothActive,
                        accentColor = BluetoothCyan,
                        accentBright = BluetoothCyanBright,
                        containerColor = BluetoothCyanContainer,
                        mutedBorderColor = BluetoothCyanMutedBorder,
                        testTag = "bluetooth_toggle_button",
                        onClick = { viewModel.selectBluetooth() },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Inline status feedback when applicable
                AnimatedVisibility(visible = !state.statusMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = GraphiteSurfaceElevated,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.statusMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }

                // Connected Bluetooth Device Info
                BluetoothDeviceCard(
                    state = state,
                    onRequestPermission = { requestRuntimePermissions(startServiceAfter = false) }
                )

                // Background Keep-Alive Service Switch
                KeepAliveServiceCard(
                    isRunning = state.isKeepAliveServiceRunning,
                    onToggle = { enabled ->
                        if (enabled) {
                            val needsBt = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                !AudioRouteManager.hasBluetoothConnectPermission(context)
                            val needsNotif = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !AudioRouteManager.hasNotificationPermission(context)

                            if (needsBt || needsNotif) {
                                requestRuntimePermissions(startServiceAfter = true)
                            } else {
                                val started = viewModel.toggleKeepAliveService(true)
                                if (!started) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.service_permission_error),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        } else {
                            viewModel.toggleKeepAliveService(false)
                        }
                    }
                )

                // Home Screen Widget Preview & Pin Action
                WidgetPreviewCard(
                    state = state,
                    onPinWidget = {
                        val pinned = viewModel.requestPinWidget()
                        val msg = if (pinned) {
                            context.getString(R.string.widget_pinned_toast)
                        } else {
                            context.getString(R.string.widget_pin_unsupported)
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                )

                // Control Center / Quick Settings Tile Card
                QuickSettingsTileCard(
                    state = state,
                    onAddTile = {
                        val launched = viewModel.requestAddQuickSettingsTile { resultCode ->
                            val msgRes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                when (resultCode) {
                                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                        R.string.tile_added_toast
                                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                        R.string.tile_already_added_toast
                                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED ->
                                        R.string.tile_not_added_toast
                                    else -> R.string.tile_manual_hint
                                }
                            } else {
                                R.string.tile_manual_hint
                            }
                            Toast.makeText(context, context.getString(msgRes), Toast.LENGTH_LONG).show()
                        }
                        if (!launched) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.tile_manual_hint),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                )

                // Subtle reset action when manual override is active
                AnimatedVisibility(visible = state.requestedRoute != AudioRoute.DEFAULT) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        TextButton(
                            onClick = { viewModel.resetToDefault() },
                            modifier = Modifier.testTag("reset_default_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = stringResource(R.string.action_reset_auto),
                                style = MaterialTheme.typography.labelLarge,
                                color = TextSecondary
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.audio_note_media),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}
