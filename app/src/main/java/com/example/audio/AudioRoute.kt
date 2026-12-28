package com.example.audio

/**
 * Represents the user's selected audio output target.
 */
enum class AudioRoute {
    SPEAKER,
    BLUETOOTH,
    DEFAULT
}

/**
 * Metadata describing a currently connected Bluetooth audio output device.
 */
data class BluetoothAudioDevice(
    val id: Int,
    val name: String,
    val typeLabel: String,
    val isCommunicationCapable: Boolean
)

/**
 * Complete snapshot of the audio switcher state exposed to Compose UI, widgets, and notifications.
 */
data class AudioRoutingState(
    val activeRoute: AudioRoute = AudioRoute.DEFAULT,
    val requestedRoute: AudioRoute = AudioRoute.DEFAULT,
    val connectedBluetoothDevice: BluetoothAudioDevice? = null,
    val allBluetoothDevices: List<BluetoothAudioDevice> = emptyList(),
    val activeSystemDeviceName: String = "",
    val isKeepAliveServiceRunning: Boolean = false,
    val isSpeakerGuardActive: Boolean = false,
    val isSpeakerRouteVerified: Boolean = false,
    val hasBluetoothPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val usingModernCommApi: Boolean = true,
    val isAudioModeInCommunication: Boolean = false,
    val statusMessage: String? = null
) {
    val isBluetoothConnected: Boolean
        get() = connectedBluetoothDevice != null

    val isSpeakerActive: Boolean
        get() = activeRoute == AudioRoute.SPEAKER

    val isBluetoothActive: Boolean
        get() = activeRoute == AudioRoute.BLUETOOTH
}
