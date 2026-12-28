package com.example.tile

import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import com.example.R
import com.example.audio.AudioRoute
import com.example.audio.AudioRouteManager
import com.example.audio.AudioRoutePreferences

/**
 * Quick Settings / Control Center tile for one-tap audio output switching
 * between Phone Speaker and connected Bluetooth audio devices.
 *
 * Works seamlessly on OnePlus OxygenOS Control Center and all Android 7+ devices.
 */
class AudioRouteTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        val manager = AudioRouteManager.getInstance(applicationContext)
        manager.toggleRoute()
        updateTileState()
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val state = AudioRouteManager.getInstance(applicationContext).refreshState()
        val isSpeaker = state.activeRoute == AudioRoute.SPEAKER
        val btName = state.connectedBluetoothDevice?.name
            ?: AudioRoutePreferences.getLastBluetoothName(applicationContext)

        if (isSpeaker) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = getString(R.string.tile_label_speaker)
            tile.icon = Icon.createWithResource(this, R.drawable.ic_phone_speaker)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = getString(R.string.tile_subtitle_speaker)
            }
            tile.contentDescription = getString(R.string.tile_cd_speaker)
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.label = getString(R.string.tile_label_bluetooth)
            tile.icon = Icon.createWithResource(this, R.drawable.ic_bluetooth_audio)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = btName?.takeIf { it.isNotBlank() }
                    ?: getString(R.string.tile_subtitle_bluetooth)
            }
            tile.contentDescription = getString(R.string.tile_cd_bluetooth)
        }

        tile.updateTile()
    }

    companion object {
        private const val TAG = "AudioRouteTileService"

        fun requestTileUpdate(context: Context) {
            try {
                val componentName = ComponentName(
                    context.applicationContext,
                    AudioRouteTileService::class.java
                )
                requestListeningState(context.applicationContext, componentName)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to request Quick Settings tile update", e)
            }
        }
    }
}
