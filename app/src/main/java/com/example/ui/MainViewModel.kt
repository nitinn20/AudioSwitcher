package com.example.ui

import android.app.Application
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import com.example.R
import com.example.audio.AudioRouteManager
import com.example.audio.AudioRouteService
import com.example.audio.AudioRoutingState
import com.example.tile.AudioRouteTileService
import com.example.widget.AudioSwitchWidgetProvider
import kotlinx.coroutines.flow.StateFlow

/**
 * ViewModel connecting the Compose audio switcher UI to [AudioRouteManager],
 * [AudioRouteService], the home screen widget, and the Quick Settings tile.
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val routeManager = AudioRouteManager.getInstance(appContext)

    val uiState: StateFlow<AudioRoutingState> = routeManager.state

    fun refresh() {
        routeManager.registerCallbacks()
        routeManager.refreshState()
        AudioSwitchWidgetProvider.updateAllWidgets(appContext)
        AudioRouteTileService.requestTileUpdate(appContext)
    }

    fun selectPhoneSpeaker() {
        routeManager.routeToSpeaker()
    }

    fun selectBluetooth() {
        routeManager.routeToBluetooth()
    }

    fun resetToDefault() {
        routeManager.resetToDefault()
    }

    fun toggleKeepAliveService(enabled: Boolean): Boolean {
        return if (enabled) {
            val started = AudioRouteService.start(appContext)
            if (started) {
                routeManager.setServiceRunningFlag(true)
            }
            started
        } else {
            AudioRouteService.stop(appContext)
            routeManager.setServiceRunningFlag(false)
            true
        }
    }

    fun requestPinWidget(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val appWidgetManager = AppWidgetManager.getInstance(appContext)
        if (!appWidgetManager.isRequestPinAppWidgetSupported) return false
        val provider = ComponentName(appContext, AudioSwitchWidgetProvider::class.java)
        return appWidgetManager.requestPinAppWidget(provider, null, null)
    }

    /**
     * Prompts the user via Android 13+ (API 33+) StatusBarManager to add the RouteAudio tile
     * directly into the Quick Settings / Control Center panel (including OxygenOS on OnePlus Nord).
     */
    fun requestAddQuickSettingsTile(onResult: (Int) -> Unit): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val statusBarManager = appContext.getSystemService(StatusBarManager::class.java)
            ?: return false
        val componentName = ComponentName(appContext, AudioRouteTileService::class.java)
        val icon = Icon.createWithResource(appContext, R.drawable.ic_phone_speaker)
        val executor = ContextCompat.getMainExecutor(appContext)

        return try {
            statusBarManager.requestAddTileService(
                componentName,
                appContext.getString(R.string.tile_default_label),
                icon,
                executor
            ) { resultCode ->
                onResult(resultCode)
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
