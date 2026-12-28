package com.example.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Lightweight foreground service with a persistent notification that prevents Android 14/15/16
 * and OxygenOS from killing the active speaker override and silent keep-alive AudioTrack.
 */
class AudioRouteService : Service() {

    private lateinit var routeManager: AudioRouteManager

    override fun onCreate() {
        super.onCreate()
        routeManager = AudioRouteManager.getInstance(this)
        ensureNotificationChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                AudioRoutePreferences.setKeepAliveEnabled(this, false)
                routeManager.setServiceRunningFlag(false)
                if (AudioRoutePreferences.getSelectedRoute(this) == AudioRoute.SPEAKER) {
                    routeManager.resetToDefault()
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_ROUTE_SPEAKER -> {
                if (startAsForeground()) {
                    routeManager.setServiceRunningFlag(true)
                }
                routeManager.routeToSpeaker(autoStartService = false)
                updateNotification()
                return START_STICKY
            }

            ACTION_ROUTE_BLUETOOTH -> {
                routeManager.routeToBluetooth()
                updateNotification()
                return START_STICKY
            }

            ACTION_TOGGLE -> {
                if (AudioRoutePreferences.getSelectedRoute(this) != AudioRoute.SPEAKER) {
                    if (startAsForeground()) {
                        routeManager.setServiceRunningFlag(true)
                    }
                    routeManager.routeToSpeaker(autoStartService = false)
                } else {
                    routeManager.routeToBluetooth()
                }
                updateNotification()
                return START_STICKY
            }

            ACTION_REFRESH_NOTIFICATION -> {
                // Rebuild notification below
            }

            ACTION_START, null -> {
                if (!startAsForeground()) {
                    routeManager.setServiceRunningFlag(false)
                    stopSelf()
                    return START_NOT_STICKY
                }
                routeManager.setServiceRunningFlag(true)
                routeManager.reapplySavedRoute()
                updateNotification()
                return START_STICKY
            }
        }

        if (AudioRoutePreferences.isServiceRunning(this)) {
            updateNotification()
            return START_STICKY
        }

        return if (startAsForeground()) {
            routeManager.setServiceRunningFlag(true)
            START_STICKY
        } else {
            stopSelf()
            START_NOT_STICKY
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        routeManager.setServiceRunningFlag(false)
        super.onDestroy()
    }

    private fun startAsForeground(): Boolean {
        val notification = buildNotification()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val fgsType = if (AudioRouteManager.hasBluetoothConnectPermission(this)) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                }
                startForeground(NOTIFICATION_ID, notification, fgsType)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (se: SecurityException) {
            Log.w(TAG, "Missing permission for combined FGS type; retrying mediaPlayback", se)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                    true
                } else {
                    false
                }
            } catch (e2: Exception) {
                Log.w(TAG, "Unable to start mediaPlayback foreground service", e2)
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unable to start foreground service", e)
            false
        }
    }

    private fun updateNotification() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, buildNotification())
        } catch (e: Exception) {
            Log.w(TAG, "Unable to update notification", e)
        }
    }

    private fun buildNotification(): Notification {
        val state = routeManager.refreshState()
        val isSpeaker = state.activeRoute == AudioRoute.SPEAKER

        val title = if (isSpeaker) {
            getString(R.string.notification_title_speaker)
        } else {
            getString(R.string.notification_title_bluetooth)
        }

        val btName = state.connectedBluetoothDevice?.name
        val subtitle = when {
            isSpeaker && state.isSpeakerGuardActive -> "Locked on speaker • Bluetooth stays paired"
            !btName.isNullOrBlank() -> "$btName • Bluetooth stays connected"
            else -> getString(R.string.notification_text_keep_alive)
        }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleAction = if (isSpeaker) ACTION_ROUTE_BLUETOOTH else ACTION_ROUTE_SPEAKER
        val toggleLabel = if (isSpeaker) {
            getString(R.string.notification_action_to_bt)
        } else {
            getString(R.string.notification_action_to_speaker)
        }
        val toggleIcon = if (isSpeaker) R.drawable.ic_bluetooth_audio else R.drawable.ic_phone_speaker

        val toggleIntent = Intent(this, AudioRouteService::class.java).apply {
            action = toggleAction
        }
        val togglePendingIntent = PendingIntent.getService(
            this,
            REQ_TOGGLE_ROUTE,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, AudioRouteService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            REQ_STOP_SERVICE,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val smallIcon = if (isSpeaker) R.drawable.ic_phone_speaker else R.drawable.ic_bluetooth_audio

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(toggleIcon, toggleLabel, togglePendingIntent)
            .addAction(R.drawable.ic_stop_circle, getString(R.string.notification_action_stop), stopPendingIntent)
            .build()
    }

    companion object {
        private const val TAG = "AudioRouteService"
        const val CHANNEL_ID = "audio_route_keep_alive"
        const val NOTIFICATION_ID = 4102

        const val ACTION_START = "com.example.audio.action.START"
        const val ACTION_STOP = "com.example.audio.action.STOP"
        const val ACTION_TOGGLE = "com.example.audio.action.TOGGLE"
        const val ACTION_ROUTE_SPEAKER = "com.example.audio.action.ROUTE_SPEAKER"
        const val ACTION_ROUTE_BLUETOOTH = "com.example.audio.action.ROUTE_BLUETOOTH"
        const val ACTION_REFRESH_NOTIFICATION = "com.example.audio.action.REFRESH_NOTIFICATION"

        private const val REQ_OPEN_APP = 100
        private const val REQ_TOGGLE_ROUTE = 101
        private const val REQ_STOP_SERVICE = 102

        fun ensureStartedForSpeaker(context: Context): Boolean {
            if (AudioRoutePreferences.isServiceRunning(context)) {
                refreshNotification(context)
                return true
            }
            return start(context)
        }

        fun start(context: Context): Boolean {
            AudioRoutePreferences.setKeepAliveEnabled(context, true)
            val intent = Intent(context, AudioRouteService::class.java).apply {
                action = ACTION_START
            }
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start AudioRouteService", e)
                AudioRoutePreferences.setKeepAliveEnabled(context, false)
                false
            }
        }

        fun stop(context: Context) {
            AudioRoutePreferences.setKeepAliveEnabled(context, false)
            val intent = Intent(context, AudioRouteService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Service not running when stopping", e)
                AudioRouteManager.getInstance(context).setServiceRunningFlag(false)
            }
        }

        fun refreshNotification(context: Context) {
            if (!AudioRoutePreferences.isServiceRunning(context)) return
            val intent = Intent(context, AudioRouteService::class.java).apply {
                action = ACTION_REFRESH_NOTIFICATION
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to refresh notification", e)
            }
        }

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.notification_channel_name),
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = context.getString(R.string.notification_channel_description)
                        setShowBadge(false)
                        enableVibration(false)
                        enableLights(false)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }
    }
}
