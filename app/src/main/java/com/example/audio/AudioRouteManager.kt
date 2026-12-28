package com.example.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.tile.AudioRouteTileService
import com.example.widget.AudioSwitchWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executor

/**
 * Core audio routing controller using Android AudioManager.
 *
 * Uses [AudioManager.setCommunicationDevice] on Android 12+ (API 31+) with clean
 * fallback to legacy `setSpeakerphoneOn` / `startBluetoothSco` on Android 11 and below.
 * Never disconnects the paired Bluetooth audio profile.
 */
class AudioRouteManager private constructor(private val appContext: Context) {

    private val audioManager: AudioManager =
        appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor { command -> mainHandler.post(command) }

    private val _state = MutableStateFlow(
        AudioRoutingState(
            activeRoute = AudioRoutePreferences.getSelectedRoute(appContext),
            requestedRoute = AudioRoutePreferences.getSelectedRoute(appContext),
            isKeepAliveServiceRunning = AudioRoutePreferences.isServiceRunning(appContext),
            usingModernCommApi = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        )
    )
    val state: StateFlow<AudioRoutingState> = _state.asStateFlow()

    private var callbacksRegistered = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            refreshState()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            refreshState()
        }
    }

    private val commDeviceListener: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        AudioManager.OnCommunicationDeviceChangedListener {
            refreshState()
        }
    } else {
        null
    }

    init {
        registerCallbacks()
        refreshState()
    }

    fun registerCallbacks() {
        if (callbacksRegistered) return
        try {
            audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val listener = commDeviceListener as? AudioManager.OnCommunicationDeviceChangedListener
                if (listener != null) {
                    audioManager.addOnCommunicationDeviceChangedListener(mainExecutor, listener)
                }
            }
            callbacksRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register audio callbacks", e)
        }
    }

    fun unregisterCallbacks() {
        if (!callbacksRegistered) return
        try {
            audioManager.unregisterAudioDeviceCallback(deviceCallback)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val listener = commDeviceListener as? AudioManager.OnCommunicationDeviceChangedListener
                if (listener != null) {
                    audioManager.removeOnCommunicationDeviceChangedListener(listener)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to unregister audio callbacks", e)
        } finally {
            callbacksRegistered = false
        }
    }

    /**
     * Routes audio output to the phone's built-in loudspeaker without disconnecting Bluetooth.
     */
    fun routeToSpeaker(): AudioRoutingState {
        AudioRoutePreferences.setSelectedRoute(appContext, AudioRoute.SPEAKER)
        var message: String? = null

        try {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val speaker = audioManager.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                }
                if (speaker != null) {
                    val ok = audioManager.setCommunicationDevice(speaker)
                    if (!ok) {
                        audioManager.clearCommunicationDevice()
                        val retryOk = audioManager.setCommunicationDevice(speaker)
                        if (!retryOk) {
                            @Suppress("DEPRECATION")
                            audioManager.isSpeakerphoneOn = true
                            message = "Fallback loudspeaker override applied"
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = true
                    message = "Built-in speaker selected via fallback"
                }
            } else {
                @Suppress("DEPRECATION")
                audioManager.stopBluetoothSco()
                @Suppress("DEPRECATION")
                audioManager.isBluetoothScoOn = false
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = true
            }
        } catch (se: SecurityException) {
            Log.w(TAG, "SecurityException while routing to speaker", se)
            message = "Grant audio or Bluetooth permissions to override routing"
        } catch (e: Exception) {
            Log.e(TAG, "Error routing to speaker", e)
            message = "Unable to switch to phone speaker"
        }

        val updated = refreshState(explicitRoute = AudioRoute.SPEAKER, message = message)
        notifyWidgetsAndService()
        return updated
    }

    /**
     * Routes audio output back to connected Bluetooth device(s) if present.
     */
    fun routeToBluetooth(): AudioRoutingState {
        AudioRoutePreferences.setSelectedRoute(appContext, AudioRoute.BLUETOOTH)
        var message: String? = null

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val commDevices = audioManager.availableCommunicationDevices
                val btCommDevice = findPreferredBluetoothCommDevice(commDevices)

                if (btCommDevice != null) {
                    audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                    val ok = audioManager.setCommunicationDevice(btCommDevice)
                    if (!ok) {
                        audioManager.clearCommunicationDevice()
                        audioManager.mode = AudioManager.MODE_NORMAL
                        message = "Returned to system Bluetooth route"
                    }
                } else {
                    // A2DP-only Bluetooth headsets do not appear in communication devices;
                    // clearing the speaker override restores normal A2DP media routing immediately.
                    audioManager.clearCommunicationDevice()
                    audioManager.mode = AudioManager.MODE_NORMAL
                    if (findConnectedBluetoothOutputs().isEmpty()) {
                        message = "No Bluetooth audio device connected"
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
                val hasScoHeadset = findConnectedBluetoothOutputs().any { it.isCommunicationCapable }
                if (hasScoHeadset && hasBluetoothConnectPermission(appContext)) {
                    audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                    @Suppress("DEPRECATION")
                    audioManager.startBluetoothSco()
                    @Suppress("DEPRECATION")
                    audioManager.isBluetoothScoOn = true
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.stopBluetoothSco()
                    @Suppress("DEPRECATION")
                    audioManager.isBluetoothScoOn = false
                    audioManager.mode = AudioManager.MODE_NORMAL
                }
            }
        } catch (se: SecurityException) {
            Log.w(TAG, "SecurityException while routing to Bluetooth", se)
            message = "Grant Bluetooth permission to route audio"
        } catch (e: Exception) {
            Log.e(TAG, "Error routing to Bluetooth", e)
            message = "Unable to switch to Bluetooth"
        }

        val updated = refreshState(explicitRoute = AudioRoute.BLUETOOTH, message = message)
        notifyWidgetsAndService()
        return updated
    }

    /**
     * Clears any communication device override and returns audio to Android's default behavior.
     */
    fun resetToDefault(): AudioRoutingState {
        AudioRoutePreferences.setSelectedRoute(appContext, AudioRoute.DEFAULT)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.stopBluetoothSco()
                @Suppress("DEPRECATION")
                audioManager.isBluetoothScoOn = false
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
            }
            audioManager.mode = AudioManager.MODE_NORMAL
        } catch (e: Exception) {
            Log.w(TAG, "Error resetting audio route", e)
        }

        val updated = refreshState(explicitRoute = AudioRoute.DEFAULT, message = null)
        notifyWidgetsAndService()
        return updated
    }

    /**
     * Toggles between Phone Speaker and Bluetooth with one tap.
     */
    fun toggleRoute(): AudioRoutingState {
        val current = AudioRoutePreferences.getSelectedRoute(appContext)
        return if (current == AudioRoute.SPEAKER) {
            routeToBluetooth()
        } else {
            routeToSpeaker()
        }
    }

    /**
     * Re-applies the currently saved override (useful when the keep-alive service starts
     * or restarts after system pressure).
     */
    fun reapplySavedRoute() {
        when (AudioRoutePreferences.getSelectedRoute(appContext)) {
            AudioRoute.SPEAKER -> routeToSpeaker()
            AudioRoute.BLUETOOTH -> routeToBluetooth()
            AudioRoute.DEFAULT -> refreshState()
        }
    }

    fun setServiceRunningFlag(running: Boolean) {
        AudioRoutePreferences.setServiceRunning(appContext, running)
        _state.update { it.copy(isKeepAliveServiceRunning = running) }
    }

    fun refreshState(
        explicitRoute: AudioRoute? = null,
        message: String? = null
    ): AudioRoutingState {
        val hasBtPerm = hasBluetoothConnectPermission(appContext)
        val hasNotifPerm = hasNotificationPermission(appContext)
        val btDevices = findConnectedBluetoothOutputs()
        val primaryBt = btDevices.firstOrNull()
        AudioRoutePreferences.setLastBluetoothName(appContext, primaryBt?.name)

        val currentCommDevice = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { audioManager.communicationDevice }.getOrNull()
        } else {
            null
        }

        val savedRoute = explicitRoute ?: AudioRoutePreferences.getSelectedRoute(appContext)
        val resolvedRoute = resolveActiveRoute(savedRoute, currentCommDevice, primaryBt != null)
        val activeSystemName = resolveSystemDeviceLabel(currentCommDevice, primaryBt, resolvedRoute)

        val newState = AudioRoutingState(
            activeRoute = resolvedRoute,
            requestedRoute = savedRoute,
            connectedBluetoothDevice = primaryBt,
            allBluetoothDevices = btDevices,
            activeSystemDeviceName = activeSystemName,
            isKeepAliveServiceRunning = AudioRoutePreferences.isServiceRunning(appContext),
            hasBluetoothPermission = hasBtPerm,
            hasNotificationPermission = hasNotifPerm,
            usingModernCommApi = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
            isAudioModeInCommunication = audioManager.mode == AudioManager.MODE_IN_COMMUNICATION,
            statusMessage = message
        )
        _state.value = newState
        return newState
    }

    private fun resolveActiveRoute(
        savedRoute: AudioRoute,
        currentCommDevice: AudioDeviceInfo?,
        hasBluetoothConnected: Boolean
    ): AudioRoute {
        if (savedRoute == AudioRoute.SPEAKER) return AudioRoute.SPEAKER
        if (savedRoute == AudioRoute.BLUETOOTH) return AudioRoute.BLUETOOTH

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && currentCommDevice != null) {
            return when (currentCommDevice.type) {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioRoute.SPEAKER
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_BLE_BROADCAST,
                AudioDeviceInfo.TYPE_HEARING_AID -> AudioRoute.BLUETOOTH
                else -> if (hasBluetoothConnected) AudioRoute.BLUETOOTH else AudioRoute.SPEAKER
            }
        }

        @Suppress("DEPRECATION")
        return when {
            audioManager.isSpeakerphoneOn -> AudioRoute.SPEAKER
            hasBluetoothConnected -> AudioRoute.BLUETOOTH
            else -> AudioRoute.SPEAKER
        }
    }

    private fun resolveSystemDeviceLabel(
        currentCommDevice: AudioDeviceInfo?,
        primaryBt: BluetoothAudioDevice?,
        resolvedRoute: AudioRoute
    ): String {
        if (resolvedRoute == AudioRoute.SPEAKER) return "Built-in Speaker"
        if (currentCommDevice != null && isBluetoothAudioType(currentCommDevice.type)) {
            return sanitizeDeviceName(currentCommDevice.productName?.toString(), primaryBt?.name)
        }
        if (primaryBt != null) return primaryBt.name
        return "Built-in Speaker"
    }

    private fun findConnectedBluetoothOutputs(): List<BluetoothAudioDevice> {
        val outputs = try {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query output audio devices", e)
            return emptyList()
        }

        val seen = LinkedHashSet<String>()
        val devices = mutableListOf<BluetoothAudioDevice>()

        for (info in outputs) {
            if (!isBluetoothAudioType(info.type)) continue
            val displayName = sanitizeDeviceName(info.productName?.toString(), null)
            val dedupKey = displayName.lowercase()
            if (seen.add(dedupKey)) {
                devices.add(
                    BluetoothAudioDevice(
                        id = info.id,
                        name = displayName,
                        typeLabel = bluetoothTypeLabel(info.type),
                        isCommunicationCapable = isCommCapableBluetoothType(info.type)
                    )
                )
            }
        }
        return devices
    }

    private fun findPreferredBluetoothCommDevice(
        commDevices: List<AudioDeviceInfo>
    ): AudioDeviceInfo? {
        val priority = listOf(
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_HEARING_AID,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
        )
        for (targetType in priority) {
            val match = commDevices.firstOrNull { it.type == targetType }
            if (match != null) return match
        }
        return null
    }

    private fun isBluetoothAudioType(type: Int): Boolean {
        return when (type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_HEARING_AID -> true
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            else -> false
        }
    }

    private fun isCommCapableBluetoothType(type: Int): Boolean {
        return when (type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_HEARING_AID -> true
            AudioDeviceInfo.TYPE_BLE_HEADSET -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            else -> false
        }
    }

    private fun bluetoothTypeLabel(type: Int): String {
        return when (type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "A2DP"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "HFP"
            AudioDeviceInfo.TYPE_BLE_HEADSET -> "LE Audio"
            AudioDeviceInfo.TYPE_BLE_SPEAKER -> "LE Speaker"
            AudioDeviceInfo.TYPE_BLE_BROADCAST -> "Auracast"
            AudioDeviceInfo.TYPE_HEARING_AID -> "Hearing Aid"
            else -> "BT"
        }
    }

    private fun sanitizeDeviceName(raw: String?, fallback: String?): String {
        val trimmed = raw?.trim().orEmpty()
        return when {
            trimmed.isNotEmpty() && !trimmed.equals(Build.MODEL, ignoreCase = true) -> trimmed
            !fallback.isNullOrBlank() -> fallback
            else -> "Bluetooth Audio"
        }
    }

    private fun notifyWidgetsAndService() {
        AudioSwitchWidgetProvider.updateAllWidgets(appContext)
        AudioRouteTileService.requestTileUpdate(appContext)
        if (AudioRoutePreferences.isServiceRunning(appContext)) {
            AudioRouteService.refreshNotification(appContext)
        }
    }

    companion object {
        private const val TAG = "AudioRouteManager"

        @Volatile
        private var instance: AudioRouteManager? = null

        fun getInstance(context: Context): AudioRouteManager {
            return instance ?: synchronized(this) {
                instance ?: AudioRouteManager(context.applicationContext).also {
                    instance = it
                }
            }
        }

        fun hasBluetoothConnectPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.BLUETOOTH_CONNECT
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun hasNotificationPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }
    }
}
