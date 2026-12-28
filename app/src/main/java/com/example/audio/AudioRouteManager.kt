package com.example.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
 * Keeps the built-in speaker override locked even when Bluetooth stays connected by:
 * 1. Auto-starting the foreground keep-alive service when switching to Phone Speaker.
 * 2. Running a zero-volume, zero-focus static communication [AudioTrack] (`USAGE_VOICE_COMMUNICATION`)
 *    so Android 14/15/16 (and OxygenOS) won't drop `MODE_IN_COMMUNICATION` / `setCommunicationDevice`
 *    after ~2 seconds as an "idle" override, without pausing media apps like Spotify or YouTube.
 * 3. Re-asserting the speaker route with debounced guards whenever [OnCommunicationDeviceChangedListener]
 *    or the verification watchdog detects the OS snapping back to Bluetooth.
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
    private var silentKeepAliveTrack: AudioTrack? = null
    private var lastReassertElapsedMs = 0L
    private var reassertScheduled = false

    private val guardCheckRunnable = object : Runnable {
        override fun run() {
            val saved = AudioRoutePreferences.getSelectedRoute(appContext)
            if (saved != AudioRoute.SPEAKER) return

            if (!isCurrentlyRoutedToSpeaker()) {
                Log.d(TAG, "Watchdog detected snap-back from speaker; re-applying override")
                applySpeakerRouteHardware(fromWatchdog = true)
            } else {
                // Ensure silent keep-alive track is still playing
                ensureSilentKeepAliveTrack(findSpeakerDevice())
            }
            refreshState(explicitRoute = AudioRoute.SPEAKER)
            mainHandler.postDelayed(this, WATCHDOG_INTERVAL_MS)
        }
    }

    private val delayedAssertRunnable = Runnable {
        reassertScheduled = false
        if (AudioRoutePreferences.getSelectedRoute(appContext) == AudioRoute.SPEAKER) {
            if (!isCurrentlyRoutedToSpeaker()) {
                applySpeakerRouteHardware(fromWatchdog = true)
            }
            refreshState(explicitRoute = AudioRoute.SPEAKER)
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            if (AudioRoutePreferences.getSelectedRoute(appContext) == AudioRoute.SPEAKER) {
                scheduleDebouncedReassert(300L)
            }
            refreshState()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            refreshState()
        }
    }

    private val commDeviceListener: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        AudioManager.OnCommunicationDeviceChangedListener { device ->
            val saved = AudioRoutePreferences.getSelectedRoute(appContext)
            if (saved == AudioRoute.SPEAKER &&
                device != null &&
                device.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            ) {
                Log.d(TAG, "OS changed communication device to ${device.type}; defending speaker route")
                scheduleDebouncedReassert(REASSERT_DEBOUNCE_MS)
            } else if (saved == AudioRoute.SPEAKER && device == null) {
                Log.d(TAG, "OS cleared communication device; defending speaker route")
                scheduleDebouncedReassert(REASSERT_DEBOUNCE_MS)
            }
            refreshState()
        }
    } else {
        null
    }

    init {
        registerCallbacks()
        if (AudioRoutePreferences.getSelectedRoute(appContext) == AudioRoute.SPEAKER) {
            startSpeakerGuard()
        }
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
     * Routes audio output to the phone's built-in loudspeaker without disconnecting Bluetooth,
     * and engages the keep-alive guard + foreground service so OxygenOS/Android 14–16 does not
     * revert the route back to Bluetooth after 2 seconds.
     */
    fun routeToSpeaker(autoStartService: Boolean = true): AudioRoutingState {
        AudioRoutePreferences.setSelectedRoute(appContext, AudioRoute.SPEAKER)

        val message = applySpeakerRouteHardware(fromWatchdog = false)
        startSpeakerGuard()

        if (autoStartService) {
            AudioRouteService.ensureStartedForSpeaker(appContext)
        }

        // Extra early verification ticks to defeat Bluetooth/OxygenOS 2-second snap-back races
        mainHandler.postDelayed({ verifySpeakerStillActive() }, 700L)
        mainHandler.postDelayed({ verifySpeakerStillActive() }, 1800L)
        mainHandler.postDelayed({ verifySpeakerStillActive() }, 3200L)

        val updated = refreshState(explicitRoute = AudioRoute.SPEAKER, message = message)
        notifyWidgetsAndService()
        return updated
    }

    private fun verifySpeakerStillActive() {
        if (AudioRoutePreferences.getSelectedRoute(appContext) != AudioRoute.SPEAKER) return
        if (!isCurrentlyRoutedToSpeaker()) {
            Log.d(TAG, "Post-switch check detected revert to BT; re-locking speaker")
            applySpeakerRouteHardware(fromWatchdog = true)
            refreshState(explicitRoute = AudioRoute.SPEAKER)
            notifyWidgetsAndService()
        }
    }

    private fun scheduleDebouncedReassert(delayMs: Long) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastReassertElapsedMs < MIN_REASSERT_COOLDOWN_MS) {
            if (!reassertScheduled) {
                reassertScheduled = true
                mainHandler.postDelayed(delayedAssertRunnable, MIN_REASSERT_COOLDOWN_MS)
            }
            return
        }
        if (reassertScheduled) {
            mainHandler.removeCallbacks(delayedAssertRunnable)
        }
        reassertScheduled = true
        mainHandler.postDelayed(delayedAssertRunnable, delayMs)
    }

    private fun applySpeakerRouteHardware(fromWatchdog: Boolean): String? {
        lastReassertElapsedMs = SystemClock.elapsedRealtime()
        var message: String? = null

        try {
            if (audioManager.mode != AudioManager.MODE_IN_COMMUNICATION) {
                audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            }

            val speaker = findSpeakerDevice()
            ensureSilentKeepAliveTrack(speaker)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (speaker != null) {
                    val currentComm = runCatching { audioManager.communicationDevice }.getOrNull()
                    if (currentComm?.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                        val ok = audioManager.setCommunicationDevice(speaker)
                        if (!ok) {
                            audioManager.clearCommunicationDevice()
                            val retryOk = audioManager.setCommunicationDevice(speaker)
                            if (!retryOk) {
                                @Suppress("DEPRECATION")
                                audioManager.isSpeakerphoneOn = true
                                if (!fromWatchdog) {
                                    message = "Fallback loudspeaker override applied"
                                }
                            }
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = true
                    if (!fromWatchdog) {
                        message = "Built-in speaker selected via fallback"
                    }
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
            message = "Grant Nearby Devices permission to hold speaker override"
        } catch (e: Exception) {
            Log.e(TAG, "Error routing to speaker", e)
            if (!fromWatchdog) {
                message = "Unable to switch to phone speaker"
            }
        }

        return message
    }

    /**
     * Routes audio output back to connected Bluetooth device(s) and releases the speaker guard.
     */
    fun routeToBluetooth(): AudioRoutingState {
        AudioRoutePreferences.setSelectedRoute(appContext, AudioRoute.BLUETOOTH)
        stopSpeakerGuard()

        var message: String? = null

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val commDevices = audioManager.availableCommunicationDevices
                val btCommDevice = findPreferredBluetoothCommDevice(commDevices)

                if (btCommDevice != null) {
                    audioManager.clearCommunicationDevice()
                    audioManager.mode = AudioManager.MODE_NORMAL
                    if (findConnectedBluetoothOutputs().isEmpty()) {
                        message = "No Bluetooth audio device connected"
                    }
                } else {
                    // Clearing the communication override immediately returns both calls and A2DP media to Bluetooth.
                    audioManager.clearCommunicationDevice()
                    audioManager.mode = AudioManager.MODE_NORMAL
                    if (findConnectedBluetoothOutputs().isEmpty()) {
                        message = "No Bluetooth audio device connected"
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
                @Suppress("DEPRECATION")
                audioManager.stopBluetoothSco()
                @Suppress("DEPRECATION")
                audioManager.isBluetoothScoOn = false
                audioManager.mode = AudioManager.MODE_NORMAL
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
     * Clears any communication device override, releases the silent keep-alive track,
     * and returns audio to Android's default behavior.
     */
    fun resetToDefault(): AudioRoutingState {
        AudioRoutePreferences.setSelectedRoute(appContext, AudioRoute.DEFAULT)
        stopSpeakerGuard()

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
            AudioRoute.SPEAKER -> {
                applySpeakerRouteHardware(fromWatchdog = true)
                startSpeakerGuard()
                refreshState(explicitRoute = AudioRoute.SPEAKER)
            }
            AudioRoute.BLUETOOTH -> {
                stopSpeakerGuard()
                refreshState(explicitRoute = AudioRoute.BLUETOOTH)
            }
            AudioRoute.DEFAULT -> {
                stopSpeakerGuard()
                refreshState()
            }
        }
    }

    fun setServiceRunningFlag(running: Boolean) {
        AudioRoutePreferences.setServiceRunning(appContext, running)
        _state.update { it.copy(isKeepAliveServiceRunning = running) }
    }

    private fun startSpeakerGuard() {
        mainHandler.removeCallbacks(guardCheckRunnable)
        mainHandler.postDelayed(guardCheckRunnable, WATCHDOG_INTERVAL_MS)
    }

    private fun stopSpeakerGuard() {
        mainHandler.removeCallbacks(guardCheckRunnable)
        mainHandler.removeCallbacks(delayedAssertRunnable)
        reassertScheduled = false
        releaseSilentKeepAliveTrack()
    }

    /**
     * Creates and loops a tiny silent (all-zero PCM) static [AudioTrack] tagged with
     * [AudioAttributes.USAGE_VOICE_COMMUNICATION].
     *
     * Because it does NOT request AudioFocus, media apps (YouTube, Spotify, etc.) keep playing
     * uninterrupted while Android's AudioDeviceBroker recognizes Sona as an active communication
     * owner and stops automatically snapping the route back to Bluetooth after 2 seconds.
     */
    private fun ensureSilentKeepAliveTrack(speakerDevice: AudioDeviceInfo?) {
        try {
            val existing = silentKeepAliveTrack
            if (existing != null && existing.state == AudioTrack.STATE_INITIALIZED) {
                if (speakerDevice != null) {
                    existing.setPreferredDevice(speakerDevice)
                }
                if (existing.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    existing.play()
                }
                return
            }

            releaseSilentKeepAliveTrack()

            val sampleRate = 16000
            val sampleCount = sampleRate // 1 second of silence looped statically
            val pcmSilence = ShortArray(sampleCount)
            val byteSize = pcmSilence.size * 2

            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(byteSize)
                .build()

            if (track.state == AudioTrack.STATE_INITIALIZED) {
                track.write(pcmSilence, 0, pcmSilence.size)
                track.setLoopPoints(0, sampleCount, -1)
                track.setVolume(0f)
                if (speakerDevice != null) {
                    track.setPreferredDevice(speakerDevice)
                }
                track.play()
                silentKeepAliveTrack = track
                Log.d(TAG, "Silent communication keep-alive AudioTrack started")
            } else {
                track.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not start silent keep-alive AudioTrack", e)
        }
    }

    private fun releaseSilentKeepAliveTrack() {
        val track = silentKeepAliveTrack ?: return
        silentKeepAliveTrack = null
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
                track.flush()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping silent AudioTrack", e)
        } finally {
            try {
                track.release()
            } catch (e: Exception) {
                Log.w(TAG, "Error releasing silent AudioTrack", e)
            }
        }
    }

    private fun findSpeakerDevice(): AudioDeviceInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                audioManager.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                }
            }.getOrNull()
        } else {
            runCatching {
                audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                }
            }.getOrNull()
        }
    }

    private fun isCurrentlyRoutedToSpeaker(): Boolean {
        val inCommMode = audioManager.mode == AudioManager.MODE_IN_COMMUNICATION
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val commType = runCatching { audioManager.communicationDevice?.type }.getOrNull()
            inCommMode && commType == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        } else {
            @Suppress("DEPRECATION")
            inCommMode && audioManager.isSpeakerphoneOn
        }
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
        val speakerVerified = isCurrentlyRoutedToSpeaker()
        val guardActive = savedRoute == AudioRoute.SPEAKER &&
            silentKeepAliveTrack?.playState == AudioTrack.PLAYSTATE_PLAYING

        val newState = AudioRoutingState(
            activeRoute = resolvedRoute,
            requestedRoute = savedRoute,
            connectedBluetoothDevice = primaryBt,
            allBluetoothDevices = btDevices,
            activeSystemDeviceName = activeSystemName,
            isKeepAliveServiceRunning = AudioRoutePreferences.isServiceRunning(appContext),
            isSpeakerGuardActive = guardActive,
            isSpeakerRouteVerified = speakerVerified,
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
        private const val WATCHDOG_INTERVAL_MS = 2500L
        private const val REASSERT_DEBOUNCE_MS = 220L
        private const val MIN_REASSERT_COOLDOWN_MS = 750L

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
