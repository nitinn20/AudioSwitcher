package com.example.audio

import android.content.Context
import android.content.SharedPreferences

/**
 * Lightweight SharedPreferences wrapper to keep audio route state synchronized
 * between the main Compose UI, the foreground keep-alive service, and the home screen widget.
 */
object AudioRoutePreferences {
    private const val PREFS_NAME = "route_audio_prefs"
    private const val KEY_ROUTE = "selected_route"
    private const val KEY_KEEP_ALIVE_ENABLED = "keep_alive_enabled"
    private const val KEY_SERVICE_RUNNING = "service_running"
    private const val KEY_LAST_BT_NAME = "last_bt_name"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSelectedRoute(context: Context): AudioRoute {
        val raw = prefs(context).getString(KEY_ROUTE, AudioRoute.DEFAULT.name)
        return runCatching { AudioRoute.valueOf(raw ?: AudioRoute.DEFAULT.name) }
            .getOrDefault(AudioRoute.DEFAULT)
    }

    fun setSelectedRoute(context: Context, route: AudioRoute) {
        prefs(context).edit().putString(KEY_ROUTE, route.name).apply()
    }

    fun isKeepAliveEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_KEEP_ALIVE_ENABLED, false)

    fun setKeepAliveEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_KEEP_ALIVE_ENABLED, enabled).apply()
    }

    fun isServiceRunning(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SERVICE_RUNNING, false)

    fun setServiceRunning(context: Context, running: Boolean) {
        prefs(context).edit().putBoolean(KEY_SERVICE_RUNNING, running).apply()
    }

    fun getLastBluetoothName(context: Context): String? =
        prefs(context).getString(KEY_LAST_BT_NAME, null)

    fun setLastBluetoothName(context: Context, name: String?) {
        prefs(context).edit().putString(KEY_LAST_BT_NAME, name).apply()
    }
}
